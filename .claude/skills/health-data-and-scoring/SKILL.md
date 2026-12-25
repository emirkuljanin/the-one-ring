---
name: health-data-and-scoring
description: Working with the ring's health data in The One Ring, covering where each metric lives in summary_json (nights, stages/hypnogram, RHR, HRV, SpO2, battery, activity), DTO and domain mapping, wake dates and main-sleep selection, time zones, upstream-vs-ours reuse policy, metric and trend definitions, and the method for defining, documenting and testing our own scores (Recharge, Rest, Motion). Use when decoding summary JSON, adding a metric, trend or chart data, or creating or changing any score.
---

# Health data and scoring

## Find the data first
1. `docs/data-model.md` has the field map for `summary_json` (nights, device, activity, vitals) and the other queries, plus the local path of the upstream source.
2. If a field isn't listed, read upstream `build_summary` at that path, then **add the field to data-model.md**.
3. Only if the data truly isn't there, consider a Rust change (`rust-ffi-bridge` skill).

Things that are easy to get wrong:
- **Sleep stages exist without any ML model.** `nights[].stages` (≤ 120 display cells) and `stages_full` (30 s epochs) come from the ring's own hypnogram, or else from our estimate (`staging.rs`, `staging_source: "signals"`: docs/data-model.md → Estimated stages). Codes: 1 deep, 2 light, 3 REM, 4 awake. Only the cardiovascular-age model, activity-session classification and the ML stager are absent.
- **Resting HR** is `nights[].rhr` (the lowest overnight HR). **HRV** is `nights[].hrv_ms` (overnight RMSSD).
- **Trends come from `nights[]`**, keyed by `wake_ymd`. `vitals.*.series` has no dates, so don't use it.
- **Main sleep:** for each wake date, the longest night with `in_bed_h >= 3.0`. Naps are excluded from day-level metrics.
- `start_ds`/`end_ds` are ring deciseconds. Use `start_unix`/`end_unix`.
- **Battery** is already in `summary_json.device.battery_*`, from events the sync drains. It needs no ring command.
- **SpO2/HR off:** `device.measuring[]` (`feature` `spo2`/`daytime_hr`, `on: false`). After self-pairing these are off until enabled on the Device tab (tier 2; `ring-safety` skill). `RingSettings.measurements` holds the ring's own setting, read at every sync; `device.measuring[]` is inferred from the data. Empty data usually means this.

## Data path
`RingCore.summaryJson(dbPath, tzOffsetHours: Double)` → `SummaryRepository` (checks `{"error"}`, decodes with the shared `JsonFormat`) → `SummaryDto` (partial, nullable) → domain models → trends and scores (pure functions) → ViewModel → UiState.
- Domain models use units in their names (`restingHrBpm`, `hrvRmssdMs`, `spo2Percent`, `asleepMin`), and `null` means "not measured".
- Time: inject `Clock` and `TimeZone`. The tz offset is a fractional `Double` (`kmp-conventions` → Time). Pass `today: LocalDate` into pure functions.
- Cache the decoded summary. `SummaryRepository` exposes `StateFlow<SummaryState>` so all screens share one decode. `SummaryState` is `Loading | NoData(reason: NotPaired | NotSynced) | Ready(summary) | Failed(error: RingError)`, and `refresh(): Result<Summary>`.
- **No data yet:** before calling Rust, check that `AppPaths.dbPath` exists (kotlinx-io `SystemFileSystem.exists`; kotlinx-io is allowed by the Libraries policy). If it doesn't exist, the state is `NoData(NotPaired)` when no ring is paired (or no `PairedRingStore` exists yet), and otherwise `NoData(NotSynced)`. Never let Rust create an empty DB just to read it. `AppContainer` loads it once at the start, when the settings are read, and again when the data source or the linked ring changes. `SyncCoordinator` refreshes it after a sync, and a screen on Retry. Screens never ask for the first load.

## Upstream vs ours
- Use upstream's **per-night measurements** as raw inputs: `rhr`, `hrv_ms`, stages, `metrics.*`, `spo2_mean`, `skin_temp`, `breath_rate`, `activity_daily`. We correct two of them in `ring-bridge` (docs/data-model.md): missing stages are estimated (`staging.rs`), and steps in bed and repeated minutes are taken out of `activity_daily` (`activity.rs`).
- Compute **our own baselines, trends and scores** in Kotlin, so they're transparent and testable.
- Upstream interpretations (`sleep_score`, `digest`, `symptoms`, `illness`, `cardio`, `vitals.*.baseline`) appear only under Device → Diagnostics, labelled "upstream reference". Never present them as our scores.

## Metrics and trends: where the definitions live
`docs/scores.md` has three parts:
- **Metric definitions:** which field, which unit, and how the main sleep is chosen.
- **Trends:** windows, baseline method and band.
- **Scores.**

Add a definition there whenever you introduce a metric or trend. Standard trend, unless a spec says otherwise:
- one value per wake date
- missing nights stay gaps (`null`), never 0
- the baseline is the **14-night rolling median**, using prior nights only
- the band is median ± 1.4826·MAD, clamped to sensible units
- fewer than 5 prior nights means no band

## Designing a score (no blocking approval; it ships as **Proposed**)
Names come from `docs/product.md`: **Recharge** (recovery), **Rest** (sleep) and **Motion** (activity). Never use Oura's terms.
1. **Question:** the one question it answers.
2. **Inputs:** the domain fields, the window, and the minimum data needed.
3. **Baseline:** personal, from prior nights only. Use `docs/scores.md` → Trends: the 14-night median and MAD, the 60-night fallback, the minimum half-width and at least 5 nights.
4. **Formula:** use `docs/scores.md` → **Score defaults**: anchor 75, one-sided `clamp(75 + 12.5·z)`, two-sided `clamp(90 − 20·|z|)`, target-based for asleep time vs `sleep_debt.need_h`, plus the confidence formula. Combine as a weighted mean, and keep it simple and explainable.
5. **Missing data:** renormalise the weights over the inputs you have, lower the confidence, and return `null` below the minimum.
6. **Document** it in `docs/scores.md` with the template, status **Proposed**.
7. **Implement** it as a pure function:
   ```kotlin
   fun recharge(mainSleeps: List<Night>, sleepNeedHours: Double?): ScoreResult
   // ScoreResult(value: Int?, usual: Int?, confidence: Double, contributors: List<Contributor>, noScore: NoScore?)
   ```
   It lives in `core/.../domain/scoring/`, with no I/O and no clock reads. `Recharge.kt` and `Rest.kt` (nights) and `Motion.kt` (days) are the examples. `Score.kt` has the shared types and sub-scores, and `ScoreParts.kt` the shared arithmetic. The card and its wording are shared too: `ScoreResult.toCard` in `ui/components/ScoreLabels.kt`.
8. **Test** it with synthetic series from `:core-testing`:
   - typical, bad night, missing input
   - cold start (< 5 nights)
   - clamping
   - monotonicity (better HRV never lowers Recharge)
   - renormalisation
9. Show it with a "beta" label, and list it in your reply for the owner's review. The owner flips it to **Accepted**.

## Claims
No medical claims. Say "compared with your usual", never "healthy" or "abnormal". The disclaimer appears in the README and in Device → About.
