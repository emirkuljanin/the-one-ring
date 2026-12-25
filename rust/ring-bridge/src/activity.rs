//! Steps and calories per day, corrected.
//!
//! `build_summary` turns every minute above a fixed effort into steps, also when it was spent
//! tossing in bed, and adds up a minute again when the ring sends it again. Here, minutes in bed
//! give no steps and every minute counts once. Daytime steps stay upstream's estimate.
//!
//! Derived from open_health `crates/oura-summary` (`activity_daily` in `build_summary`)
//! @ febcdf3, MIT, (c) 2026 Thomas Marchand.

use std::collections::{BTreeMap, HashMap};
use std::path::Path;

use oura_analysis::ported::metabolic::steps_to_meters;
use oura_summary::ring_time::RingClock;
use serde_json::{json, Value};

const ACTIVITY: i64 = 0x50;
const MINUTE_S: f64 = 60.0;
const DAY_S: f64 = 86_400.0;
/// Ring clock jitter moves a packet by seconds, so two minutes this close are the same one.
const SAME_MINUTE_MS: i64 = 30_000;
/// The reported numbers are rounded: calories to 1, steps to 100.
const KCAL_ROUNDING: f64 = 0.5 + 1e-6;
const STEPS_ROUNDING: f64 = 50.0 + 1e-6;

#[derive(Clone, Copy, Default)]
struct Totals {
    kcal: f64,
    steps: f64,
}

#[derive(Default)]
struct Day {
    /// Added up the way upstream does it.
    upstream: Totals,
    corrected: Totals,
}

/// Replaces the totals in `summary["activity_daily"]`. A day whose upstream totals can't be
/// reproduced stays as it is: it has movement that upstream left out because it couldn't date it.
pub(crate) fn correct_daily_totals(db: &Path, tz: f64, summary: &mut Value) -> Result<(), String> {
    let packets = packets(db)?;
    let beds = times_in_bed(summary);
    let weight = summary["profile"]["weight_kg"].as_f64();
    let (Some(weight), Some(daily)) = (weight, summary["activity_daily"].as_object_mut()) else {
        return Ok(());
    };
    let days = days(&packets, &beds, tz, weight);
    for (date, reported) in daily {
        let (Some(day), Some(kcal), Some(steps), Some(total)) = (
            days.get(date),
            reported["active_kcal"].as_f64(),
            reported["steps"].as_f64(),
            reported["total_kcal"].as_f64(),
        ) else {
            continue;
        };
        let same = (day.upstream.kcal - kcal).abs() <= KCAL_ROUNDING
            && (day.upstream.steps - steps).abs() <= STEPS_ROUNDING;
        if !same {
            continue;
        }
        let steps = (day.corrected.steps / 100.0).round() * 100.0;
        reported["steps"] = json!(steps);
        reported["distance_m"] = json!(steps_to_meters(steps as u32));
        reported["active_kcal"] = json!(day.corrected.kcal.round());
        reported["total_kcal"] = json!((total + day.corrected.kcal - day.upstream.kcal).round());
    }
    Ok(())
}

/// The movement of consecutive minutes, in MET.
struct Packet {
    start: f64,
    met: Vec<f64>,
}

fn packets(db: &Path) -> Result<Vec<Packet>, String> {
    let conn = crate::staging::open(db).map_err(|e| e.to_string())?;
    let clock_rows = crate::queries::clock_rows(&conn)?;
    if clock_rows.is_empty() {
        return Ok(Vec::new());
    }
    let clock = RingClock::from_events(&clock_rows);
    let mut stmt = conn
        .prepare(
            "SELECT ring_timestamp, captured_unix, decoded_json FROM events \
             WHERE tag = ?1 AND decoded_json IS NOT NULL ORDER BY ring_timestamp, id",
        )
        .map_err(|e| e.to_string())?;
    let mut rows = stmt.query([ACTIVITY]).map_err(|e| e.to_string())?;
    let mut packets = Vec::new();
    while let Some(row) = rows.next().map_err(|e| e.to_string())? {
        let read = |e: rusqlite::Error| e.to_string();
        let start = clock.unix_s(row.get(0).map_err(read)?, row.get(1).map_err(read)?);
        let decoded: String = row.get(2).map_err(read)?;
        let decoded: Value = serde_json::from_str(&decoded).unwrap_or_default();
        if let Some(met) = decoded["met"].as_array() {
            let met = met.iter().map(|m| m.as_f64().unwrap_or(1.0)).collect();
            packets.push(Packet { start, met });
        }
    }
    Ok(packets)
}

