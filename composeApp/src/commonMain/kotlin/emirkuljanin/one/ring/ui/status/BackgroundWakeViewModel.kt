package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.platform.BackgroundRefreshSetting
import emirkuljanin.one.ring.core.platform.BackgroundRefreshState
import emirkuljanin.one.ring.core.settings.BackgroundWakeStore
import emirkuljanin.one.ring.core.settings.BackgroundWakes
import emirkuljanin.one.ring.core.settings.WakeAnswer
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.lastSyncLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.wake_accepted
import emirkuljanin.one.ring.ui.resources.wake_asked
import emirkuljanin.one.ring.ui.resources.wake_low_power
import emirkuljanin.one.ring.ui.resources.wake_never_asked
import emirkuljanin.one.ring.ui.resources.wake_never_ran
import emirkuljanin.one.ring.ui.resources.wake_not_permitted
import emirkuljanin.one.ring.ui.resources.wake_off
import emirkuljanin.one.ring.ui.resources.wake_on
import emirkuljanin.one.ring.ui.resources.wake_ran
import emirkuljanin.one.ring.ui.resources.wake_refused
import emirkuljanin.one.ring.ui.resources.wake_restricted
import emirkuljanin.one.ring.ui.resources.wake_unavailable
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Diagnostics on the iPhone: whether iOS lets the app sync by itself, and whether it ever started a run. */
@OptIn(ExperimentalTime::class)
class BackgroundWakeViewModel(
    store: BackgroundWakeStore,
    setting: BackgroundRefreshSetting,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : ViewModel() {
    /** The setting is read again every minute and at every return to the screen: iOS has it in its own Settings. */
    val state: StateFlow<BackgroundWakeUiState> =
        combine(store.wakes, everyMinute().map { setting.read() }) { wakes, refresh -> toUiState(wakes, refresh) }
            .stateIn(viewModelScope, whileOnScreen, BackgroundWakeUiState.Hidden)

    private fun toUiState(wakes: BackgroundWakes, refresh: BackgroundRefreshState?): BackgroundWakeUiState {
        if (refresh == null) return BackgroundWakeUiState.Hidden
        return BackgroundWakeUiState.Content(
            setting = refresh.label(),
            isBlocked = refresh != BackgroundRefreshState.On,
            request =
            wakes.askedAt?.let { listOfNotNull(uiText(Res.string.wake_asked, it.label()), wakes.answer?.label()) }
                ?: listOf(uiText(Res.string.wake_never_asked)),
            lastRun = wakes.wokenAt?.let { uiText(Res.string.wake_ran, it.label()) }
                ?: uiText(Res.string.wake_never_ran),
        )
    }

    private fun Instant.label(): UiText = lastSyncLabel(this, clock.now(), timeZone)
}

private fun BackgroundRefreshState.label(): UiText = uiText(
    when (this) {
        BackgroundRefreshState.On -> Res.string.wake_on
        BackgroundRefreshState.Off -> Res.string.wake_off
        BackgroundRefreshState.Restricted -> Res.string.wake_restricted
        BackgroundRefreshState.LowPower -> Res.string.wake_low_power
    },
)

private fun WakeAnswer.label(): UiText = uiText(
    when (this) {
        WakeAnswer.Accepted -> Res.string.wake_accepted
        WakeAnswer.NotPermitted -> Res.string.wake_not_permitted
        WakeAnswer.Unavailable -> Res.string.wake_unavailable
        WakeAnswer.Refused -> Res.string.wake_refused
    },
)
