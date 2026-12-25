package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.platform.BackgroundRefreshSetting
import emirkuljanin.one.ring.core.platform.BackgroundRefreshState
import emirkuljanin.one.ring.core.settings.BackgroundWakeStore
import emirkuljanin.one.ring.core.settings.BackgroundWakes
import emirkuljanin.one.ring.core.settings.WakeAnswer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** In-memory [BackgroundWakeStore]. */
@OptIn(ExperimentalTime::class)
class FakeBackgroundWakeStore : BackgroundWakeStore {
    override val wakes = MutableStateFlow(BackgroundWakes())

    override suspend fun asked(at: Instant, answer: WakeAnswer) {
        wakes.update { it.copy(askedAt = at, answer = answer) }
    }

    override suspend fun woken(at: Instant) {
        wakes.update { it.copy(wokenAt = at) }
    }
}

/** A phone whose setting tests can change. Null is a phone without one, such as an Android phone. */
class FakeBackgroundRefreshSetting(var state: BackgroundRefreshState? = BackgroundRefreshState.On) :
    BackgroundRefreshSetting {
    override suspend fun read(): BackgroundRefreshState? = state
}