/// Every sleep, naps included, from going to bed to getting up.
fn times_in_bed(summary: &Value) -> Vec<(f64, f64)> {
    let nights = summary["nights"].as_array().into_iter().flatten();
    nights
        .filter_map(|night| Some((night["start_unix"].as_f64()?, night["end_unix"].as_f64()?)))
        .collect()
}

fn days(packets: &[Packet], beds: &[(f64, f64)], tz: f64, weight: f64) -> HashMap<String, Day> {
    let kcal = |met: f64| (met - 1.0) * weight / 60.0;
    let mut days: HashMap<String, Day> = HashMap::new();
    // By start, in milliseconds.
    let mut minutes: BTreeMap<i64, f64> = BTreeMap::new();
    for packet in packets {
        for (minute, &met) in packet.met.iter().enumerate() {
            // Rest adds nothing. It must not take the place of movement at the same time either.
            if met <= 1.0 {
                continue;
            }
            let unix = packet.start + minute as f64 * MINUTE_S;
            let day = days.entry(local_date(unix, tz)).or_default();
            day.upstream.kcal += kcal(met);
            day.upstream.steps += steps_per_minute(met);
            count_once(&mut minutes, (unix * 1000.0).round() as i64, met);
        }
    }
    for (start, met) in minutes {
        let unix = start as f64 / 1000.0;
        let steps = steps_per_minute(met);
        let day = days.entry(local_date(unix, tz)).or_default();
        day.corrected.kcal += kcal(met);
        if steps > 0.0 && !beds.iter().any(|(from, to)| (*from..*to).contains(&unix)) {
            day.corrected.steps += steps;
        }
    }
    days
}

/// When the same minute is there already, the one with more movement stays.
fn count_once(minutes: &mut BTreeMap<i64, f64>, start: i64, met: f64) {
    let nearest = minutes
        .range_mut(start - SAME_MINUTE_MS..=start + SAME_MINUTE_MS)
        .min_by_key(|(other, _)| (**other - start).abs());
    match nearest {
        Some((_, counted)) => *counted = counted.max(met),
        None => {
            minutes.insert(start, met);
        }
    }
}

/// Upstream's estimate: walking from 2.5 MET, running from 7.
fn steps_per_minute(met: f64) -> f64 {
    if met >= 7.0 {
        150.0
    } else if met >= 2.5 {
        105.0
    } else {
        0.0
    }
}

fn local_date(unix: f64, tz: f64) -> String {
    let (year, month, day) = oura_summary::civil(((unix + tz * 3600.0) / DAY_S).floor() as i64);
    format!("{year:04}-{month:02}-{day:02}")
}

#[cfg(test)]
mod tests {
    use super::*;
    use oura_store::storage::Store;
    use rusqlite::Connection;

    /// Ring time 0: 2025-12-17 22:00 UTC. All times below are minutes after it.
    const T0: i64 = 1_766_008_800;
    const MIDNIGHT: i64 = 120;
    const BED: i64 = 180;
    const UP: i64 = 660;
    const DATE: &str = "2025-12-18";
    const STILL: f64 = 0.9;
    const WALK: f64 = 3.0;

    struct Ring {
        db: std::path::PathBuf,
        conn: Connection,
    }

    impl Ring {
        /// In bed from 1:00 to 9:00.
        fn new(tag: &str) -> Self {
            let dir =
                std::env::temp_dir().join(format!("ring-activity-{tag}-{}", std::process::id()));
            std::fs::create_dir_all(&dir).unwrap();
            let db = dir.join("ring.db");
            let _ = std::fs::remove_file(&db);
            drop(Store::open(db.to_str().unwrap()).unwrap());
            let conn = Connection::open(&db).unwrap();
            let ring = Self { db, conn };
            ring.event(0, 0x42, "time_sync", json!({ "unix_time": T0 }));
            ring.event(
                UP * 600,
                0x76,
                "bedtime_period",
                json!({ "bedtime_start_ds": BED * 600, "bedtime_end_ds": UP * 600 }),
            );
            ring
        }

        fn event(&self, ds: i64, tag: i64, name: &str, value: Value) {
            self.event_synced_at(100_000, ds, tag, name, value);
        }

