package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.flow.Flow
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What iOS said when the app asked for a background run. Stored by name. */
enum class WakeAnswer {
    /** iOS has the request. When it runs, and if it does, is up to iOS. */
    Accepted,

    /** This install isn't allowed to: its declarations are missing. */
    NotPermitted,

    /** Background runs aren't available to the app, for example because the user switched them off. */
    Unavailable,

    /** Any other refusal. */
    Refused,
}

/**
 * @property askedAt when the app last asked iOS for a background run, and what iOS [answer]ed.
 * @property wokenAt when iOS last started a run, however that one ended.
 */
@OptIn(ExperimentalTime::class)
data class BackgroundWakes(
    val askedAt: Instant? = null,
    val answer: WakeAnswer? = null,
    val wokenAt: Instant? = null,
)

/**
 * Whether iOS wakes the app at all, for Diagnostics. `SyncStatusStore` can't say that: a run that iOS ends early may
 * leave no record there, and a refused request never does. Writing never fails: it mustn't stop a sync.
 */
@OptIn(ExperimentalTime::class)
interface BackgroundWakeStore {
    val wakes: Flow<BackgroundWakes>

    suspend fun asked(at: Instant, answer: WakeAnswer)

    suspend fun woken(at: Instant)
}

/** [BackgroundWakeStore] in a DataStore Preferences file. */
@OptIn(ExperimentalTime::class)
internal class DataStoreBackgroundWakeStore(private val store: DataStore<Preferences>) : BackgroundWakeStore {
    override val wakes: Flow<BackgroundWakes> = store.observe(unreadable = BackgroundWakes()) { prefs ->
        BackgroundWakes(
            askedAt = prefs[ASKED_AT]?.let(Instant::fromEpochSeconds),
            answer = WakeAnswer.entries.find { it.name == prefs[ANSWER] },
            wokenAt = prefs[WOKEN_AT]?.let(Instant::fromEpochSeconds),
        )
    }

    override suspend fun asked(at: Instant, answer: WakeAnswer) = write {
        store.edit {
            it[ASKED_AT] = at.epochSeconds
            it[ANSWER] = answer.name
        }
    }

    override suspend fun woken(at: Instant) = write {
        store.edit { it[WOKEN_AT] = at.epochSeconds }
    }

    private suspend fun write(edit: suspend () -> Unit) {
        try {
            settingsAccess(edit)
        } catch (_: RingError) {
            // Only Diagnostics shows it: the next run writes it again.
        }
    }

    private companion object {
        val ASKED_AT = longPreferencesKey("asked_at_unix")
        val ANSWER = stringPreferencesKey("answer")
        val WOKEN_AT = longPreferencesKey("woken_at_unix")
    }
}
