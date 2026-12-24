//! Sleep stages for nights the ring didn't stage itself.
//!
//! `build_summary` only knows the ring's own hypnogram (`sleep_phase_data`) and whatever its
//! model runner returns. This runner has no ML model: it estimates the stages from heart rate,
//! HRV and movement, with open_health's `stage_night_from_signals`. The ring's own stages win.
//!
//! Derived from open_health `crates/oura-summary` (`stage_nights_from_signals`, `asleep_span`)
//! @ febcdf3, MIT, (c) 2026 Thomas Marchand. Ours: readings are matched to a night by wall
//! clock, the ring's own asleep signal bounds the estimate, and thin data gives no estimate.

use std::collections::HashSet;
use std::path::Path;

use oura_summary::ring_time::RingClock;
use oura_summary::{
    build_summary, stage_night_from_signals, ModelInputs, ModelOutputs, ModelRunner, NoModelRunner,
};
use rusqlite::{Connection, OpenFlags};
use serde_json::{json, Value};

const MOTION: i64 = 0x47;
const HRV: i64 = 0x5d;
const SLEEP_PERIOD: i64 = 0x6a;
const SLEEP_PHASES: i64 = 0x5a;

/// Ring time is in deciseconds.
const EPOCH_DS: i64 = 300;
const HALF_HOUR_DS: i64 = 18_000;
/// The last packets of a night arrive a little after it.
const EDGE_DS: i64 = 6_000;
/// Two readings of the same boot agree on the clock to within this (upstream's slack).
const CLOCK_SLACK_S: f64 = 300.0;
/// Readings either side that must agree before the ring's asleep signal counts as changed.
const STATE_WINDOW: usize = 5;
const AWAKE: i64 = 4;

type NightKey = (i64, i64);

/// [`build_summary`] with estimated stages for the nights the ring left unstaged.
pub(crate) fn summary_with_stages(db: &Path, tz: f64) -> Result<Value, String> {
    let build = |runner: &dyn ModelRunner| build_summary(db, tz, runner).map_err(|e| e.to_string());
    // The runner's stages would replace the ring's, so find out first which nights those are.
    // Without any stages from the ring, one pass is enough.
    let ring_staged = if has_ring_stages(db) {
        staged_nights(&build(&NoModelRunner)?)
    } else {
        HashSet::new()
    };
    build(&SignalStager { ring_staged })
}

fn has_ring_stages(db: &Path) -> bool {
    open(db)
        .and_then(|conn| {
            conn.query_row(
                "SELECT EXISTS(SELECT 1 FROM events WHERE tag = ?1)",
                [SLEEP_PHASES],
                |r| r.get(0),
            )
        })
        .unwrap_or(false)
}

fn staged_nights(summary: &Value) -> HashSet<NightKey> {
    let nights = summary["nights"].as_array().into_iter().flatten();
    nights
        .filter(|night| night["staging_source"].is_string())
        .filter_map(|night| {
            Some((
                night["start_ds"].as_i64()?,
                night["captured_unix"].as_i64()?,
            ))
        })
        .collect()
}

fn open(db: &Path) -> rusqlite::Result<Connection> {
    Connection::open_with_flags(
        db,
        OpenFlags::SQLITE_OPEN_READ_ONLY | OpenFlags::SQLITE_OPEN_URI,
    )
}

struct SignalStager {
    ring_staged: HashSet<NightKey>,
}

impl ModelRunner for SignalStager {
    fn run(&self, input: ModelInputs) -> ModelOutputs {
        // Without readings the nights stay unstaged, exactly as before.
        let Ok(readings) = Readings::load(input.db) else {
            return ModelOutputs::default();
        };
        let nights = input
            .sleep_ranges
            .iter()
            .filter(|[start, _, captured]| !self.ring_staged.contains(&(*start, *captured)))
            .filter_map(|&[start, end, captured]| readings.night(start, end, captured).stage())
            .collect();
        ModelOutputs {
            sleep_batch: Some(Value::Array(nights)),
            ..Default::default()
        }
    }
}

struct Reading {
    ds: i64,
    tag: i64,
    json: String,
    captured: i64,
}

struct Readings {
    clock: RingClock,
    /// Ordered by ring time.
    rows: Vec<Reading>,
}

