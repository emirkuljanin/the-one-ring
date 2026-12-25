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
| Live heart rate | the time between heartbeats, sent by the ring during the measurement (not stored) | bpm | Now: over the last 5 beats, because a single interval changes with every breath. Average: all beats ÷ the sum of their intervals. Lowest and highest: of any 5 beats in a row. No number with fewer than 5 beats, or after 5 s without one; then only beats since that gap count for "now". The picture's rings: the average interval of each 5 s with at least 2 beats, as a pulse; the slowest is the thinnest, and 10 bpm more (or the fastest, if that is further away) is the thickest |
| Asleep time | main sleep `nights[].metrics.asleep_min` | min | Totals and scores use this. Stacked stage bars use stage minutes (data-model.md), so a bar's height can differ by a few minutes. For a partly staged night the stage minutes are too low: its bar is marked, and left out of the range |
| Time in bed | main sleep `end_unix − start_unix` | min | So it matches the bedtime and wake time on screen. `in_bed_h` (rounded to 0.1 h) picks the main sleep, and fills in when a time is missing |
| Sleep efficiency | main sleep `nights[].efficiency` | % | |
| Stage shares | stage minutes ÷ all staged minutes in bed, awake included | % | Stage minutes: data-model.md. Equal to upstream's `*_pct` (apart from rounding) only on a night the ring staged fully: see data-model.md, and signal-staged nights are smoothed after upstream computes its shares. Upstream's are the fallback when a night has no `stages_full` |
| Deep sleep, REM sleep | stage minutes of the main sleep | min | Stage minutes: data-model.md. Null for a night that is only partly staged, where they would be too low |
| Hypnogram | `nights[].stages` (display) / `stages_full` (30 s) | stage code | 1 deep, 2 light, 3 REM, 4 awake. From the ring, or else estimated from heart rate, movement and the ring's asleep signal (data-model.md → Estimated stages) |
| SpO2 (night) | main sleep `nights[].spo2_mean`; curve `series_t.spo2` | % | Null when measurement is off |
| Skin temperature | main sleep `nights[].skin_temp` | °C | Only the deviation from the baseline is shown: on its own the value reads like a fever thermometer |
| Breathing rate | main sleep `nights[].breath_rate` | /min | |
| Sleep need | `sleep_debt.need_h` | h | Upstream's personal need for the newest day: the mean time asleep of the 90 days before it without outliers, naps included, kept within 7 to 9 h. 8 h until there are 14 days |
| Steps, active kcal | `activity_daily[date]` | steps, kcal | Estimated from movement, not counted. No steps while in bed (data-model.md → Corrected activity). Steps are rounded to 100. A calendar day, not a wake date |
| Active hours | `activity_profile[date]`, averaged per hour | h | Hours that average at least 0.5 MET above rest: about 15 minutes of walking, or as much of something else. The threshold is ours |
| Battery | `device.battery_pct`, `battery_history` | % | Last reading logged by the ring |

**Main sleep:** for each `wake_ymd`, the night with the longest `in_bed_h` among those with `in_bed_h >= 3.0`. Day-level metrics come from it.

## Trends
The standard method, unless a screen spec says otherwise:
- **Series:** one value per wake date over the window (14 or 30 nights). Missing nights are `null` gaps.
- **Baseline:** for each night, the median of the previous 14 valid nights, at most 60 days back. These may come from before the displayed window, since the summary holds 60 nights. If fewer than 5 of the last 14 nights are valid, use every valid night of those 60 days (the **60-night fallback**). Below 5 valid nights in total, there's no baseline yet.
- **Band:** baseline ± max(1.4826 × MAD, **minimum half-width**) over the same nights. The minimum stops the band collapsing to a line when the values are integers and MAD = 0. Minimums: SpO2 1 %, RHR 1 bpm, HRV 3 ms, skin temperature 0.1 °C, asleep time 15 min, steps 500, active calories 25 kcal, active hours 1, breathing rate 0.5 /min, sleep efficiency 2 %, deep and REM sleep 10 min each. A band never passes a value that can't exist (SpO2 and efficiency stop at 100 %).
- **Activity** works the same way, with calendar days instead of nights.
- **z-score** for scores: (value − baseline) / max(1.4826 × MAD, minimum half-width).
- **"vs usual":** today's value minus the baseline, shown as a signed difference with the unit.

