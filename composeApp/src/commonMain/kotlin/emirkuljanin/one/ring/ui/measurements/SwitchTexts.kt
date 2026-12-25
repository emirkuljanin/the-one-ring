package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SwitchResult
import emirkuljanin.one.ring.core.settings.MeasurementSwitch
import emirkuljanin.one.ring.ui.bluetooth.LINK_DROPPED
import emirkuljanin.one.ring.ui.bluetooth.LOST_BOND
import emirkuljanin.one.ring.ui.bluetooth.NO_RING_KEY
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.connectProblem
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.measurements_last_enabled
import emirkuljanin.one.ring.ui.resources.measurements_last_turned_off
import emirkuljanin.one.ring.ui.resources.measurements_no_ring
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import kotlin.time.ExperimentalTime

/**
 * "Last enabled from this phone on Tue 22 Dec." Only what the ring confirmed is called done: the link may have
 * dropped before its answer.
 */
@OptIn(ExperimentalTime::class)
internal fun MeasurementSwitch.label(
    timeZone: TimeZone,
    triedEnabling: StringResource,
    triedTurningOff: StringResource,
): UiText {
    val sentence = when {
        confirmed -> if (on) Res.string.measurements_last_enabled else Res.string.measurements_last_turned_off
        else -> if (on) triedEnabling else triedTurningOff
    }
    return uiText(sentence, at.toLocalDateTime(timeZone).date.shortLabel())
}

/** Fixed texts: a core message can contain the serial. */
internal fun SwitchResult.NotDone.problem(): UiText = when (this) {
    is SwitchResult.Failed ->
        if (error is RingError.Interrupted) LINK_DROPPED else connectProblem(error, refusedBond = LOST_BOND)

    SwitchResult.NoKey -> NO_RING_KEY

    SwitchResult.Busy -> RING_BUSY

    SwitchResult.NotAvailable -> uiText(Res.string.measurements_no_ring)
}