impl Readings {
    fn load(db: &Path) -> Result<Self, String> {
        let conn = open(db).map_err(|e| e.to_string())?;
        let clock = RingClock::from_events(&crate::queries::clock_rows(&conn)?);
        let mut stmt = conn
            .prepare(
                "SELECT ring_timestamp, tag, decoded_json, captured_unix FROM events \
                 WHERE tag IN (?1, ?2, ?3) AND decoded_json IS NOT NULL ORDER BY ring_timestamp, id",
            )
            .map_err(|e| e.to_string())?;
        let rows = stmt
            .query_map([MOTION, HRV, SLEEP_PERIOD], |r| {
                Ok(Reading {
                    ds: r.get(0)?,
                    tag: r.get(1)?,
                    json: r.get(2)?,
                    captured: r.get(3)?,
                })
            })
            .and_then(Iterator::collect)
            .map_err(|e| e.to_string())?;
        Ok(Self { clock, rows })
    }

    fn night(&self, start: i64, end: i64, captured: i64) -> NightReadings {
        let mut night = NightReadings::new(start, end, captured);
        let first = self.rows.partition_point(|row| row.ds < start - EDGE_DS);
        for row in self.rows[first..]
            .iter()
            .take_while(|row| row.ds <= end + EDGE_DS)
        {
            // Ring time starts over when the ring reboots, so an older night can have the same.
            let apart =
                self.clock.unix_s(row.ds, row.captured) - self.clock.unix_s(row.ds, captured);
            if apart.abs() > CLOCK_SLACK_S {
                continue;
            }
            if let Ok(value) = serde_json::from_str::<Value>(&row.json) {
                night.add(row.ds, row.tag, &value);
            }
        }
        night
    }
}

/// One night's readings, each with its ring time.
struct NightReadings {
    start: i64,
    end: i64,
    captured: i64,
    hr: Vec<(i64, f64)>,
    hrv: Vec<(i64, f64)>,
    motion: Vec<(i64, f64)>,
    asleep: Vec<(i64, bool)>,
}

impl NightReadings {
    fn new(start: i64, end: i64, captured: i64) -> Self {
        Self {
            start,
            end,
            captured,
            hr: Vec::new(),
            hrv: Vec::new(),
            motion: Vec::new(),
            asleep: Vec::new(),
        }
    }

    fn add(&mut self, ds: i64, tag: i64, value: &Value) {
        match tag {
            HRV => {
                self.hr.extend(averages(ds, value, "hr_bpm"));
                self.hrv.extend(averages(ds, value, "rmssd_ms"));
            }
            MOTION => self
                .motion
                .extend(value["motion_seconds"].as_f64().map(|s| (ds, s))),
            _ => self
                .asleep
                .extend(value["sleep_state"].as_i64().map(|s| (ds, s == 1))),
        }
    }

    /// The night in the shape `build_summary` expects from a model runner.
    fn stage(&self) -> Option<Value> {
        let (from, to) = self.sleep_window();
        if !self.has_enough(from, to) {
            return None;
        }
        let asleep = stage_night_from_signals(from, to, &self.hr, &self.hrv, &self.motion);
        if asleep.is_empty() {
            return None;
        }
        let epochs = ((self.end - self.start) / EPOCH_DS) as usize;
        let mut stages = vec![AWAKE; ((from - self.start) / EPOCH_DS) as usize];
        stages.extend(asleep);
        stages.resize(epochs, AWAKE);
        let share = |wanted: &[i64]| {
            let count = stages.iter().filter(|code| wanted.contains(code)).count();
            (count as f64 / epochs as f64 * 1000.0).round() / 10.0
        };
        Some(json!({
            "start_ds": self.start,
            "captured_unix": self.captured,
            "deep_pct": share(&[1]),
            "light_pct": share(&[2]),
            "rem_pct": share(&[3]),
            "wake_pct": share(&[AWAKE]),
            "efficiency_pct": share(&[1, 2, 3]),
            "source": "signals",
            "stages": stages,
        }))
    }

