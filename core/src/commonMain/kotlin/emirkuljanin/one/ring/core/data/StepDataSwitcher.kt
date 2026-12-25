package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore

/**
 * Device → "Step data" (docs/product.md): tells the ring to record how the finger moves, or to stop. The ring never
 * counts steps itself. **Tier 2**: call it only after the user confirmed, never by itself. Running it on the real
 * ring is a hard stop (ring-safety skill). Every run ends in a result, never an exception (except cancellation).
 */
interface StepDataSwitcher {
    /** [SwitchResult.Done] says whether it's on now: the ring can still refuse. */
    suspend fun switchTo(on: Boolean): SwitchResult<Boolean>
}

/** [StepDataSwitcher] over the **real** core. */
class DefaultStepDataSwitcher(
    private val realCore: RingCore,
    private val ringSwitch: RingSwitch,
) : StepDataSwitcher {
    override suspend fun switchTo(on: Boolean): SwitchResult<Boolean> = ringSwitch.run(
        saveAttempt = { serial, at -> saveStepDataAttempt(serial, on, at) },
        send = { link, key -> realCore.setStepData(link, key, on) },
        saveAnswer = { serial, report -> saveStepData(serial, report.on, confirmsSwitch = report.changed) },
    ).map { it.on }
}
