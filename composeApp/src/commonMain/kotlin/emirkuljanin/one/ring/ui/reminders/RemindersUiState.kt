package emirkuljanin.one.ring.ui.reminders

import emirkuljanin.one.ring.ui.text.UiText

/**
 * Device → "Reminders".
 * @param isEnabled false until the setting is known, and while the phone asks for permission
 * @param problem what keeps the reminders from coming, or null
 * @param expiry until when this install of the app opens, or null if it doesn't expire
 */
data class RemindersUiState(
    val isOn: Boolean = false,
    val isEnabled: Boolean = false,
    val problem: UiText? = null,
    val expiry: UiText? = null,
)
