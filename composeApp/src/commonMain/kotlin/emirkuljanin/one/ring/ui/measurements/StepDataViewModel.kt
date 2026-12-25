package emirkuljanin.one.ring.ui.measurements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.StepDataSwitcher
import emirkuljanin.one.ring.core.data.SwitchResult
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.step_data_not_enabled
import emirkuljanin.one.ring.ui.resources.step_data_not_turned_off
import emirkuljanin.one.ring.ui.resources.step_data_tried_enabling
import emirkuljanin.one.ring.ui.resources.step_data_tried_turning_off
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/**
 * Device → "Step data" (docs/product.md): says whether the ring records it, and switches it on or off. That is a
 * tier 2 command, so [switchStepData] is called only from the card's confirm dialog.
 *
 * @param demoMode null until known
 */
class StepDataViewModel(
    private val switcher: StepDataSwitcher,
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

    val state: StateFlow<StepDataUiState> = combine(demoMode, settings, run) { isDemo, settings, run ->
        val ring = settings.ring
        if (isDemo != false || ring == null) return@combine StepDataUiState.Hidden
        StepDataUiState.Shown(
            ring = redactSerial(ring.serial),
            status = settings.status(),
            lastSwitch = settings.lastStepDataSwitch?.label(
                timeZone,
                triedEnabling = Res.string.step_data_tried_enabling,
                triedTurningOff = Res.string.step_data_tried_turning_off,
            ),
            isSwitching = run.isSwitching,
            // Over once the ring says that it's how it was told to be, for example at the next sync.
            problem = run.problem.takeUnless { settings.stepDataOn == run.on },
        )
    }
        .stateIn(viewModelScope, whileOnScreen, StepDataUiState.Hidden)

    /** The user confirmed. */
    fun switchStepData(on: Boolean) {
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
}

private fun RingSettings.status(): StepDataUiState.Status = when (stepDataOn) {
    true -> StepDataUiState.Status.On
    false -> StepDataUiState.Status.Off
    null -> if (stepDataAsked) StepDataUiState.Status.NoAnswer else StepDataUiState.Status.NotAsked
}

private fun SwitchResult<Boolean>.problem(on: Boolean): UiText? = when (this) {
    is SwitchResult.Done -> when {
        now == on -> null
        on -> uiText(Res.string.step_data_not_enabled)
        else -> uiText(Res.string.step_data_not_turned_off)
    }

    is SwitchResult.NotDone -> problem()
}
