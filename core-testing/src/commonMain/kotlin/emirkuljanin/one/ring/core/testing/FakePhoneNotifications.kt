package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.platform.ReminderText
import emirkuljanin.one.ring.core.settings.ReminderStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** [PhoneNotifications] that keeps the plan in [planned]. Asking turns [allowed] into [answer]. */
@OptIn(ExperimentalTime::class)
class FakePhoneNotifications(
    var allowed: Boolean = true,
    var answer: Boolean = true,
) : PhoneNotifications {
    val planned = mutableMapOf<Reminder, Pair<Instant, ReminderText>>()
    val cancelled = mutableListOf<Reminder>()

    /** When set, [askToAllow] waits for it, like the system's dialog. */
    var gate: CompletableDeferred<Unit>? = null
    var asked = 0
        private set

    override suspend fun isAllowed(): Boolean = allowed

    override suspend fun askToAllow(): Boolean {
        asked++
        gate?.await()
        allowed = answer
        return allowed
    }

    override suspend fun schedule(reminder: Reminder, at: Instant, text: ReminderText) {
        planned[reminder] = at to text
    }

    override suspend fun cancel(reminder: Reminder) {
        cancelled += reminder
        planned -= reminder
    }
}

/** In-memory [ReminderStore]. [problem] makes every write fail. */
class FakeReminderStore(
    on: Boolean = false,
    var problem: RingError? = null,
) : ReminderStore {
    override val isOn = MutableStateFlow(on)

    override suspend fun setOn(on: Boolean) {
        problem?.let { throw it }
        isOn.value = on
    }
}