## Scores
The owner flips a score from `Proposed` to `Accepted`. Until then the app labels it "beta".

### Recharge (0–100). Status: Proposed
- **Question:** how recovered am I after last night, compared with my own usual?
- **Night:** the newest main sleep. Only the nights before it say what's usual.

| Input | Weight | Sub-score (Score defaults below) | At your usual |
|---|---|---|---|
| HRV | 35 % | one-sided, higher is better | 75 |
| Resting HR | 25 % | one-sided, lower is better | 75 |
| Asleep time | 20 % | target: the sleep need, or 8 h | 100 |
| Skin temperature | 10 % | two-sided | 90 |
| Breathing rate | 10 % | two-sided | 90 |

- **Weights:** HRV and resting HR answer the question most directly, so they make up 60 %. Temperature and breathing rate hardly change on ordinary nights: they matter when something is off. These weights are a judgement, not a fit to data. Review them after a month with the ring.
- **Baseline:** Trends → Baseline, with the 60-night fallback and at least 5 nights.
- **Formula:** the weighted mean of the sub-scores that exist, rounded once at the end. With every input exactly at its usual (and the sleep need reached) that is **83**, and the highest possible score is 98. Most ordinary nights land a little below 83, because sleep, temperature and breathing rate can only lower it.
- **What moved it:** an input's points are `weight ÷ available weights × (sub-score − its sub-score at your usual)`. The usual score plus all points is the score. The app lists the inputs whose points round to at least one, the biggest first. When none does but they add up to a point, it says so.
- **Missing data:** a missing input leaves its weight to the others, and the app names it. Under 50 % of the weights there is no score. So it needs HRV or resting HR, and not every combination with them is enough. While inputs only lack nights, the app counts those of the input that will bring the weight to 50 %, not of the first one that is ready.
- **Confidence:** Score defaults. With all inputs, "low confidence" goes away at the ninth earlier night. Asleep time has no baseline, so it doesn't limit it.
- **Not included:** naps, activity and SpO2.
- **Tests:** `RechargeTest` (usual and bad night, spread, clamping, monotonicity, renormalisation, cold start, confidence, target) and `RechargeCardTest` (wording).
- **Changelog:** 2026-12-22: first version. 2026-12-25: in nights with estimated stages, movement while the ring says asleep no longer counts as awake, and a longer stretch the ring calls awake does, so the asleep time can be longer or shorter. Earlier nights change too, and with them the sleep need. The formula is the same.

### Rest (0–100). Status: Proposed
- **Question:** how good was this night's sleep: long enough, unbroken, and with deep and REM sleep?
- **Night:** any main sleep. Only the nights before it say what's usual.

| Input | Weight | Sub-score (Score defaults below) | At your usual |
|---|---|---|---|
| Asleep time | 40 % | target: the sleep need, or 8 h | 100 |
| Efficiency | 20 % | one-sided, higher is better | 75 |
| Deep sleep, in minutes | 20 % | one-sided, higher is better | 75 |
| REM sleep, in minutes | 20 % | one-sided, higher is better | 75 |

