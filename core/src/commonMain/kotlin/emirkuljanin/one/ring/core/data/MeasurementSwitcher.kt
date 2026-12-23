package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Device → "Measurements" (docs/product.md): switches daytime heart rate and SpO2 on or off. They are off after a
 * self-pairing. **Tier 2**: call it only after the user confirmed, never by itself. Running it on the real ring is a
 * hard stop (ring-safety skill). Every run ends in a result, never an exception (except cancellation).
 */
interface MeasurementSwitcher {
    suspend fun switchTo(on: Boolean): SwitchResult
}

sealed interface SwitchResult {
    /** What the ring says it measures now. It can still refuse one: check `allOn` or `allOff`. */
    data class Done(val measurements: Measurements) : SwitchResult

    /** Nothing was sent, or the link broke off: the next sync tells what the ring measures. Trying again is safe. */
    data class Failed(val error: RingError) : SwitchResult

    /** This phone has no key for the ring, or can't read it. Nothing was sent. */
    data object NoKey : SwitchResult

    /** Another task holds the ring link. */
    data object Busy : SwitchResult

    /** Demo data, or no ring is linked. The screen doesn't offer it then. */
    data object NotAvailable : SwitchResult
}

/**
 * [MeasurementSwitcher] over the **real** core.
 *
 * @param scope app-scoped: once confirmed, it finishes even if the user leaves the screen.
 */
@OptIn(ExperimentalTime::class)
class DefaultMeasurementSwitcher(
    private val realCore: RingCore,
    private val connector: RingConnector,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val isDemo: suspend () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
) : MeasurementSwitcher {
    override suspend fun switchTo(on: Boolean): SwitchResult = scope.async {
        guarded(SwitchResult::Failed) {
            val ring = if (isDemo()) null else pairedRingStore.read().ring
            if (ring == null) SwitchResult.NotAvailable else switch(ring, on)
        }
    }.await()

    private suspend fun switch(ring: PairedRing, on: Boolean): SwitchResult {
        // Only ever a local variable (ring-safety skill).
        val key = try {
            keyVault.load(ring.serial)
        } catch (_: RingError.Failed) { // KeyVault's "there is an entry, but it can't be read"
            null
        } catch (_: RingError.Interrupted) { // means a dropped link everywhere else
            throw RingError.Internal("the phone's key storage didn't respond")
        } ?: return SwitchResult.NoKey
        return connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
            // First, and not quietly: a link that drops halfway may have changed the ring, so no run without a record.
            if (!pairedRingStore.saveSwitchAttempt(ring.serial, on, clock.now())) {
                throw RingError.Internal("another ring was linked meanwhile")
            }
            val report = realCore.setMeasurements(link, key, on)
            // If this fails, the next sync asks the ring again.
            quietly {
                pairedRingStore.saveMeasurements(ring.serial, report.measurements, confirmsSwitch = report.changed)
            }
            SwitchResult.Done(report.measurements)
        } ?: SwitchResult.Busy
    }
}
