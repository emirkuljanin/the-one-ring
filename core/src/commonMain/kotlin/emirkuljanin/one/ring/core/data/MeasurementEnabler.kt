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
 * Device → "Enable measurements" (docs/product.md): switches daytime heart rate and SpO2 on, which are off after a
 * self-pairing. **Tier 2**: call it only after the user confirmed, never by itself. Running it on the real ring is a
 * hard stop (ring-safety skill). Every run ends in a result, never an exception (except cancellation).
 */
interface MeasurementEnabler {
    suspend fun enable(): EnableResult
}

sealed interface EnableResult {
    /** What the ring says it measures now. It can still refuse one: check `allOn`. */
    data class Done(val measurements: Measurements) : EnableResult

    /** Nothing was sent, or the link broke off: the next sync tells what the ring measures. Trying again is safe. */
    data class Failed(val error: RingError) : EnableResult

    /** This phone has no key for the ring, or can't read it. Nothing was sent. */
    data object NoKey : EnableResult

    /** Another task holds the ring link. */
    data object Busy : EnableResult

    /** Demo data, or no ring is linked. The screen doesn't offer it then. */
    data object NotAvailable : EnableResult
}

/**
 * [MeasurementEnabler] over the **real** core.
 *
 * @param scope app-scoped: once confirmed, it finishes even if the user leaves the screen.
 */
@OptIn(ExperimentalTime::class)
class DefaultMeasurementEnabler(
    private val realCore: RingCore,
    private val connector: RingConnector,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val isDemo: suspend () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
) : MeasurementEnabler {
    override suspend fun enable(): EnableResult = scope.async {
        guarded(EnableResult::Failed) {
            val ring = if (isDemo()) null else pairedRingStore.read().ring
            if (ring == null) EnableResult.NotAvailable else enable(ring)
        }
    }.await()

    private suspend fun enable(ring: PairedRing): EnableResult {
        // Only ever a local variable (ring-safety skill).
        val key = try {
            keyVault.load(ring.serial)
        } catch (_: RingError.Failed) { // KeyVault's "there is an entry, but it can't be read"
            null
        } catch (_: RingError.Interrupted) { // means a dropped link everywhere else
            throw RingError.Internal("the phone's key storage didn't respond")
        } ?: return EnableResult.NoKey
        return connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
            // First, and not quietly: a link that drops halfway may have changed the ring, so no run without a record.
            pairedRingStore.saveEnableAttempt(ring.serial, clock.now())
            val result = realCore.enableMeasurements(link, key)
            // If this fails, the next sync asks the ring again.
            quietly {
                val enabledAt = clock.now().takeIf { result.changed }
                pairedRingStore.saveMeasurements(ring.serial, result.measurements, enabledAt)
            }
            EnableResult.Done(result.measurements)
        } ?: EnableResult.Busy
    }
}
