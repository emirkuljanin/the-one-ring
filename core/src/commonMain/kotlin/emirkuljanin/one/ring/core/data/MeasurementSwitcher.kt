package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingCore

/**
 * Device → "Measurements" (docs/product.md): switches daytime heart rate and SpO2 on or off. They are off after a
 * self-pairing. **Tier 2**: call it only after the user confirmed, never by itself. Running it on the real ring is a
 * hard stop (ring-safety skill). Every run ends in a result, never an exception (except cancellation).
 */
interface MeasurementSwitcher {
    /** The ring can still refuse one of them: check `allOn` or `allOff`. */
    suspend fun switchTo(on: Boolean): SwitchResult<Measurements>
}

/** [MeasurementSwitcher] over the **real** core. */
class DefaultMeasurementSwitcher(
    private val realCore: RingCore,
    private val ringSwitch: RingSwitch,
) : MeasurementSwitcher {
    override suspend fun switchTo(on: Boolean): SwitchResult<Measurements> = ringSwitch.run(
        saveAttempt = { serial, at -> saveSwitchAttempt(serial, on, at) },
        send = { link, key -> realCore.setMeasurements(link, key, on) },
        saveAnswer = { serial, report ->
            saveMeasurements(serial, report.measurements, confirmsSwitch = report.changed)
        },
    ).map { it.measurements }
}