        /// `synced` is in seconds after ring time 0.
        fn event_synced_at(&self, synced: i64, ds: i64, tag: i64, name: &str, value: Value) {
            self.conn
                .execute(
                    "INSERT INTO events (serial, tag, name, ring_timestamp, body, decoded_json, captured_unix) \
                     VALUES ('SYNTHETIC', ?1, ?2, ?3, ?4, ?5, ?6)",
                    rusqlite::params![
                        tag,
                        name,
                        ds,
                        format!("{tag}-{ds}").into_bytes(),
                        value.to_string(),
                        T0 + synced
                    ],
                )
                .unwrap();
        }

        /// 13 minutes to a packet, from an hour before midnight to just after 13:00. `late_ds` moves the packets.
        fn movement(&self, late_ds: i64, met: impl Fn(i64) -> f64) {
            for start in (60..900).step_by(13) {
                let met: Vec<f64> = (start..start + 13).map(&met).collect();
                self.event(
                    start * 600 + late_ds,
                    ACTIVITY,
                    "activity_information",
                    json!({ "state": 0, "met": met }),
                );
            }
        }

        fn summary(&self, corrected: bool) -> Value {
            let mut summary = crate::staging::summary_with_stages(&self.db, 0.0).unwrap();
            if corrected {
                correct_daily_totals(&self.db, 0.0, &mut summary).unwrap();
            }
            summary
        }

        fn day(&self) -> Value {
            self.summary(true)["activity_daily"][DATE].clone()
        }

        fn upstream_day(&self) -> Value {
            self.summary(false)["activity_daily"][DATE].clone()
        }
    }

    fn walk_during(minutes: std::ops::Range<i64>) -> impl Fn(i64) -> f64 {
        move |minute| {
            if minutes.contains(&minute) {
                WALK
            } else {
                STILL
            }
        }
    }

    #[test]
    fn restless_minutes_in_bed_are_no_steps_but_still_burn_calories() {
        let ring = Ring::new("restless");
        ring.movement(0, |minute| if minute % 60 == 0 { WALK } else { STILL });
        // 0:00 is before bed, and 9:00 to 13:00 are after it. The other eight are in bed.
        let (upstream, day) = (ring.upstream_day(), ring.day());
        assert_eq!(upstream["steps"], 1500.0);
        assert_eq!(day["steps"], 600.0);
        assert_eq!(day["distance_m"], 457);
        assert_eq!(day["active_kcal"], upstream["active_kcal"]);
        assert_eq!(day["total_kcal"], upstream["total_kcal"]);
    }

    #[test]
    fn a_walk_before_bed_after_midnight_counts_for_the_new_day() {
        let ring = Ring::new("late");
        ring.movement(0, walk_during(MIDNIGHT..MIDNIGHT + 20));
        assert_eq!(ring.day()["steps"], 2100.0);
        assert_eq!(ring.day(), ring.upstream_day());
    }

    #[test]
    fn a_day_without_repeats_or_movement_in_bed_stays_as_upstream_has_it() {
        let ring = Ring::new("plain");
        // The ring's clock is a few seconds off from one packet to the next.
        for (start, late_ds) in [(700, 0), (713, -90), (726, 40), (739, -20)] {
            ring.event(
                start * 600 + late_ds,
                ACTIVITY,
                "activity_information",
                json!({ "state": 0, "met": vec![WALK; 13] }),
            );
        }
        assert_eq!(ring.day()["steps"], 5500.0);
        assert_eq!(ring.day(), ring.upstream_day());
    }

    #[test]
    fn a_minute_the_ring_sends_again_counts_once() {
        // Over half a minute late, every stretch of movement gets a minute of its own.
        for (late_ds, extra) in [(20, 0.0), (290, 0.0), (310, 100.0), (1_800, 0.0)] {
            let ring = Ring::new(&format!("again-{late_ds}"));
            let walk = walk_during(700..760);
            ring.movement(0, &walk);
            let once = ring.day();
            assert_eq!(once["steps"], 6300.0);
            // The same minutes in packets that start later.
            let shift = late_ds / 600;
            ring.movement(late_ds, |minute| walk(minute + shift));
            assert_eq!(ring.upstream_day()["steps"], 12600.0, "{late_ds}");
            assert_eq!(ring.day()["steps"], 6300.0 + extra, "{late_ds}");
            if extra == 0.0 {
                assert_eq!(ring.day(), once, "{late_ds}");
            }
        }
    }

