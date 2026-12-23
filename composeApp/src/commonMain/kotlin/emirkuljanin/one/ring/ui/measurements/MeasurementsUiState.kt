package emirkuljanin.one.ring.ui.measurements

/** Device → "Measurements": whether the ring measures daytime heart rate and SpO2 by itself. */
sealed interface MeasurementsUiState {
    /** Demo data, or no ring is linked. */
    data object Hidden : MeasurementsUiState

    /** @param ring the serial's last 4, "…1234" */
    data class Shown(
        val ring: String,
        val status: Status,
        val isEnabling: Boolean = false,
        val problem: String? = null,
    ) : MeasurementsUiState

    sealed interface Status {
        /** No sync has asked the ring yet. */
        data object Unknown : Status

        /** @param what "daytime heart rate and SpO2", or the one that is off */
        data class Off(val what: String) : Status

        /**
         * @param enabledOn "Tue 22 Dec" when this phone switched them on
         * @param triedOn when this phone last tried to, if it never heard that it worked
         */
        data class On(
            val enabledOn: String?,
            val triedOn: String? = null,
        ) : Status
    }
}