- **Weights:** length first, because it rests on the fewest assumptions. Stages are an estimate, also when they come from the ring, so deep and REM get no more than efficiency. These weights are a judgement, not a fit to data. Review them after a month with the ring.
- **Baseline:** as in Recharge. The narrowest standard deviation is 2 points of efficiency, and 10 minutes of deep or REM sleep.
- **Formula:** as in Recharge. With enough sleep and everything else at your usual that is **85**, and the highest possible score is 100.
- **Minutes, not shares:** a short night loses on asleep time and usually on deep and REM too. That is intended: a share would call a four-hour night with much deep sleep a good one.
- **Missing data:** as in Recharge. Asleep time alone (40 %) is never a score. A night that is only partly staged has no total and no efficiency, and its stage minutes are too low to compare, so it has no score.
- **Time awake** in an estimated night follows the ring's own asleep signal (data-model.md → Estimated stages): when the ring sent enough of it, turning over doesn't lower the efficiency, and lying awake for about 5 minutes or more does.
- **Estimated stages** count like the ring's own, but the estimate aims for a fixed share of deep sleep. So its deep minutes mostly follow the time asleep and say little about that night, and a change between the two sources can look like better or worse deep sleep. Look at this in the review after a month.
- **Earlier nights** are scored with today's sleep need, because upstream gives only the current one.
- **Not included:** naps, bedtime and wake time, awakenings, heart rate and HRV (those are Recharge's).
- **Overlap:** asleep time counts in both Rest and Recharge.
- **Tests:** `RestTest` (usual and bad night, clamping, monotonicity, missing stages, partly staged night, cold start) and `RestCardTest` (wording).
- **Changelog:** 2026-12-22: first version. 2026-12-25: in nights with estimated stages, movement while the ring says asleep no longer counts as awake, and a longer stretch the ring calls awake does. Earlier nights change too, and with them the sleep need. The formula is the same.

### Motion (0–100). Status: Proposed
- **Question:** how active was this day, compared with my own usual?
- **Day:** a calendar day that is over. Only the days before it say what's usual.

| Input | Weight | Sub-score (Score defaults below) | At your usual |
|---|---|---|---|
| Active calories | 40 % | one-sided, higher is better | 75 |
| Steps | 30 % | one-sided, higher is better | 75 |
| Active hours | 30 % | one-sided, higher is better | 75 |

- **Weights:** calories first, because they count every kind of movement and its effort. Steps only see walking and running. Active hours are the one input that can tell a day on your feet from one workout and a chair. These weights are a judgement, not a fit to data. Review them after a month with the ring.
- **Baseline:** Trends → Baseline over calendar days, with the 60-day fallback and at least 5 days. The narrowest standard deviation is 25 kcal, 500 steps and 1 active hour.
- **Formula:** as in Recharge. With everything at your usual that is **75**, and the highest possible score is 100.
- **Today has no score:** half a day next to whole ones would look lazy every morning. A day counts as over once a **later day has data**. The clock alone isn't enough: after a last sync at 18:00 the evening is missing.
- **A quiet day scores lower,** also a rest day on purpose. It says how much you moved, not whether that was right.
- **Missing data:** as in Recharge. A day with 0 active kcal wasn't worn: it has no score, and doesn't count as an earlier day.
- **Known limit:** upstream can't tell "not worn" from "sat still" within a day. A day with the ring off for some hours scores too low.
- **Overlap:** all three come from the same movement data, so they rarely disagree by much. Calories follow the weight in "Your details", for the earlier days too, so a new weight hardly moves the score.
- **Not included:** heart rate, workouts, and distance (it is steps × 0.762 m).
- **Tests:** `MotionTest` (usual day, what moved it, clamping, monotonicity, a day that isn't over, ring not worn, cold start, missing hours) and `MotionCardTest` (wording).
- **Changelog:** 2026-12-23: first version. 2026-12-25: movement in bed no longer counts as steps, and a minute the ring sends again counts once, for the calories too. The formula is the same.

## Score defaults (use unless a score documents otherwise)
- **Scale anchor:** a night at your usual (z = 0) scores **75**. That way "typical" reads as a good, ordinary day, not 50.
- **One-sided** sub-score (higher is better, e.g. HRV; or lower is better, e.g. RHR, by using −z): `clamp(75 + 12.5·z, 0, 100)`. So +2σ gives 100 and −2σ gives 50.
- **Two-sided** sub-score (any deviation is worse, e.g. skin-temperature deviation, breathing rate): `clamp(90 − 20·|z|, 0, 100)`. So usual gives 90, ±1σ gives 70 and ±2σ gives 50.
- **Target-based** sub-score (asleep time vs need): the need is `sleep_debt.need_h` (upstream's computed personal need: allowed as an input, product.md → Scores), or 8 h. Sub-score = `clamp(100 × asleep / need, 0, 100)`.
- **Confidence** = (sum of available weights / sum of all weights) × min(1, n / 14), where n is the **smallest** count of baseline nights (or days) among the inputs used. Show "low confidence" below 0.6.
- **Null** when the available weight is below 0.5, or there are fewer than 5 baseline nights (or days).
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
