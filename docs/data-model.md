# Data model

The Rust core owns the SQLite database ([ADR 0005](adr/0005-data-ownership.md)). Kotlin sees it only through the `ring-bridge` query functions. This page maps those JSON contracts to our DTOs (`core/.../data/dto`) and domain models (`core/.../domain/model`).

## Where to read the upstream source
The JSON is built by open_health `crates/oura-summary/src/lib.rs` → `build_summary()`, at the pinned rev in `docs/upstream.md`. Read it locally, with no network needed, once Cargo has fetched it:
```
%USERPROFILE%\.cargo\git\checkouts\open_health-*\febcdf3\crates\oura-summary\src\lib.rs
```
- The night object is built around `let mut night_json = json!({` (about line 2624).
- The device block is around `"battery_pct"` (about line 3026).
- The top-level object is at the end of `build_summary` (about line 3119).
- `hourly_hr_json` is built in `hourly_hr.rs`.

Field names below were checked against that rev. **When you use a field not listed here, add it here.**

## Conventions
- **One shared `Json` instance**, in `core/.../data/JsonFormat.kt`:
  ```kotlin
  Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
  ```
- DTOs: `@Serializable`, snake_case via `@SerialName`, **every field nullable** with a default of `null`. Decode only the fields you use. Partial DTOs are fine, since unknown keys are ignored.
- Every JSON query can return `{ "error": "…" }` instead. The repository checks for that first and maps it to a failure. **One exception:** check whether `ring.db` exists before calling `summary_json`, because a missing or empty DB makes upstream return `"no decoded events in … — run oura sync first"`. That case is `NoData`, not an error: map an error starting with `no decoded events` to `NoData(NotSynced)` too. Never show the file path.
- **Time:**
  - `*_unix` fields are unix **seconds**.
  - `start_ds`/`end_ds`/`raw_*_ds` are **ring-clock deciseconds**, not wall time. Never show them.
  - Clock strings such as `start`, `end`, `date`, `ymd` and `*_hm` are preformatted for the `tz_offset_hours` the query was called with.
- **Time zone:** pass `tzOffsetHours: Double` (fractional allowed) from `TimeZone.currentSystemDefault().offsetAt(clock.now())`. Inject the `Clock` and `TimeZone` into the repository so tests can fix them.
- **A "day" is a wake date** (`wake_ymd`, `"YYYY-MM-DD"`). Several sleeps (naps) can share one wake date. The **main sleep** for a wake date is the longest one with `in_bed_h >= 3.0`, which is upstream's `MIN_BASELINE_SLEEP_DS` = 3 h. Day-level metrics come from the main sleep. **Exception:** activity (`activity_daily`, `activity_profile`) is keyed by calendar date.

## `summary_json(dbPath, tzOffsetHours, person)`: top-level keys
`person` (sex, age, weight) is who the calories are for; null means upstream's default person (ADR 0009).