    /// From falling asleep to waking up, as the ring itself saw it: lying still in bed looks like
    /// sleep to the estimate. The whole night when the ring says nothing usable, which includes
    /// calling less than half of it sleep.
    fn sleep_window(&self) -> (i64, i64) {
        let states: Vec<_> = self
            .asleep
            .iter()
            .filter(|(ds, _)| (self.start..=self.end).contains(ds))
            .collect();
        let whole = (self.start, self.end);
        if states.len() < STATE_WINDOW {
            return whole;
        }
        let settled = |i: &usize| {
            let near = &states
                [i.saturating_sub(STATE_WINDOW / 2)..(i + STATE_WINDOW / 2 + 1).min(states.len())];
            near.iter().filter(|(_, asleep)| *asleep).count() * 2 > near.len()
        };
        let first = (0..states.len()).find(settled);
        let last = (0..states.len()).rev().find(settled);
        match (first, last) {
            (Some(a), Some(b)) if (states[b].0 - states[a].0) * 2 >= self.end - self.start => {
                (states[a].0, states[b].0)
            }
            _ => whole,
        }
    }

    /// Heart rate in at least half of the half hours, and some movement data. The estimate fills
    /// gaps in, so without this an hour of readings would become a whole night of sleep.
    fn has_enough(&self, from: i64, to: i64) -> bool {
        let inside = |ds: i64| (from..to).contains(&ds);
        let measured: HashSet<i64> = self
            .hr
            .iter()
            .filter(|(ds, _)| inside(*ds))
            .map(|(ds, _)| (ds - from) / HALF_HOUR_DS)
            .collect();
        let half_hours = (to - from + HALF_HOUR_DS - 1) / HALF_HOUR_DS;
        measured.len() as i64 * 2 >= half_hours && self.motion.iter().any(|(ds, _)| inside(*ds))
    }
}

