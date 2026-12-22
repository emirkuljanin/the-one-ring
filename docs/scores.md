# Metrics, trends and scores

This page holds every metric definition, trend method and score formula the app uses. Write the definition here **before or with** the code. Pure functions in `core/.../domain/{trends,scoring}` implement it, and synthetic fixtures test it.

## Principles
- **Transparent:** every input, weight and baseline is written down here.
- **Personal baselines:** compare against the user's own history (prior nights only), not population norms.
- **Graceful with gaps:** a missing input lowers confidence. It's never treated as zero. Show "not enough data" rather than a fake number.
- **Not medical advice:** the UI and README say so.
- **Ours, not Oura's:** we don't reproduce Oura's formulas or names. Our names are **Recharge**, **Rest** and **Motion** (`docs/product.md`).

## Metric definitions
| Metric | Source (`docs/data-model.md`) | Unit | Notes |
|---|---|---|---|
| Resting HR | main sleep `nights[].rhr` | bpm | Lowest overnight HR |
| HRV | main sleep `nights[].hrv_ms` | ms | Overnight mean RMSSD |
| Hourly heart rate | `hourly_hr_json.hours[]`: `low`, `high`, `median` | bpm | Per hour of the local clock, today only. The bar runs from the 5th to the 95th percentile, so one misread beat is not "the peak". Hours without a measurement are gaps |
| Asleep time | main sleep `nights[].metrics.asleep_min` | min | Totals and scores use this. Stacked stage bars use stage minutes (data-model.md), so a bar's height can differ by a few minutes. For a partly staged night the stage minutes are too low: its bar is marked, and left out of the range |
| Time in bed | main sleep `end_unix − start_unix` | min | So it matches the bedtime and wake time on screen. `in_bed_h` (rounded to 0.1 h) picks the main sleep, and fills in when a time is missing |
| Sleep efficiency | main sleep `nights[].efficiency` | % | |
| Stage shares | stage minutes ÷ all staged minutes in bed, awake included | % | Stage minutes: data-model.md. Equal to upstream's `*_pct` (apart from rounding) only on a night the ring staged fully: see data-model.md, and signal-staged nights are smoothed after upstream computes its shares. Upstream's are the fallback when a night has no `stages_full` |
| Hypnogram | `nights[].stages` (display) / `stages_full` (30 s) | stage code | 1 deep, 2 light, 3 REM, 4 awake |
| SpO2 (night) | main sleep `nights[].spo2_mean`; curve `series_t.spo2` | % | Null when measurement is off |
| Skin temperature | main sleep `nights[].skin_temp` | °C | Trend uses the deviation from the baseline |
| Breathing rate | main sleep `nights[].breath_rate` | /min | |
| Steps, active kcal | `activity_daily[date]` | steps, kcal | Estimated from movement, not counted. Steps are rounded to 100 upstream. A calendar day, not a wake date |
| Battery | `device.battery_pct`, `battery_history` | % | Last reading logged by the ring |

**Main sleep:** for each `wake_ymd`, the night with the longest `in_bed_h` among those with `in_bed_h >= 3.0`. Day-level metrics come from it.

## Trends
The standard method, unless a screen spec says otherwise:
- **Series:** one value per wake date over the window (14 or 30 nights). Missing nights are `null` gaps.
- **Baseline:** for each night, the median of the previous 14 valid nights, at most 60 days back. These may come from before the displayed window, since the summary holds 60 nights. If fewer than 5 of the last 14 nights are valid, use every valid night of those 60 days (the **60-night fallback**). Below 5 valid nights in total, there's no baseline yet.
- **Band:** baseline ± max(1.4826 × MAD, **minimum half-width**) over the same nights. The minimum stops the band collapsing to a line when the values are integers and MAD = 0. Minimums: SpO2 1 %, RHR 1 bpm, HRV 3 ms, skin temperature 0.1 °C, asleep time 15 min, steps 500, breathing rate 0.5 /min. A band never passes a value that can't exist (SpO2 stops at 100 %).
- **z-score** for scores: (value − baseline) / max(1.4826 × MAD, minimum half-width).
- **"vs usual":** today's value minus the baseline, shown as a signed difference with the unit.

## Scores
_None defined yet. The first is **Recharge** (phase 5). Use the template below with `Status: Proposed`. The owner flips it to `Accepted`._

## Score defaults (use unless a score documents otherwise)
- **Scale anchor:** a night at your usual (z = 0) scores **75**. That way "typical" reads as a good, ordinary day, not 50.
- **One-sided** sub-score (higher is better, e.g. HRV; or lower is better, e.g. RHR, by using −z): `clamp(75 + 12.5·z, 0, 100)`. So +2σ gives 100 and −2σ gives 50.
- **Two-sided** sub-score (any deviation is worse, e.g. skin-temperature deviation, breathing rate): `clamp(90 − 20·|z|, 0, 100)`. So usual gives 90, ±1σ gives 70 and ±2σ gives 50.
- **Target-based** sub-score (asleep time vs need): the need is `sleep_debt.need_h` (upstream's computed personal need: allowed as an input, product.md → Scores), or 8 h. Sub-score = `clamp(100 × asleep / need, 0, 100)`.
- **Confidence** = (sum of available weights / sum of all weights) × min(1, n / 14), where n is the **smallest** baseline-night count among the inputs used. Show "low confidence" below 0.6.
- **Null** when the available weight is below 0.5, or there are fewer than 5 baseline nights.
- **Internal names** such as `Contributor` and `ScoreResult` are fine in code. The **UI** label is "What moved it", never "Contributors".

## Score template
```
### <Name> (0–100). Status: Proposed | Accepted
Question:     what it answers
Inputs:       metric (from the table above), window, minimum data
Baseline:     method (default: Trends → Baseline, with the 60-night fallback and ≥5 nights)
Formula:      sub-scores (Score defaults above), weights, weighted mean of the available sub-scores
Missing data: renormalisation, confidence, null threshold
Tests:        fixture names in commonTest
Changelog:    date, what changed, why
```
