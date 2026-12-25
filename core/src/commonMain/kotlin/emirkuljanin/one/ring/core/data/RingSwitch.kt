package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** How a run of [MeasurementSwitcher] or [StepDataSwitcher] ended. */
sealed interface SwitchResult<out T> {
    /** The ring answered, and [now] is what it says afterwards. It can still have refused. */
    data class Done<T>(val now: T) : SwitchResult<T>

    /** The ring's answer is missing. */
    sealed interface NotDone : SwitchResult<Nothing>

    /** Nothing was sent, or the link broke off: the next sync tells how the ring is set. Trying again is safe. */
    data class Failed(val error: RingError) : NotDone

    /** This phone has no key for the ring, or can't read it. Nothing was sent. */
    data object NoKey : NotDone

    /** Another task holds the ring link. */
    data object Busy : NotDone

    /** Demo data, or no ring is linked. The screen doesn't offer it then. */
    data object NotAvailable : NotDone
}

internal fun <T, R> SwitchResult<T>.map(transform: (T) -> R): SwitchResult<R> = when (this) {
    is SwitchResult.Done -> SwitchResult.Done(transform(now))
    is SwitchResult.NotDone -> this
}

/**
 * What every switch of a ring setting (tier 2) has in common: the linked ring and its key, one link at a time, and a
 * record on the phone before anything is sent.
 *
 * @param scope app-scoped: once confirmed, a run finishes even if the user leaves the screen.
 */
@OptIn(ExperimentalTime::class)
class RingSwitch(
    private val connector: RingConnector,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val isDemo: suspend () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    /**
     * @param saveAttempt records the run. False when another ring is linked by now: then nothing is sent.
     * @param send the command, with the link and the ring's key
     */
    internal suspend fun <T> run(
        saveAttempt: suspend PairedRingStore.(serial: String, at: Instant) -> Boolean,
        send: suspend (link: ConnectedRing, key: String) -> T,
        saveAnswer: suspend PairedRingStore.(serial: String, answer: T) -> Unit,
    ): SwitchResult<T> = scope.async {
        guarded<SwitchResult<T>>({ SwitchResult.Failed(it) }) {
            val ring = if (isDemo()) null else pairedRingStore.read().ring
            if (ring == null) SwitchResult.NotAvailable else runOn(ring, saveAttempt, send, saveAnswer)
        }
    }.await()

    private suspend fun <T> runOn(
        ring: PairedRing,
        saveAttempt: suspend PairedRingStore.(String, Instant) -> Boolean,
        send: suspend (ConnectedRing, String) -> T,
        saveAnswer: suspend PairedRingStore.(String, T) -> Unit,
    ): SwitchResult<T> {
        // Only ever a local variable (ring-safety skill).
        val key = keyVault.loadReadable(ring.serial) ?: return SwitchResult.NoKey
        return connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
            // First, and not quietly: a link that drops halfway may have changed the ring, so no run without a record.
            if (!pairedRingStore.saveAttempt(ring.serial, clock.now())) {
                throw RingError.Internal("another ring was linked meanwhile")
            }
            val answer = send(link, key)
            // If this fails, the next sync asks the ring again.
            quietly { pairedRingStore.saveAnswer(ring.serial, answer) }
            SwitchResult.Done(answer)
        } ?: SwitchResult.Busy
    }
}
