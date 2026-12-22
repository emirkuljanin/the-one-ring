package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RereadingDataStoreTest {
    private val key = stringPreferencesKey("key")

    /** The worst case of the real one: a collector gets what is stored when it starts, and nothing after that. */
    private class ForgetfulDataStore(private val slowness: Duration = Duration.ZERO) : DataStore<Preferences> {
        private var stored = emptyPreferences()

        override val data: Flow<Preferences> = flow {
            emit(stored)
            awaitCancellation()
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(stored).also {
                // Like the real one, it finishes the write when the caller is gone.
                withContext(NonCancellable) {
                    delay(slowness)
                    stored = it
                }
                currentCoroutineContext().ensureActive()
            }
    }

    @Test
    fun aCollectorSeesEveryWrite() = runTest {
        val store = RereadingDataStore(ForgetfulDataStore())
        val seen = mutableListOf<String?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.data.collect { seen += it[key] } }

        store.edit { it[key] = "first" }
        store.edit { it[key] = "first" }
        store.edit { it[key] = "second" }

        assertEquals(listOf(null, "first", "second"), seen, "and nothing twice")
    }

    @Test
    fun aCancelledCallerDoesNotHideTheWrite() = runTest {
        val store = RereadingDataStore(ForgetfulDataStore(slowness = 1.seconds))
        val seen = mutableListOf<String?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.data.collect { seen += it[key] } }

        val caller = launch { store.edit { it[key] = "saved" } }
        runCurrent()
        caller.cancel()
        advanceUntilIdle()

        assertEquals(listOf(null, "saved"), seen)
    }
}
