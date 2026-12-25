package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.ui.text.UiText

/** Device → "Step data": whether the ring records how the finger moves. */
sealed interface StepDataUiState {
    /** Demo data, or no ring is linked. */
    data object Hidden : StepDataUiState

    /**
     * @param ring the serial's last 4, "…1234"
     * @param lastSwitch "Last enabled from this phone on Tue 22 Dec", or null when this phone never tried
     */
    data class Shown(
        val ring: String,
        val status: Status,
        val lastSwitch: UiText? = null,
        val isSwitching: Boolean = false,
        val problem: UiText? = null,
    ) : StepDataUiState

    enum class Status {
        /** No sync has asked the ring yet. */
        NotAsked,

        /** A sync asked, and the ring has never said. */
        NoAnswer,
        On,
        Off,
    }
}
