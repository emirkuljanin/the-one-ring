package emirkuljanin.one.ring.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.scoring.lastFullDay
import emirkuljanin.one.ring.core.domain.scoring.recharge
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.newestNight
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.ui.activity.ACTIVITY_DAYS
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.components.compare
import emirkuljanin.one.ring.ui.components.countLabel
import emirkuljanin.one.ring.ui.components.dayChanges
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.kcalLabel
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.minutesLabel
import emirkuljanin.one.ring.ui.components.motionCard
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.percentLabel
import emirkuljanin.one.ring.ui.components.restCard
import emirkuljanin.one.ring.ui.components.short
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.components.spo2Comparison
import emirkuljanin.one.ring.ui.components.toCard
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.components.whileReading
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.score_recharge
import emirkuljanin.one.ring.ui.resources.score_recharge_question
import emirkuljanin.one.ring.ui.resources.tab_activity
import emirkuljanin.one.ring.ui.resources.tab_sleep
import emirkuljanin.one.ring.ui.resources.today_activity_estimated_default
import emirkuljanin.one.ring.ui.resources.today_activity_nothing
import emirkuljanin.one.ring.ui.resources.today_activity_so_far
import emirkuljanin.one.ring.ui.resources.today_estimated
import emirkuljanin.one.ring.ui.resources.yesterday
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * Today tab. It shows last night's sleep, our Rest and Recharge scores, heart and SpO2, today's activity, and
 * our Motion score of the last full day. It observes the shared [SummaryRepository], which `AppContainer` loads at
 * the start. Pull to refresh runs a sync through the shared [SyncCoordinator].
 *
 * @param ticks when to look at the date again, so "Last night" stays true after midnight.
 */
class TodayViewModel(
    private val summaryRepository: SummaryRepository,
    private val syncCoordinator: SyncCoordinator,
    ticks: Flow<Unit> = everyMinute(),
    private val today: () -> LocalDate,
) : ViewModel() {
    val state: StateFlow<TodayUiState> = combine(summaryRepository.state, dayChanges(ticks, today)) { summary, _ ->
        summary.toTodayUiState(today())
    }
        .stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toTodayUiState(today()))

    /** True while any sync runs, whoever started it. */
    val isRefreshing: StateFlow<Boolean> = syncCoordinator.state
        .map { it.isSyncing }
        .stateIn(viewModelScope, SharingStarted.Eagerly, syncCoordinator.state.value.isSyncing)

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }

    /** Pull to refresh: sync, then reload. A successful sync already reloads the summary. */
    fun refresh() {
        viewModelScope.launch {
            if (syncCoordinator.syncNow(SyncTrigger.Manual) !is SyncOutcome.Success) summaryRepository.refresh()
        }
    }
}

internal fun SummaryState.toTodayUiState(today: LocalDate): TodayUiState = when (this) {
    SummaryState.Loading -> TodayUiState.Loading

    is SummaryState.NoData -> TodayUiState.Empty(reason.message())

    is SummaryState.Failed -> TodayUiState.Error(error.whileReading())

    is SummaryState.Ready ->
        summary.lastNight
            ?.let {
                TodayUiState.Content(
                    it.toCard(today),
                    summary.restCard(it, today),
                    summary.rechargeCard(it, today),
                    summary.heartCard(it, today),
                    summary.spo2Card(it, today),
                    summary.activityCard(today),
                    summary.motionCard(today),
                )
            }
            ?: TodayUiState.Empty(
                NO_NIGHTS_YET,
                summary.activityCard(today).takeIf {
                    summary.activityDays.isNotEmpty()
                },
                summary.motionCard(today),
            )
}

private fun Summary.restCard(newest: Night, today: LocalDate): ScoreCard =
    restCard(mainSleeps, sleepNeedHours, nightTitle(newest.wakeDate, today)).short(tab = Res.string.tab_sleep)

internal fun Summary.rechargeCard(newest: Night, today: LocalDate): ScoreCard = recharge().toCard(
    Res.string.score_recharge,
    Res.string.score_recharge_question,
    nightTitle(newest.wakeDate, today),
)

private fun Summary.heartCard(newest: Night, today: LocalDate) = HeartCard(
    night = nightTitle(newest.wakeDate, today),
    restingHr = newestNight(mainSleeps, NightMetric.RestingHr).compare(NightMetric.RestingHr),
    hrv = newestNight(mainSleeps, NightMetric.Hrv).compare(NightMetric.Hrv),
)

private fun Summary.spo2Card(newest: Night, today: LocalDate) =
    Spo2Card(nightTitle(newest.wakeDate, today), spo2Comparison())

/** Short for the notes on the Sleep and Activity tabs. */
private val ESTIMATED = uiText(Res.string.today_estimated)
private val FOR_THE_DEFAULT_PERSON = uiText(Res.string.today_activity_estimated_default)

private fun Summary.activityCard(today: LocalDate): ActivityCard {
    val day = activityDays.find { it.date == today }
    return ActivityCard(
        subtitle = uiText(
            if (day == null) Res.string.today_activity_nothing else Res.string.today_activity_so_far,
        ),
        steps = countLabel(day?.steps),
        activeKcal = kcalLabel(day?.activeKcal),
        note = when {
            day == null -> null
            caloriesFor == CaloriesFor.DefaultPerson -> FOR_THE_DEFAULT_PERSON
            else -> ESTIMATED
        },
    )
}

/** Today isn't over, so this is about an earlier day: one that the Activity tab still shows. */
private fun Summary.motionCard(today: LocalDate): MotionCard? {
    val day = lastFullDay(activityDays)?.takeIf { it > today.minus(DatePeriod(days = ACTIVITY_DAYS)) } ?: return null
    val isYesterday = day == today.minus(DatePeriod(days = 1))
    val date = if (isYesterday) uiText(Res.string.yesterday) else day.shortLabel()
    return MotionCard(day, motionCard(activityDays, day, date).short(tab = Res.string.tab_activity))
}

internal fun Night.toCard(today: LocalDate) = LastNightCard(
    title = nightTitle(wakeDate, today),
    asleep = minutesLabel(asleepMin),
    inBed = minutesLabel(inBedMin),
    efficiency = percentLabel(efficiencyPct),
    note = ESTIMATED.takeIf { stagesEstimated },
)