| Key | Type | Use |
|---|---|---|
| `nights` | array of Night (below), oldest → newest | Sleep, Heart, SpO2, Today |
| `device` | Device object (below) | Device screen, battery |
| `activity_daily` | object keyed by **calendar** date (local midnight to midnight, not a wake date) → `{ steps, active_kcal, total_kcal, distance_m }` | Activity, Today. **All estimates** from movement intensity (MET per minute): 105 steps a minute from 2.5 MET, 150 from 7 MET, rounded to 100; distance = steps × 0.762 m; active kcal = MET above rest × weight. We correct upstream's totals (Corrected activity below). `total_kcal` adds the resting calories of a whole day, also for today. Weight, age and sex come from `person`. Without it, upstream uses a 30-year-old man of 75 kg: say so next to the calories |
| `activity_profile` | object keyed by calendar date → 96 numbers | Activity: average MET above rest per quarter-hour. Activity and Today: the active hours in Motion (`docs/scores.md`). **0 also means "no data"** (ring not worn, or later than now) |
| `activity` | array of sessions | Always empty here: classifying them needs a model we don't ship |
| `sleep_debt` | `{ need_h, valid_days, window_days, … }` | `need_h` = personal sleep need in hours, the default target for asleep-time sub-scores (docs/scores.md) |
| `vitals` | `{ hrv: Trend, rhr: Trend, hr: { latest, date, hm, at_unix } }` | Latest HR. **`vitals.*.series` has no dates**, so build trends from `nights[]` instead |
| `digest`, `symptoms`, `illness`, `cardio`, `fitness` | upstream interpretations | Diagnostics only, labelled "upstream reference" ([product.md](product.md#scores)) |
| `generated_at` | double, unix s, the "now" the summary was computed at | Battery age (`product.md`), and staleness of a cached summary |
| `profile` | `{ sex: "F"\|"M"\|"O", age, height_m, weight_kg, ring_size }` | Who the calories were really made for. Only call them the user's when it matches `person` |
| `tz`, `clock` | metadata | Diagnostics |

### Night (`nights[i]`)

| Field | Type | Meaning |
|---|---|---|
| `wake_ymd` | string | Wake date: the day key |
| `ymd`, `date` | string | Start date (`ymd`) and a display label |
| `start_unix`, `end_unix` | long | Bedtime and wake time, unix s |
| `start`, `end` | string `HH:mm` | Local bedtime and wake time |
| `in_bed_h` | double | Hours in bed (≥ 3.0 means a main-sleep candidate) |
| `rhr` | number? | **Resting HR** = lowest overnight HR (bpm) |
| `hrv_ms` | number? | Overnight mean HRV (RMSSD, ms) |
| `spo2_mean` | number? | Mean overnight SpO2 %, rounded (upstream clamps samples to 85–100). Null when SpO2 measurement is off |
| `skin_temp` | number? | Nightly skin temperature (°C, 0.1) |
| `breath_rate` | number? | Breaths/min |
| `deep_pct`, `light_pct`, `rem_pct`, `wake_pct` | number? | Stage shares % |
| `efficiency` | number? | Sleep efficiency % |
| `metrics` | object? | `asleep_min`, `sol_min` (latency), `rem_latency_min`, `waso_min`, `awakenings`, `cycles`, `frag_index`, … |
| `stages` | int array? | Hypnogram **downsampled to ≤ 120 cells**, for display |
| `stages_full` | int array? | Full hypnogram, **30 s epochs**, starting at `stages_t0_unix` (or `start_unix` when that is null). `stages_t0_unix` is a **float**, unlike `start_unix` |
| `stages_5min` | int array? | 5-minute aggregation |
| `staging_source` | string? | Who staged it: `"ring"` (the ring's own hypnogram), `"nssa"` (Oura-format staging), `"signals"` (our estimate, below), or null |
| `staging_complete` | bool | Every epoch has a valid stage |
| `series_t` | `{ hr, hrv, temp, spo2, motion }`, each `[[unix_s, value], …]` | Overnight curves on a true time axis. Samples are irregular (whenever the ring measured), sorted by time, and missing stretches are simply absent: draw a gap when two samples are more than 10 min apart. SpO2 values are integer %, HR bpm, HRV ms, temp °C |
| `series` | same lanes, unitless index | Legacy iOS contract: prefer `series_t` |
| `autonomic` | object? | Mean HR/HRV per stage |
| `sleep_score` | object? | **Upstream** score: Diagnostics only |

**Stage codes:** `1` = deep, `2` = light, `3` = REM, `4` = awake, anything else = unknown or no data.
- **Stage minutes:** count codes in `stages_full` × 0.5 min. If `stages_full` is null, use `*_pct` × in-bed minutes. Codes outside 1–4 count for nothing. Upstream leaves `metrics` (and so `asleep_min`) null for a night with any such code
- `*_pct` are rounded shares. For nights the ring staged, upstream divides by **all** epochs in bed, those without a stage included. So on a partly staged night they add up to less than 100 %, and they are lower than ours (scores.md → Stage shares), which divide by the staged minutes only.
- **Hypnogram time axis:** epoch `i` starts at `stages_t0_unix + 30·i` (falling back to `start_unix`).
- The display array `stages` spans `start_unix…end_unix` evenly. Sleep stages need **no ML model**: they come from the ring, or else from our estimate.
- **Estimated stages** (`rust/ring-bridge/src/staging.rs`): `build_summary` only knows the ring's own stages (`sleep_phase_data`), and a night can arrive without any. For those nights we run upstream's model-free estimate on heart rate, HRV (`hrv_event`) and movement (`motion_event`).
  - The ring's own stages always win, also when they arrive later.
  - The ring's asleep signal (`sleep_period_information_2.sleep_state`) sets when sleep starts and ends, because lying still looks like sleep to the estimate. When that signal is missing for more than a quarter of the time in bed, the whole time in bed is estimated. The time before the first or after the last asleep reading is awake only when at least 3 readings close together there settle it. Otherwise it is estimated too: no reading isn't the same as awake, and neither is a stray one, whatever it says. When it is there but never says asleep, there is no estimate.
  - The same signal corrects the time awake in between, because the estimate only sees movement. Where the ring says asleep, awake becomes light sleep, because turning over isn't being awake; deep and REM sleep stay as estimated. Where it says awake for about 5 minutes or longer, the whole stretch is awake, whatever the estimate said. Without the signal for at least three quarters of the time in bed, nothing is corrected.
    - A reading counts for the time within 3 minutes of it, and the majority of 3 to 5 readings decides, none of them more than 3 minutes from the middle one, so a single odd one changes nothing. Fewer than 3 say nothing. Where readings are missing, the estimate stays.
    - `sleep_state` is 1 for asleep and 0 for awake. The ring can also send **2, and nobody has documented what that means**. Upstream doesn't treat it as asleep. Here it says neither: during the night the estimate stays, and before the first or after the last asleep reading it counts as awake, unless it's a stray one. The counts in Diagnostics (`asleep_signal_json`) are there to find out.
    - Only checked with made-up nights so far.
  - There is no estimate without movement data, or with heart rate in fewer than half of the half hours.
- **Corrected activity** (`rust/ring-bridge/src/activity.rs`): upstream gives steps for every minute from 2.5 MET, also for tossing in bed, and adds a minute up again when the ring sends it again. We work out its totals again from the same minutes:
  - Minutes in bed give no steps, and so no distance. In bed is `start_unix` to `end_unix` of every sleep in `nights`, naps included. A trip to the bathroom at night isn't counted either.
  - Every minute counts once, for the calories too. When two packets cover the same minute, the one with more movement counts. The same minute means at most 30 seconds apart: if the ring sent a copy further off than that, part of it would still count twice. Movement in bed does burn calories.
  - Until the ring has sent the night's bedtime, its movement can still show up as steps.
  - A day stays as upstream has it when we can't reproduce upstream's totals from the stored minutes.
  - `activity_profile` isn't corrected: it shows movement, at night too.

### Device (`device`)

| Field | Type | Meaning |
|---|---|---|
| `battery_pct` | int? | Last battery % the ring logged (from `debug_data` events drained by sync) |
| `battery_v` | double? | Voltage |
| `battery_recorded`, `battery_recorded_hm` | string? | When that reading was logged (date, `HH:mm`) |
| `battery_fresh_hours` | double? | Age of the reading in hours |
| `battery_history` | `[[unix_s, pct], …]`, oldest first, only 0–100 % and dated readings, the 14 days before the newest one | Battery chart, and the exact time of the headline reading |
| `measuring` | `[{ name, on: bool, feature }]` with `feature` ∈ `daytime_hr`, `spo2`, `exercise_hr`, `real_steps`, `cva_ppg` | Whether each measurement is producing data: upstream infers it from the last 10 days before the newest event (it would use the ring's own setting from `feature_modes.json`, which this app never writes). So `on` stays true for up to 10 days after a measurement stops, and the UI must not state a ring setting as a fact. `on: false` for `spo2` or `daytime_hr` means no such data in those 10 days: show the "hasn't measured … lately" explainer, unless the ring has said itself whether it measures (`RingSettings.measurements`, asked at every sync): that answer wins |
| `insights` | array | Upstream hints (Diagnostics) |
| `days_of_data`, `observed_days`, `nights`, `total_events`, `decoded_events`, `event_counts`, `streams`, `next_cursor` | numbers/arrays | Data-health panel |

There are also `serial`, `firmware` and MAC fields, the same as in `quick_summary_json`. **Never read, display or log the MAC.** Show the serial redacted to its last 4 characters.

## Other queries

| Function | Returns | Used for |
|---|---|---|
| `hourly_hr_json(db, tzHours: Double, days)` | `hours[]`: `{unix, ymd, hour, low, high, median, min, max, count}` per hour with beats, plus `latest`. `low` and `high` are the 5th and 95th percentile. `days` counts back from the newest reading | Heart screen, "today" bars |
| `asleep_signal_json(db)` | `values[]`: `{value, count, hr_bpm, motion_count}`, one per value the ring ever sent. Ours, not upstream's: how often each `sleep_state` came over all the data, with the average heart rate and movement count (0–119) at those moments. `hr_bpm` is null when none was measured. It reads every such event, so it runs only while Diagnostics is open | Diagnostics → "The ring's asleep signal" |
| `quick_summary_json(db)` | `{ serials, device{serial, hardware_id, firmware, api_version, mac, updated_unix, last_sync_unix, next_cursor}, event_counts, total_events, raw_events, decoded_events }`, fast, no history scan. **No battery** | Last sync |
| `events_json(db, filter, limit)` | `{ counts, events }` | Diagnostics → raw event browser |
| `backup_database(db, dest)` | `ULong` bytes (Rust `u64`; map it to `Long` in `ffi/`), throws `SyncException` | Data export ([product.md](product.md#feature-defaults)) |
| `database_integrity(db)` | `"ok"` or a problem description (throws) | Diagnostics |
| `rmssd(ibi)` | double | HRV from inter-beat intervals (tests, Diagnostics) |
| `is_valid_key_hex(hex)` | bool | Key import validation |

## DTOs and domain models (add rows as you create them)

| JSON | DTO | Domain model | Status |
|---|---|---|---|
| `summary_json` (top level) | `SummaryDto`: `error`, `generated_at`, `nights`, `device`, `activity_daily`, `activity_profile`, `profile`, `sleep_debt` | `Summary` (`mainSleeps`, `lastNight`, `spo2MeasurementOn`, `activityDays`, `caloriesFor`, `sleepNeedHours`) | built (phase 2, step 1) |
| `nights[]` | `NightDto`: `wake_ymd`, `start_unix`, `end_unix`, `in_bed_h`, `rhr`, `hrv_ms`, `spo2_mean`, `skin_temp`, `breath_rate`, `efficiency`, `deep_pct`, `light_pct`, `rem_pct`, `wake_pct`, `stages_full`, `stages_t0_unix`, `staging_source` | `Night` (`hypnogram`, `stageMinutes`, `stagesEstimated`) | built |
| `sleep_debt` | `SleepDebtDto`: `need_h` | `Summary.sleepNeedHours` | built |
| `nights[].metrics` | `NightMetricsDto`: `asleep_min` | `Night.asleepMin` | built |
| `nights[].series_t` | `NightSeriesDto`: `spo2` | `Night.spo2Curve` (`TimedValue`; `stretches()` splits it at gaps) | built |
| `device.measuring[]` | `DeviceDto`: `measuring`; `MeasuringDto`: `feature`, `on` | `Summary.spo2MeasurementOn` | built (SpO2 only) |
| `device` | `DeviceDto`: `serial`, `firmware`, `total_events`, `battery_pct`, `battery_fresh_hours`, `battery_history` | `RingInfo` (the serial already shortened to "…1234") and `Battery` (`percent`, `recordedAt`, `history`) | built |
| `profile` | `ProfileDto`: `sex`, `age`, `weight_kg` | `Summary.caloriesFor`: `User` (the person asked for), `DefaultPerson`, or `Unknown` | built |
| `activity_daily[date]` | `ActivityDayDto`: `steps`, `active_kcal`, `total_kcal`, `distance_m` | `ActivityDay` (with `intensityByHour` from `activity_profile`: the average of four quarter-hours) | built |
| `asleep_signal_json` | `AsleepSignalDto`: `error`, `values`; `AsleepSignalValueDto`: `value`, `count`, `hr_bpm`, `motion_count` | `AsleepSignal` | built |
| `hourly_hr_json` | `HourlyHrDto`: `error`, `hours`; `HourDto`: `ymd`, `hour`, `low`, `high`, `median` | `HourHeartRate` | built |
