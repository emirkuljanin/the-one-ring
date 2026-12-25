package emirkuljanin.one.ring.ui.measurements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.MeasurementSwitcher
import emirkuljanin.one.ring.core.data.SwitchResult
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.MeasurementSwitch
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.ui.bluetooth.LINK_DROPPED
import emirkuljanin.one.ring.ui.bluetooth.LOST_BOND
import emirkuljanin.one.ring.ui.bluetooth.NO_RING_KEY
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.connectProblem
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.measured_both
import emirkuljanin.one.ring.ui.resources.measured_heart_rate
import emirkuljanin.one.ring.ui.resources.measured_spo2
import emirkuljanin.one.ring.ui.resources.measurements_last_enabled
import emirkuljanin.one.ring.ui.resources.measurements_last_turned_off
import emirkuljanin.one.ring.ui.resources.measurements_no_ring
import emirkuljanin.one.ring.ui.resources.measurements_not_enabled
import emirkuljanin.one.ring.ui.resources.measurements_not_turned_off
import emirkuljanin.one.ring.ui.resources.measurements_tried_enabling
import emirkuljanin.one.ring.ui.resources.measurements_tried_turning_off
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime

/**
 * Device → "Measurements" (docs/product.md): says whether the ring measures daytime heart rate and SpO2, and switches
 * them on or off. That is a tier 2 command, so [switchMeasurements] is called only from the card's confirm dialog.
 *
 * @param demoMode null until known
 */
@OptIn(ExperimentalTime::class)
class MeasurementsViewModel(
    private val switcher: MeasurementSwitcher,
    private val permissions: BlePermissions,
    demoMode: StateFlow<Boolean?>,
    settings: Flow<RingSettings>,
    private val timeZone: TimeZone,
) : ViewModel() {
    /** @param on what the ring was told, or null before the first time */
    private data class Run(
        val on: Boolean? = null,
        val isSwitching: Boolean = false,
        val problem: UiText? = null,
    )

    private val run = MutableStateFlow(Run())

    val state: StateFlow<MeasurementsUiState> = combine(demoMode, settings, run) { isDemo, settings, run ->
        val ring = settings.ring
        if (isDemo != false || ring == null) return@combine MeasurementsUiState.Hidden
        val isDone = settings.measurements?.let { if (run.on == true) it.allOn else it.allOff } == true
        MeasurementsUiState.Shown(
            ring = redactSerial(ring.serial),
            status = settings.status(ring),
            isSwitching = run.isSwitching,
            problem = run.problem.takeUnless { isDone },
        )
    }
        .stateIn(viewModelScope, whileOnScreen, MeasurementsUiState.Hidden)

    /** The user confirmed. */
    fun switchMeasurements(on: Boolean) {
        if (run.value.isSwitching) return
        run.value = Run(on, isSwitching = true)
        viewModelScope.launch {
            val problem = when (val permission = permissions.ensureGranted()) {
                PermissionResult.Granted -> switcher.switchTo(on).problem(on)
                else -> permission.problem()
            }
            run.value = Run(on, problem = problem)
        }
    }

    private fun RingSettings.status(ring: PairedRing): MeasurementsUiState.Status {
        val measurements = measurements
        return when {
            measurements != null -> MeasurementsUiState.Status.Known(
                on = measurements.on(),
                off = measurements.off(),
                lastSwitch = lastSwitch?.label(),
                showsResetHint = measurements.allOff && lastSwitch.let { it == null || it.at < ring.pairedAt },
                showsLeftLive = measurements.heartRateLeftLive,
            )

            measurementsAsked -> MeasurementsUiState.Status.NoAnswer

            else -> MeasurementsUiState.Status.NotAsked
        }
    }

    /** Only what the ring confirmed is called done: the link may have dropped before its answer. */
    private fun MeasurementSwitch.label(): UiText {
        val sentence = when {
            confirmed -> if (on) Res.string.measurements_last_enabled else Res.string.measurements_last_turned_off
            else -> if (on) Res.string.measurements_tried_enabling else Res.string.measurements_tried_turning_off
        }
        return uiText(sentence, at.toLocalDateTime(timeZone).date.shortLabel())
    }
}

private fun Measurements.on(): UiText? = names(heartRateOn, spo2On)

private fun Measurements.off(): UiText? = names(!heartRateOn, !spo2On)

private fun names(heartRate: Boolean, spo2: Boolean): UiText? = when {
    heartRate && spo2 -> uiText(Res.string.measured_both)
    heartRate -> uiText(Res.string.measured_heart_rate)
    spo2 -> uiText(Res.string.measured_spo2)
    else -> null
}

/** Fixed texts: a core message can contain the serial. */
private fun SwitchResult.problem(on: Boolean): UiText? = when (this) {
    is SwitchResult.Done -> if (on) {
        measurements.off()?.let { uiText(Res.string.measurements_not_enabled, it) }
    } else {
        // A ring that was left live still measures, even though that isn't "on".
        names(measurements.heartRateOn || measurements.heartRateLeftLive, measurements.spo2On)
            ?.let { uiText(Res.string.measurements_not_turned_off, it) }
    }

    is SwitchResult.Failed ->
        if (error is RingError.Interrupted) LINK_DROPPED else connectProblem(error, refusedBond = LOST_BOND)

    SwitchResult.NoKey -> NO_RING_KEY

    SwitchResult.Busy -> RING_BUSY

    SwitchResult.NotAvailable -> uiText(Res.string.measurements_no_ring)
}
