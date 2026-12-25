package emirkuljanin.one.ring.ui.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.settings.ReminderStore
import emirkuljanin.one.ring.ui.components.clockLabel
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.reminders_blocked
import emirkuljanin.one.ring.ui.resources.reminders_expiry
import emirkuljanin.one.ring.ui.resources.reminders_not_saved
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Device → "Reminders" (docs/product.md). It only keeps the switch and the phone's permission; `ReminderPlanner`
 * follows the switch.
 *
 * @param appExpiresAt when this install stops opening, or null if it doesn't.
 */
@OptIn(ExperimentalTime::class)
class RemindersViewModel(
    private val store: ReminderStore,
    private val notifications: PhoneNotifications,
    appExpiresAt: Instant?,
    timeZone: TimeZone,
    today: () -> LocalDate,
) : ViewModel() {
    /**
     * @property isRefused the user wanted them on, and the phone said no. The switch stays off, so this says why.
     */
    private data class Phone(
        val isAllowed: Boolean = true,
        val isRefused: Boolean = false,
        val isAsking: Boolean = false,
        val notSaved: Boolean = false,
    )

    private val phone = MutableStateFlow(Phone())

    private val expiry: UiText? = appExpiresAt?.let {
        val date = it.toLocalDateTime(timeZone).date.shortLabel(today())
        uiText(Res.string.reminders_expiry, date, clockLabel(it.epochSeconds, timeZone))
    }

    val state: StateFlow<RemindersUiState> = combine(store.isOn, phone) { isOn, phone ->
        RemindersUiState(
            isOn = isOn,
            isEnabled = !phone.isAsking,
            problem = when {
                phone.notSaved -> uiText(Res.string.reminders_not_saved)
                !phone.isAllowed && (isOn || phone.isRefused) -> uiText(Res.string.reminders_blocked)
                else -> null
            },
            expiry = expiry,
        )
    }.stateIn(viewModelScope, whileOnScreen, RemindersUiState(expiry = expiry))

    /** At every return to the screen: the user may have changed the permission in the phone's settings. */
    fun checkAllowed() {
        viewModelScope.launch {
            val isAllowed = notifications.isAllowed()
            phone.update { it.copy(isAllowed = isAllowed, isRefused = it.isRefused && !isAllowed) }
        }
    }

    /** Switching on asks the phone first, and stays off without its yes. */
    fun setOn(on: Boolean) {
        if (phone.value.isAsking) return
        phone.update { it.copy(isAsking = true, notSaved = false) }
        viewModelScope.launch {
            val isAllowed = if (on) notifications.askToAllow() else notifications.isAllowed()
            val isSaved = (on && !isAllowed) || save(on)
            phone.value = Phone(isAllowed, isRefused = on && !isAllowed, notSaved = !isSaved)
        }
    }

    private suspend fun save(on: Boolean): Boolean = try {
        store.setOn(on)
        true
    } catch (_: RingError) {
        false
    }
}
