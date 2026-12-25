//! Sleep stages for nights the ring didn't stage itself.
//!
//! `build_summary` only knows the ring's own hypnogram (`sleep_phase_data`) and whatever its
//! model runner returns. This runner has no ML model: it estimates the stages from heart rate,
//! HRV and movement, with open_health's `stage_night_from_signals`. The ring's own stages win.
//!
//! Derived from open_health `crates/oura-summary` (`stage_nights_from_signals`, `asleep_span`)
//! @ febcdf3, MIT, (c) 2026 Thomas Marchand. Ours: readings are matched to a night by wall
//! clock, the ring's own asleep signal bounds the estimate and corrects its awake time
//! (`trust_the_ring`), and thin data gives no estimate.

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
/// Further from a reading than this, the asleep signal says nothing.
const STATE_REACH_DS: i64 = 1_800;
/// The signal isn't perfect, so only a stretch of 5 minutes counts as awake without movement.
const MIN_AWAKE_EPOCHS: usize = 10;
/// Values of `sleep_state`. The ring can also send 2: nobody knows what that means, so it says
/// neither here.
const STATE_AWAKE: i64 = 0;
const STATE_ASLEEP: i64 = 1;
const LIGHT: i64 = 2;
const AWAKE: i64 = 4;

type NightKey = (i64, i64);

/// [`build_summary`] with estimated stages for the nights the ring left unstaged.
pub(crate) fn summary_with_stages(db: &Path, tz: f64) -> Result<Value, String> {
    let build = |runner: &dyn ModelRunner| build_summary(db, tz, runner).map_err(|e| e.to_string());
    // The runner's stages would replace the ring's, so find out first which nights those are.
    // Without any stages from the ring, one pass is enough.
    let mut ring_staged = HashSet::new();
    if may_have_ring_stages(db) {
        let summary = build(&NoModelRunner)?;
        ring_staged = staged_nights(&summary);
        if summary["nights"].as_array().map(Vec::len) == Some(ring_staged.len()) {
            return Ok(summary);
        }
    }
    build(&SignalStager { ring_staged })
}