    #[test]
    fn rest_at_the_same_time_does_not_replace_a_walk() {
        for offset_ds in [-6_000, -2_000, -10, 10, 2_000] {
            let ring = Ring::new(&format!("rest{offset_ds}"));
            ring.movement(0, walk_during(700..760));
            ring.movement(offset_ds, |_| STILL);
            assert_eq!(ring.day()["steps"], 6300.0, "{offset_ds}");
            assert_eq!(ring.day(), ring.upstream_day(), "{offset_ds}");
        }
    }

    /// Movement from an earlier start of the ring that has no time of its own, so upstream leaves
    /// it out. Its made-up time falls in the walk.
    fn ring_with_undated_minutes(tag: &str, met: f64) -> Ring {
        let ring = Ring::new(tag);
        ring.movement(0, walk_during(700..760));
        for packet in 0..6 {
            ring.event_synced_at(
                760 * 60,
                5_000_000 + packet * 13 * 600,
                ACTIVITY,
                "activity_information",
                json!({ "state": 0, "met": vec![met; 13] }),
            );
        }
        assert_eq!(ring.upstream_day()["steps"], 6300.0);
        ring
    }

    #[test]
    fn rest_that_upstream_could_not_date_changes_nothing() {
        let ring = ring_with_undated_minutes("undated-rest", STILL);
        assert_eq!(ring.day(), ring.upstream_day());
    }

    #[test]
    fn a_day_with_movement_upstream_could_not_date_stays_as_it_is() {
        // More than a slow walk, and less: that one only shows in the calories.
        for met in [WALK, 2.0] {
            let ring = ring_with_undated_minutes(&format!("undated-{met}"), met);
            assert_eq!(ring.day(), ring.upstream_day(), "{met}");
        }
    }

    #[test]
    fn days_follow_the_time_zone() {
        assert_eq!(local_date(T0 as f64, 0.0), "2025-12-17");
        assert_eq!(local_date(T0 as f64, 2.0), "2025-12-18");
        assert_eq!(local_date(T0 as f64, 1.5), "2025-12-17");
    }

    #[test]
    fn the_summary_for_the_app_has_the_corrected_steps() {
        let ring = Ring::new("export");
        ring.movement(0, walk_during(BED + 60..BED + 80));
        assert_eq!(ring.upstream_day()["steps"], 2100.0);
        let out = crate::queries::summary_json(ring.db.to_str().unwrap().into(), 0.0, None);
        let summary: Value = serde_json::from_str(&out).unwrap();
        assert_eq!(summary["activity_daily"][DATE]["steps"], 0.0);
    }

    /// Five and a half hours east, where midnight is 1230 minutes after ring time 0.
    #[test]
    fn two_days_with_a_run_and_a_nap_for_someone_else_in_another_time_zone() {
        let ring = Ring::new("two-days");
        let synced = 200_000;
        for (start, end) in [(1_200, 1_700), (1_900, 1_990)] {
            ring.event_synced_at(
                synced,
                end * 600,
                0x76,
                "bedtime_period",
                json!({ "bedtime_start_ds": start * 600, "bedtime_end_ds": end * 600 }),
            );
        }
        let met = |minute: i64| match minute {
            700..710 => 8.0,
            // Out of bed, one walk on each day.
            1_180..1_192 | 1_800..1_820 => WALK,
            // In bed: five minutes the first night, four and six around midnight, three in the nap.
            300..305 | 1_210..1_214 | 1_240..1_246 | 1_920..1_923 => WALK,
            _ => STILL,
        };
        for start in (60..2_100).step_by(13) {
            let met: Vec<f64> = (start..start + 13).map(met).collect();
            ring.event_synced_at(
                synced,
                start * 600,
                ACTIVITY,
                "activity_information",
                json!({ "state": 0, "met": met }),
            );
        }
        let person = crate::queries::Person {
            sex: crate::queries::Sex::Unspecified,
            age_years: 41.0,
            weight_kg: 60.0,
        };
        let db = ring.db.to_str().unwrap().into();
        let out = crate::queries::summary_json(db, 5.5, Some(person));
        let summary: Value = serde_json::from_str(&out).unwrap();
        assert_eq!(summary["nights"].as_array().unwrap().len(), 3);
        let daily = &summary["activity_daily"];
        // 10 minutes of running and 12 of walking. At 60 kg, a minute burns its MET above rest.
        assert_eq!(daily["2025-12-18"]["steps"], 2800.0);
        assert_eq!(daily["2025-12-18"]["active_kcal"], 112.0);
        assert_eq!(daily["2025-12-19"]["steps"], 2100.0);
        assert_eq!(daily["2025-12-19"]["active_kcal"], 58.0);
    }
}
