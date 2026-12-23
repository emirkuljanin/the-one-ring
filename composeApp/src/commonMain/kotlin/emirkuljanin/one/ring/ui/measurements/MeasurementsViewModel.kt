package emirkuljanin.one.ring.ui.measurements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.EnableResult
import emirkuljanin.one.ring.core.data.MeasurementEnabler
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.ui.bluetooth.LINK_DROPPED
import emirkuljanin.one.ring.ui.bluetooth.LOST_BOND
import emirkuljanin.one.ring.ui.bluetooth.NO_RING_KEY
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.connectProblem
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Device → "Measurements" (docs/product.md): says when the ring doesn't measure daytime heart rate or SpO2, and
 * switches them on. That is a tier 2 command, so [enable] is called only from the card's confirm dialog.
 *
 * @param demoMode null until known
 */
@OptIn(ExperimentalTime::class)
class MeasurementsViewModel(
    private val enabler: MeasurementEnabler,
    private val permissions: BlePermissions,
    demoMode: StateFlow<Boolean?>,
    settings: Flow<RingSettings>,
    private val timeZone: TimeZone,
) : ViewModel() {
    private data class Run(
        val isEnabling: Boolean = false,
        val problem: String? = null,
    )

    private val run = MutableStateFlow(Run())

    val state: StateFlow<MeasurementsUiState> = combine(demoMode, settings, run) { isDemo, settings, run ->
        val ring = settings.ring
        if (isDemo != false || ring == null) return@combine MeasurementsUiState.Hidden
        val status = settings.status()
        MeasurementsUiState.Shown(
            ring = redactSerial(ring.serial),
            status = status,
            isEnabling = run.isEnabling,
            problem = run.problem.takeIf { status is MeasurementsUiState.Status.Off },
        )
    }
        .stateIn(viewModelScope, whileOnScreen, MeasurementsUiState.Hidden)

    /** The user confirmed. */
    fun enable() {
        if (run.value.isEnabling) return
        run.value = Run(isEnabling = true)
        viewModelScope.launch {
            val problem = when (val permission = permissions.ensureGranted()) {
                PermissionResult.Granted -> enabler.enable().problem()
                else -> permission.problem()
            }
            run.value = Run(problem = problem)
        }
    }

    private fun RingSettings.status(): MeasurementsUiState.Status {
        val measurements = measurements ?: return MeasurementsUiState.Status.Unknown
        val off = measurements.off()
        if (off != null) return MeasurementsUiState.Status.Off(off)
        val enabledOn = measurementsEnabledAt?.label()
        return MeasurementsUiState.Status.On(enabledOn, enableAttemptAt?.label().takeIf { enabledOn == null })
    }

    private fun Instant.label(): String = toLocalDateTime(timeZone).date.shortLabel()
}

/** What is off, or null when both are on. */
private fun Measurements.off(): String? = when {
    allOn -> null
    spo2On -> "daytime heart rate"
    heartRateOn -> "SpO2"
    else -> "daytime heart rate and SpO2"
}

/** Fixed texts: a core message can contain the serial. */
private fun EnableResult.problem(): String? = when (this) {
    is EnableResult.Done -> measurements.off()?.let {
        "The ring didn't switch on $it: put it on its charger and try again"
    }

    is EnableResult.Failed ->
        if (error is RingError.Interrupted) LINK_DROPPED else connectProblem(error, refusedBond = LOST_BOND)

    EnableResult.NoKey -> NO_RING_KEY

    EnableResult.Busy -> RING_BUSY

    EnableResult.NotAvailable -> "No ring is linked to this phone"
}