/// One packet's averages. Its ring time is that of the last one; the others lead up to it.
fn averages(ds: i64, packet: &Value, field: &str) -> Vec<(i64, f64)> {
    let step = packet["interval_min"].as_i64().unwrap_or(5).max(1) * 600;
    let values = packet[field].as_array().map_or(&[][..], Vec::as_slice);
    values
        .iter()
        .rev()
        .zip(0..)
        .filter_map(|(value, back)| Some((ds - back * step, value.as_f64()?)))
        .filter(|(_, value)| *value > 0.0)
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use oura_store::storage::Store;

    const T0: i64 = 1_766_000_000;
    const MIN: i64 = 600;
    const HOUR: i64 = 36_000;
    /// In bed for 9 h, asleep from 0:40 to 8:00 by the ring's own signal.
    const BED: i64 = HOUR;
    const UP: i64 = BED + 9 * HOUR;
    const ASLEEP: std::ops::Range<i64> = (BED + 40 * MIN)..(BED + 8 * HOUR);

    struct Ring {
        db: std::path::PathBuf,
        conn: Connection,
        captured: i64,
    }

    impl Ring {
        fn new(tag: &str) -> Self {
            let dir =
                std::env::temp_dir().join(format!("ring-staging-{tag}-{}", std::process::id()));
            std::fs::create_dir_all(&dir).unwrap();
            let db = dir.join("ring.db");
            let _ = std::fs::remove_file(&db);
            drop(Store::open(db.to_str().unwrap()).unwrap());
            let conn = Connection::open(&db).unwrap();
            let ring = Self {
                db,
                conn,
                captured: T0 + 40_000,
            };
            ring.event(0, 0x42, "time_sync", json!({ "unix_time": T0 }));
            ring.event(
                UP,
                0x76,
                "bedtime_period",
                json!({ "bedtime_start_ds": BED, "bedtime_end_ds": UP }),
            );
            ring
        }

        fn event(&self, ds: i64, tag: i64, name: &str, value: Value) {
            self.conn
                .execute(
                    "INSERT INTO events (serial, tag, name, ring_timestamp, body, decoded_json, captured_unix) \
                     VALUES ('SYNTHETIC', ?1, ?2, ?3, ?4, ?5, ?6)",
                    rusqlite::params![
                        tag,
                        name,
                        ds,
                        format!("{tag}-{ds}-{}", self.captured).into_bytes(),
                        value.to_string(),
                        self.captured
                    ],
                )
                .unwrap();
        }

        fn heart(&self, range: std::ops::Range<i64>) {
            for ds in range.step_by(30 * MIN as usize) {
                let bpm: Vec<i64> = (0..6).map(|i| 52 + (ds / MIN + i) % 5).collect();
                self.event(
                    ds + 25 * MIN,
                    HRV,
                    "hrv_event",
                    json!({ "interval_min": 5, "hr_bpm": bpm, "rmssd_ms": [40, 45, 50, 60, 45, 42] }),
                );
            }
        }

        /// Restless before falling asleep, then still, also when awake in bed in the morning.
        fn motion(&self) {
            for ds in (BED..UP).step_by(EPOCH_DS as usize) {
                let seconds = if ds < ASLEEP.start { 9 } else { 0 };
                self.event(
                    ds,
                    MOTION,
                    "motion_event",
                    json!({ "motion_seconds": seconds }),
                );
            }
        }

        fn sleep_state(&self) {
            for ds in (BED..UP).step_by(EPOCH_DS as usize) {
                self.event(
                    ds,
                    SLEEP_PERIOD,
                    "sleep_period_information_2",
                    json!({ "sleep_state": ASLEEP.contains(&ds) as i64 }),
                );
            }
        }

        fn night(&self) -> Value {
            let summary = summary_with_stages(&self.db, 0.0).unwrap();
            let nights = summary["nights"].as_array().unwrap();
            assert_eq!(nights.len(), 1, "{nights:?}");
            nights[0].clone()
        }
    }

    fn asleep_hours(night: &Value) -> f64 {
        night["metrics"]["asleep_min"].as_f64().unwrap() / 60.0
    }

    #[test]
    fn a_night_the_ring_did_not_stage_is_estimated() {
        let ring = Ring::new("estimated");
        ring.heart(BED..UP);
        ring.motion();
        ring.sleep_state();
        let night = ring.night();

        assert_eq!(night["staging_source"], "signals");
        assert_eq!(night["staging_complete"], true);
        let hours = asleep_hours(&night);
        assert!((7.0..=7.4).contains(&hours), "asleep {hours} h");
        // Lying still in bed after waking up isn't sleep.
        let stages = night["stages_full"].as_array().unwrap();
        assert_eq!(stages.len() as i64, (UP - BED) / EPOCH_DS);
        assert!(stages[..75].iter().all(|code| *code == AWAKE));
        assert!(stages[stages.len() - 115..]
            .iter()
            .all(|code| *code == AWAKE));
    }

    #[test]
    fn without_the_rings_asleep_signal_the_whole_night_is_estimated() {
        let ring = Ring::new("no-state");
        ring.heart(BED..UP);
        ring.motion();
        let night = ring.night();
        assert_eq!(night["staging_source"], "signals");
        assert!(asleep_hours(&night) > 7.4);
    }

    #[test]
    fn too_little_heart_rate_or_no_movement_gives_no_estimate() {
        let short = Ring::new("short");
        short.heart(BED..BED + 3 * HOUR);
        short.motion();
        assert!(short.night()["staging_source"].is_null());
        assert!(short.night()["stages_full"].is_null());

        let still = Ring::new("no-motion");
        still.heart(BED..UP);
        assert!(still.night()["staging_source"].is_null());
    }

    #[test]
    fn the_rings_own_stages_win() {
        let ring = Ring::new("ring");
        ring.heart(BED..UP);
        ring.motion();
        for page in 0..20 {
            ring.event(
                UP - 20 + page,
                SLEEP_PHASES,
                "sleep_phase_data",
                json!({ "header": page, "phases": vec!["rem"; 52] }),
            );
        }
        let night = ring.night();
        assert_eq!(night["staging_source"], "ring");
        assert_eq!(night["deep_pct"].as_f64(), Some(0.0));
    }

    #[test]
    fn readings_from_before_a_reboot_stay_out() {
        let mut ring = Ring::new("reboot");
        ring.motion();
        // Ten days later the ring time starts over, and only that night has heart rate.
        ring.captured += 864_000;
        ring.event(0, 0x42, "time_sync", json!({ "unix_time": T0 + 864_000 }));
        ring.heart(BED..UP);
        let readings = Readings::load(&ring.db).unwrap();
        let old = readings.night(BED, UP, ring.captured - 864_000);
        let new = readings.night(BED, UP, ring.captured);
        assert!(old.hr.is_empty() && !old.motion.is_empty());
        assert!(new.motion.is_empty() && !new.hr.is_empty());
    }
}