/// When the check fails, "yes": it only costs a pass, and the ring's stages are never replaced.
fn may_have_ring_stages(db: &Path) -> bool {
    open(db)
        .and_then(|conn| {
            conn.query_row(
                "SELECT EXISTS(SELECT 1 FROM events WHERE tag = ?1)",
                [SLEEP_PHASES],
                |r| r.get(0),
            )
        })
        .unwrap_or(true)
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

pub(crate) fn open(db: &Path) -> rusqlite::Result<Connection> {
    Connection::open_with_flags(
        db,
        OpenFlags::SQLITE_OPEN_READ_ONLY | OpenFlags::SQLITE_OPEN_URI,
    )
}

/// How often the ring sent each value of its asleep signal, with the average heart rate and
/// movement at those moments: what 2 means isn't known. For Diagnostics only.
pub(crate) fn asleep_signal(db: &Path) -> rusqlite::Result<Value> {
    let conn = open(db)?;
    let mut stmt = conn.prepare(
        "SELECT json_extract(decoded_json, '$.sleep_state') AS state, COUNT(*), \
                AVG(NULLIF(json_extract(decoded_json, '$.average_hr'), 0)), \
                AVG(json_extract(decoded_json, '$.motion_count')) \
         FROM events WHERE tag = ?1 AND decoded_json IS NOT NULL AND json_valid(decoded_json) \
         GROUP BY state HAVING state IS NOT NULL ORDER BY state",
    )?;
    let rows = stmt.query_map([SLEEP_PERIOD], |r| {
        Ok(json!({
            "value": r.get::<_, i64>(0)?,
            "count": r.get::<_, i64>(1)?,
            "hr_bpm": r.get::<_, Option<f64>>(2)?,
            "motion_count": r.get::<_, Option<f64>>(3)?,
        }))
    })?;
    rows.collect()
}

struct SignalStager {
    ring_staged: HashSet<NightKey>,
}

impl ModelRunner for SignalStager {
    fn run(&self, input: ModelInputs) -> ModelOutputs {
        // Without readings the nights stay unstaged, exactly as before.
        let Ok(readings) = Readings::open(input.db) else {
            return ModelOutputs::default();
        };
        let nights = input
            .sleep_ranges
            .iter()
            .filter(|[start, _, captured]| !self.ring_staged.contains(&(*start, *captured)))
            .filter_map(|&[start, end, captured]| {
                readings.night(start, end, captured).ok()?.stage()
            })
            .collect();
        ModelOutputs {
            sleep_batch: Some(Value::Array(nights)),
            ..Default::default()
        }
    }
}

struct Readings {
    conn: Connection,
    clock: RingClock,
}

impl Readings {
    fn open(db: &Path) -> Result<Self, String> {
        let conn = open(db).map_err(|e| e.to_string())?;
        let clock = RingClock::from_events(&crate::queries::clock_rows(&conn)?);
        Ok(Self { conn, clock })
    }

    /// Reads only this night's rows (upstream has an index on tag and ring time).
    fn night(&self, start: i64, end: i64, captured: i64) -> rusqlite::Result<NightReadings> {
        let mut night = NightReadings::new(start, end, captured);
        let mut stmt = self.conn.prepare_cached(
            "SELECT ring_timestamp, tag, decoded_json, captured_unix FROM events \
             WHERE tag IN (?1, ?2, ?3) AND ring_timestamp BETWEEN ?4 AND ?5 \
               AND decoded_json IS NOT NULL ORDER BY ring_timestamp, id",
        )?;
        let mut rows = stmt.query([MOTION, HRV, SLEEP_PERIOD, start - EDGE_DS, end + EDGE_DS])?;
        while let Some(row) = rows.next()? {
            let ds: i64 = row.get(0)?;
            // Ring time starts over when the ring reboots, so an older night can have the same.
            let apart = self.clock.unix_s(ds, row.get(3)?) - self.clock.unix_s(ds, captured);
            if apart.abs() > CLOCK_SLACK_S {
                continue;
            }
            if let Ok(value) = serde_json::from_str::<Value>(&row.get::<_, String>(2)?) {
                night.add(ds, row.get(1)?, &value);
            }
        }
        Ok(night)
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
    states: Vec<(i64, i64)>,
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
            states: Vec::new(),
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
                .states
                .extend(value["sleep_state"].as_i64().map(|state| (ds, state))),
        }
    }

    /// The night in the shape `build_summary` expects from a model runner.
    fn stage(&self) -> Option<Value> {
        let states = self.states_in_bed();
        let (from, to) = self.sleep_window(&states)?;
        if !self.has_enough(from, to) {
            return None;
        }
        let mut asleep = stage_night_from_signals(from, to, &self.hr, &self.hrv, &self.motion);
        if asleep.is_empty() {
            return None;
        }
        if self.has_asleep_signal(&states) {
            trust_the_ring(&mut asleep, from, &states);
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

    fn states_in_bed(&self) -> Vec<(i64, i64)> {
        let in_bed = self.start..=self.end;
        let states = self.states.iter().filter(|(ds, _)| in_bed.contains(ds));
        states.copied().collect()
    }

    /// Not when it's missing for more than a quarter of the night.
    fn has_asleep_signal(&self, states: &[(i64, i64)]) -> bool {
        let covered = covered_half_hours(states.iter().map(|(ds, _)| *ds), self.start, self.end);
        covered * 4 >= half_hours(self.start, self.end) * 3
    }

    /// From falling asleep to waking up, as the ring itself saw it: lying still in bed looks like
    /// sleep to the estimate. The whole night without an asleep signal. No reading isn't "awake", and
    /// nor is a stray one: unless enough readings beyond the sleep settle that it was over, that
    /// side stays open to the start or the end of the night. `None` when the signal is there and
    /// never says asleep.
    fn sleep_window(&self, states: &[(i64, i64)]) -> Option<(i64, i64)> {
        let (start, end) = (self.start, self.end);
        if !self.has_asleep_signal(states) {
            return Some((start, end));
        }
        let asleep = |i: &usize| mostly(states, *i, STATE_ASLEEP);
        let first = (0..states.len()).find(asleep)?;
        let last = (0..states.len()).rev().find(asleep)?;
        // None of the readings beyond these two is mostly asleep, so enough of them close together
        // say "not asleep". The readings of the sleep itself don't vote on what came beyond it.
        let settled = |edge: &[(i64, i64)]| (0..edge.len()).any(|i| votes(edge, i).is_some());
        let from = if settled(&states[..first]) {
            states[first].0
        } else {
            start
        };
        let to = if settled(&states[last + 1..]) {
            states[last].0
        } else {
            end
        };
        Some((from, to))
    }

    /// Heart rate in at least half of the half hours, and some movement data. The estimate fills
    /// gaps in, so without this an hour of readings would become a whole night of sleep.
    fn has_enough(&self, from: i64, to: i64) -> bool {
        let measured = covered_half_hours(self.hr.iter().map(|(ds, _)| *ds), from, to);
        measured * 2 >= half_hours(from, to)
            && self.motion.iter().any(|(ds, _)| (from..to).contains(ds))
    }
}

/// The values of the readings around this one. Readings beyond a gap don't vote, and fewer than
/// three say nothing: a stray one would decide alone.
fn votes(states: &[(i64, i64)], i: usize) -> Option<Vec<i64>> {
    let half = STATE_WINDOW / 2;
    let around = &states[i.saturating_sub(half)..(i + half + 1).min(states.len())];
    let votes: Vec<i64> = around
        .iter()
        .filter(|(ds, _)| (ds - states[i].0).abs() <= STATE_REACH_DS)
        .map(|(_, state)| *state)
        .collect();
    (votes.len() > half).then_some(votes)
}

/// Whether most of the readings around this one have this value.
fn mostly(states: &[(i64, i64)], i: usize, wanted: i64) -> bool {
    votes(states, i)
        .is_some_and(|votes| votes.iter().filter(|vote| **vote == wanted).count() * 2 > votes.len())
}

/// The estimate only sees movement: turning over looks awake to it, and lying awake looks asleep.
/// So where the ring says asleep, awake becomes light sleep, and a stretch the ring calls awake
/// becomes awake. Elsewhere the estimate stays.
fn trust_the_ring(stages: &mut [i64], from: i64, states: &[(i64, i64)]) {
    let ring_says: Vec<Option<i64>> = (0..stages.len() as i64)
        .map(|epoch| {
            let middle = from + epoch * EPOCH_DS + EPOCH_DS / 2;
            let after = states.partition_point(|(ds, _)| *ds < middle);
            let nearest = (after.saturating_sub(1)..states.len().min(after + 1))
                .min_by_key(|i| (states[*i].0 - middle).abs())
                .filter(|i| (states[*i].0 - middle).abs() <= STATE_REACH_DS)?;
            [STATE_ASLEEP, STATE_AWAKE]
                .into_iter()
                .find(|state| mostly(states, nearest, *state))
        })
        .collect();
    let mut epoch = 0;
    for stretch in ring_says.chunk_by(|a, b| a == b) {
        let stages = &mut stages[epoch..epoch + stretch.len()];
        epoch += stretch.len();
        match stretch[0] {
            Some(STATE_ASLEEP) => stages
                .iter_mut()
                .filter(|stage| **stage == AWAKE)
                .for_each(|stage| *stage = LIGHT),
            Some(STATE_AWAKE) if stretch.len() >= MIN_AWAKE_EPOCHS => stages.fill(AWAKE),
            _ => {}
        }
    }
}

fn half_hours(from: i64, to: i64) -> i64 {
    (to - from + HALF_HOUR_DS - 1) / HALF_HOUR_DS
}

/// How many of the half hours between `from` and `to` have at least one reading.
fn covered_half_hours(readings: impl Iterator<Item = i64>, from: i64, to: i64) -> i64 {
    let covered: HashSet<i64> = readings
        .filter(|ds| (from..to).contains(ds))
        .map(|ds| (ds - from) / HALF_HOUR_DS)
        .collect();
    covered.len() as i64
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
    const DAY: i64 = 24 * HOUR;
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
            // Thousands of small writes: waiting for the disk each time takes most of the test.
            conn.pragma_update(None, "synchronous", "OFF").unwrap();
            let ring = Self {
                db,
                conn,
                captured: T0 + 40_000,
            };
            ring.event(0, 0x42, "time_sync", json!({ "unix_time": T0 }));
            ring.bedtime(BED, UP);
            ring
        }

        fn bedtime(&self, start: i64, end: i64) {
            self.event(
                end,
                0x76,
                "bedtime_period",
                json!({ "bedtime_start_ds": start, "bedtime_end_ds": end }),
            );
        }

        /// The ring's own stages, all REM, ending when the first night ends. A page is 26 minutes.
        fn own_stages(&self, pages: i64) {
            for page in 0..pages {
                self.event(
                    UP - pages + page,
                    SLEEP_PHASES,
                    "sleep_phase_data",
                    json!({ "header": page, "phases": vec!["rem"; 52] }),
                );
            }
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
            self.motion_on(0);
        }

        fn motion_on(&self, day: i64) {
            for ds in (BED + day..UP + day).step_by(EPOCH_DS as usize) {
                let seconds = if ds < ASLEEP.start + day { 9 } else { 0 };
                self.event(
                    ds,
                    MOTION,
                    "motion_event",
                    json!({ "motion_seconds": seconds }),
                );
            }
        }

        fn sleep_state(&self, measured: std::ops::Range<i64>, asleep: std::ops::Range<i64>) {
            self.states(measured, |ds| asleep.contains(&ds) as i64);
        }

        fn states(&self, measured: std::ops::Range<i64>, state: impl Fn(i64) -> i64) {
            self.states_every(EPOCH_DS, measured, state);
        }

        fn states_every(
            &self,
            step_ds: i64,
            measured: std::ops::Range<i64>,
            state: impl Fn(i64) -> i64,
        ) {
            for ds in measured.step_by(step_ds as usize) {
                let state = state(ds);
                self.event(
                    ds,
                    SLEEP_PERIOD,
                    "sleep_period_information_2",
                    json!({
                        "sleep_state": state,
                        "average_hr": if state == 2 { 0.0 } else { 70.0 - 10.0 * state as f64 },
                        "motion_count": 4 - 4 * (state % 2),
                    }),
                );
            }
        }

        /// Turning over every 20 minutes, and small movements in the last 40 minutes of sleep.
        fn turning_over(&self) {
            for ds in (BED..UP).step_by(EPOCH_DS as usize) {
                let minute = (ds - BED) / MIN;
                let seconds = match ds {
                    _ if ds >= ASLEEP.end - 40 * MIN && minute % 5 == 0 => 3,
                    _ if minute % 20 == 0 => 8,
                    _ => 0,
                };
                self.event(
                    ds,
                    MOTION,
                    "motion_event",
                    json!({ "motion_seconds": seconds }),
                );
            }
        }

        fn nights(&self) -> Vec<Value> {
            let summary = summary_with_stages(&self.db, 0.0).unwrap();
            summary["nights"].as_array().unwrap().clone()
        }

        fn night(&self) -> Value {
            let nights = self.nights();
            assert_eq!(nights.len(), 1, "{nights:?}");
            nights[0].clone()
        }
    }

    fn asleep_hours(night: &Value) -> f64 {
        night["metrics"]["asleep_min"].as_f64().unwrap() / 60.0
    }

    /// Minutes awake between falling asleep and waking up for good.
    fn awake_during(night: &Value) -> f64 {
        night["metrics"]["waso_min"].as_f64().unwrap()
    }

    #[test]
    fn turning_over_is_not_awake_while_the_ring_says_asleep() {
        let ring = Ring::new("turning");
        ring.heart(BED..UP);
        ring.turning_over();
        ring.sleep_state(BED..UP, ASLEEP);
        let night = ring.night();
        assert_eq!(awake_during(&night), 0.0);
        let hours = asleep_hours(&night);
        assert!((7.3..=7.4).contains(&hours), "asleep {hours} h");

        // Without the ring's word, or with a value nobody knows, the estimate stays.
        let no_signal = Ring::new("turning-no-state");
        no_signal.heart(BED..UP);
        no_signal.turning_over();
        assert!(awake_during(&no_signal.night()) > 20.0);
        let unknown = Ring::new("turning-unknown");
        unknown.heart(BED..UP);
        unknown.turning_over();
        let middle = BED + 2 * HOUR..BED + 5 * HOUR;
        unknown.states(BED..UP, |ds| match ds {
            _ if middle.contains(&ds) => 2,
            _ => ASLEEP.contains(&ds) as i64,
        });
        // Nine turns, two minutes each at most.
        let awake = awake_during(&unknown.night());
        assert!((14.0..=18.0).contains(&awake), "awake {awake} min");
    }

    #[test]
    fn lying_awake_counts_from_five_minutes_on() {
        for (minutes, awake) in [(4, 0.0), (6, 6.0), (60, 60.0)] {
            let ring = Ring::new(&format!("lying-awake-{minutes}"));
            ring.heart(BED..UP);
            ring.motion();
            let from = BED + 4 * HOUR;
            let lying_awake = from..from + minutes * MIN;
            ring.states(BED..UP, |ds| {
                (ASLEEP.contains(&ds) && !lying_awake.contains(&ds)) as i64
            });
            assert_eq!(awake_during(&ring.night()), awake, "{minutes} min");
        }
    }

    /// The ring sends a reading about every 36 s, so the limit isn't exact.
    #[test]
    fn at_the_rings_own_pace_the_limit_is_about_five_minutes() {
        for (minutes, awake) in [(4, 0.0..=0.0), (6, 5.5..=6.5)] {
            let ring = Ring::new(&format!("own-pace-{minutes}"));
            ring.heart(BED..UP);
            ring.motion();
            let from = BED + 4 * HOUR;
            let lying_awake = from..from + minutes * MIN;
            ring.states_every(360, BED..UP, |ds| {
                (ASLEEP.contains(&ds) && !lying_awake.contains(&ds)) as i64
            });
            let counted = awake_during(&ring.night());
            assert!(
                awake.contains(&counted),
                "{minutes} min awake, counted {counted}"
            );
        }
    }

    #[test]
    fn a_thin_asleep_signal_corrects_nothing() {
        let estimate = Ring::new("thin-none");
        let thin = Ring::new("thin-signal");
        for ring in [&estimate, &thin] {
            ring.heart(BED..UP);
            ring.turning_over();
        }
        // 5 of the 9 hours: less than three quarters.
        thin.sleep_state(BED..BED + 5 * HOUR, ASLEEP);
        let awake = awake_during(&estimate.night());
        assert!(awake > 20.0);
        assert_eq!(awake_during(&thin.night()), awake);
    }

    #[test]
    fn readings_beyond_a_gap_do_not_vote() {
        // Two readings say awake, half an hour from any other.
        let alone = BED + 4 * HOUR;
        let mut states: Vec<(i64, i64)> = (BED..UP)
            .step_by(EPOCH_DS as usize)
            .filter(|ds| (ds - alone).abs() > 30 * MIN)
            .map(|ds| (ds, STATE_ASLEEP))
            .chain([(alone, STATE_AWAKE), (alone + EPOCH_DS, STATE_AWAKE)])
            .collect();
        states.sort();
        let mut stages = vec![AWAKE; ((UP - BED) / EPOCH_DS) as usize];
        trust_the_ring(&mut stages, BED, &states);
        let near_them = ((alone - BED) / EPOCH_DS) as usize;
        assert_eq!(stages[near_them - 5..near_them + 7], [AWAKE; 12]);
        assert_eq!(stages[near_them - 80], LIGHT);
    }

    #[test]
    fn a_reading_on_its_own_says_nothing() {
        let alone = BED + 4 * HOUR;
        let mut states: Vec<(i64, i64)> = (BED..UP)
            .step_by(EPOCH_DS as usize)
            .filter(|ds| (ds - alone).abs() > 30 * MIN)
            .map(|ds| (ds, STATE_ASLEEP))
            .chain([(alone, STATE_AWAKE)])
            .collect();
        states.sort();
        let mut stages = vec![LIGHT; ((UP - BED) / EPOCH_DS) as usize];
        trust_the_ring(&mut stages, BED, &states);
        assert!(stages.iter().all(|stage| *stage == LIGHT));

        // Nor does it move the start of sleep: here the ring says awake until 1:00.
        let ring = Ring::new("lone-reading");
        ring.heart(BED..UP);
        ring.motion();
        ring.states(BED + MIN..BED + MIN + EPOCH_DS, |_| STATE_ASLEEP);
        ring.sleep_state(BED + 25 * MIN..UP, BED + HOUR..ASLEEP.end);
        let night = ring.night();
        let stages = night["stages_full"].as_array().unwrap();
        // The smoothing at the end can move the edge by an epoch or two.
        assert!(stages[..118].iter().all(|stage| *stage == AWAKE));
    }

    #[test]
    fn a_gap_in_the_asleep_signal_leaves_the_estimate() {
        let ring = Ring::new("state-gap");
        ring.heart(BED..UP);
        ring.turning_over();
        ring.sleep_state(BED..BED + 3 * HOUR, ASLEEP);
        ring.sleep_state(BED + 4 * HOUR..UP, ASLEEP);
        // Three movements in the hour without readings.
        let awake = awake_during(&ring.night());
        assert!((2.0..=5.0).contains(&awake), "awake {awake} min");
    }

    #[test]
    fn the_asleep_signal_is_counted_per_value() {
        let ring = Ring::new("signal-counts");
        assert_eq!(asleep_signal(&ring.db).unwrap(), json!([]));
        ring.states(BED..BED + 10 * EPOCH_DS, |ds| {
            [0, 0, 1, 1, 1, 1, 1, 1, 1, 2][((ds - BED) / EPOCH_DS) as usize]
        });
        assert_eq!(
            asleep_signal(&ring.db).unwrap(),
            json!([
                { "value": 0, "count": 2, "hr_bpm": 70.0, "motion_count": 4.0 },
                { "value": 1, "count": 7, "hr_bpm": 60.0, "motion_count": 0.0 },
                { "value": 2, "count": 1, "hr_bpm": null, "motion_count": 4.0 },
            ])
        );
        let db = || ring.db.to_str().unwrap().to_string();
        let out: Value = serde_json::from_str(&crate::queries::asleep_signal_json(db())).unwrap();
        assert_eq!(out["values"][1]["count"], 7);
        // It would slow down every refresh, so the summary goes without it.
        let summary: Value =
            serde_json::from_str(&crate::queries::summary_json(db(), 0.0, None)).unwrap();
        assert!(summary["nights"].is_array() && summary.get("asleep_signal").is_none());

        // One damaged row doesn't hide the rest.
        let conn = Connection::open(&ring.db).unwrap();
        conn.execute(
            "UPDATE events SET decoded_json = '{' WHERE ring_timestamp = ?1",
            [BED],
        )
        .unwrap();
        assert_eq!(asleep_signal(&ring.db).unwrap()[0]["count"], 1);
    }

    #[test]
    fn a_missing_database_is_an_error_and_not_no_readings() {
        let out = crate::queries::asleep_signal_json("/no/such/ring.db".into());
        let out: Value = serde_json::from_str(&out).unwrap();
        assert!(out["error"].is_string() && out.get("values").is_none());
    }

    #[test]
    fn a_night_the_ring_did_not_stage_is_estimated() {
        let ring = Ring::new("estimated");
        ring.heart(BED..UP);
        ring.motion();
        ring.sleep_state(BED..UP, ASLEEP);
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
    fn a_mostly_awake_night_is_not_a_full_nights_sleep() {
        let ring = Ring::new("mostly-awake");
        ring.heart(BED..UP);
        ring.motion();
        ring.sleep_state(BED..UP, BED + 5 * HOUR..BED + 8 * HOUR);
        let hours = asleep_hours(&ring.night());
        assert!((2.0..=3.1).contains(&hours), "asleep {hours} h");

        let awake = Ring::new("awake");
        awake.heart(BED..UP);
        awake.motion();
        awake.sleep_state(BED..UP, UP..UP);
        assert!(awake.night()["staging_source"].is_null());
    }

    #[test]
    fn an_asleep_signal_that_stops_early_does_not_cut_the_night_short() {
        let ring = Ring::new("state-stops");
        ring.heart(BED..UP);
        ring.motion();
        ring.sleep_state(BED..BED + 2 * HOUR, ASLEEP);
        assert!(asleep_hours(&ring.night()) > 7.4);
    }

    #[test]
    fn a_missing_end_of_the_asleep_signal_is_not_time_awake() {
        // Still asleep at the last reading, two hours before the end.
        let stops = Ring::new("state-stops-late");
        stops.heart(BED..UP);
        stops.motion();
        stops.sleep_state(BED..BED + 7 * HOUR, ASLEEP);
        let hours = asleep_hours(&stops.night());
        assert!((7.9..=8.4).contains(&hours), "asleep {hours} h");

        // Already asleep at the first reading, an hour into the night. The movement before falling
        // asleep still counts as awake.
        let starts = Ring::new("state-starts-late");
        starts.heart(BED..UP);
        starts.motion();
        starts.sleep_state(BED + HOUR..UP, ASLEEP);
        let night = starts.night();
        let hours = asleep_hours(&night);
        assert!((7.0..=7.4).contains(&hours), "asleep {hours} h");
        let stages = night["stages_full"].as_array().unwrap();
        assert!(stages[90..120].iter().any(|code| *code != AWAKE));

        // Awake at the last reading: the rest is awake too.
        let awake = Ring::new("state-stops-awake");
        awake.heart(BED..UP);
        awake.motion();
        awake.sleep_state(BED..BED + 7 * HOUR, BED + 40 * MIN..BED + 6 * HOUR);
        let hours = asleep_hours(&awake.night());
        assert!((5.0..=5.4).contains(&hours), "asleep {hours} h");
    }

    #[test]
    fn a_gap_before_a_last_asleep_reading_is_not_time_awake() {
        // Two hours without readings at the end of the night, then two more that say asleep.
        let end = Ring::new("gap-at-the-end");
        end.heart(BED..UP);
        end.motion();
        end.sleep_state(BED..BED + 7 * HOUR, ASLEEP);
        end.states(UP - 2 * MIN..UP - MIN, |_| STATE_ASLEEP);
        let hours = asleep_hours(&end.night());
        assert!((7.9..=8.4).contains(&hours), "asleep {hours} h");

        // One reading that says asleep, then none for an hour.
        let start = Ring::new("gap-at-the-start");
        start.heart(BED..UP);
        start.motion();
        start.states(BED + MIN..BED + MIN + EPOCH_DS, |_| STATE_ASLEEP);
        start.sleep_state(BED + HOUR..UP, ASLEEP);
        let night = start.night();
        let stages = night["stages_full"].as_array().unwrap();
        assert!(stages[90..120].iter().any(|code| *code != AWAKE));
    }

    #[test]
    fn a_stray_awake_reading_next_to_a_gap_does_not_make_the_gap_awake() {
        // Two hours without readings at the end, with one or two that don't say asleep after them.
        for (name, state, count) in [
            ("stray-awake", STATE_AWAKE, 1),
            ("two-awake", STATE_AWAKE, 2),
            ("stray-unknown", 2, 1),
        ] {
            let end = Ring::new(name);
            end.heart(BED..UP);
            end.motion();
            end.sleep_state(BED..BED + 7 * HOUR, ASLEEP);
            end.states(UP - 2 * MIN..UP - 2 * MIN + count * EPOCH_DS, |_| state);
            let hours = asleep_hours(&end.night());
            assert!((7.9..=8.4).contains(&hours), "{name}: asleep {hours} h");
        }

        // They can also be the last before the gap.
        for count in [1, 2] {
            let before = Ring::new(&format!("{count}-before-the-gap"));
            before.heart(BED..UP);
            before.motion();
            let wakes = BED + 7 * HOUR - count * EPOCH_DS;
            before.sleep_state(BED..BED + 7 * HOUR, ASLEEP.start..wakes);
            let hours = asleep_hours(&before.night());
            assert!((7.9..=8.4).contains(&hours), "{count}: asleep {hours} h");
        }

        // The same at the start: one awake reading, then none for an hour.
        let start = Ring::new("stray-at-the-start");
        start.heart(BED..UP);
        start.motion();
        start.states(BED + MIN..BED + MIN + EPOCH_DS, |_| STATE_AWAKE);
        start.sleep_state(BED + HOUR..UP, ASLEEP);
        let night = start.night();
        let stages = night["stages_full"].as_array().unwrap();
        assert!(stages[90..120].iter().any(|code| *code != AWAKE));

        // Or two, right before the sleep.
        let start = Ring::new("two-after-the-gap");
        start.heart(BED..UP);
        start.motion();
        start.sleep_state(BED + HOUR..UP, BED + HOUR + 2 * EPOCH_DS..ASLEEP.end);
        let night = start.night();
        let stages = night["stages_full"].as_array().unwrap();
        assert!(stages[90..120].iter().any(|code| *code != AWAKE));

        // Three close together do settle it: not asleep at the end, also with the unknown value.
        for (name, state) in [("three-awake", STATE_AWAKE), ("three-unknown", 2)] {
            let over = Ring::new(name);
            over.heart(BED..UP);
            over.motion();
            over.sleep_state(BED..BED + 7 * HOUR, ASLEEP);
            over.states(UP - 2 * MIN..UP - 2 * MIN + 3 * EPOCH_DS, |_| state);
            let hours = asleep_hours(&over.night());
            assert!((6.0..=6.7).contains(&hours), "{name}: asleep {hours} h");
        }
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
        ring.own_stages(20);
        let night = ring.night();
        assert_eq!(night["staging_source"], "ring");
        assert_eq!(night["deep_pct"].as_f64(), Some(0.0));
    }

    #[test]
    fn a_partly_staged_night_stays_the_rings() {
        let ring = Ring::new("partly");
        ring.heart(BED..UP);
        ring.motion();
        ring.own_stages(8);
        let night = ring.night();
        assert_eq!(night["staging_source"], "ring");
        assert_eq!(night["staging_complete"], false);
    }

    #[test]
    fn only_the_night_without_the_rings_stages_is_estimated() {
        let mut ring = Ring::new("mixed");
        ring.heart(BED..UP);
        ring.motion();
        ring.own_stages(20);
        let ring_only = ring.night();
        ring.captured += 86_400;
        ring.event(
            UP + DAY,
            0x42,
            "time_sync",
            json!({ "unix_time": T0 + (UP + DAY) / 10 }),
        );
        ring.bedtime(BED + DAY, UP + DAY);
        ring.heart(BED + DAY..UP + DAY);
        ring.motion_on(DAY);

        let mut nights = ring.nights();
        nights.sort_by_key(|night| night["start_unix"].as_i64());
        let sources: Vec<_> = nights
            .iter()
            .map(|night| &night["staging_source"])
            .collect();
        assert_eq!(sources, ["ring", "signals"]);
        assert_eq!(nights[0]["stages_full"], ring_only["stages_full"]);
    }

    #[test]
    fn a_failed_check_counts_as_ring_stages() {
        assert!(may_have_ring_stages(Path::new("/nonexistent/ring.db")));
        assert!(!may_have_ring_stages(&Ring::new("none").db));
    }

    #[test]
    fn readings_from_before_a_reboot_stay_out() {
        let mut ring = Ring::new("reboot");
        ring.motion();
        // Ten days later the ring time starts over, and only that night has heart rate.
        ring.captured += 864_000;
        ring.event(0, 0x42, "time_sync", json!({ "unix_time": T0 + 864_000 }));
        ring.heart(BED..UP);
        let readings = Readings::open(&ring.db).unwrap();
        let old = readings.night(BED, UP, ring.captured - 864_000).unwrap();
        let new = readings.night(BED, UP, ring.captured).unwrap();
        assert!(old.hr.is_empty() && !old.motion.is_empty());
        assert!(new.motion.is_empty() && !new.hr.is_empty());
    }
}
