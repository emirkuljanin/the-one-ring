package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.ui.text.UiText

/** Device → "Measurements": whether the ring measures daytime heart rate and SpO2 by itself. */
sealed interface MeasurementsUiState {
    /** Demo data, or no ring is linked. */
    data object Hidden : MeasurementsUiState

    /** @param ring the serial's last 4, "…1234" */
    data class Shown(
        val ring: String,
        val status: Status,
        val isSwitching: Boolean = false,
        val problem: UiText? = null,
    ) : MeasurementsUiState

    sealed interface Status {
        /** No sync has asked the ring yet. */
        data object NotAsked : Status

        /** A sync asked, and the ring has never said. */
        data object NoAnswer : Status

        /**
         * What the ring last said. At least one of [on] and [off] is set.
         * @param on what it measures: "daytime heart rate and blood oxygen", one of the two, or null
         * @param off what it doesn't
         * @param lastSwitch "Last enabled from this phone on Tue 22 Dec", or null when this phone never tried
         * @param showsResetHint both are off, and this phone hasn't switched them since the ring was paired
         * @param showsLeftLive a live heart rate measurement was cut off before it could put the ring's setting back
         */
        data class Known(
            val on: UiText?,
            val off: UiText?,
            val lastSwitch: UiText? = null,
            val showsResetHint: Boolean = false,
            val showsLeftLive: Boolean = false,
        ) : Status
    }
}
