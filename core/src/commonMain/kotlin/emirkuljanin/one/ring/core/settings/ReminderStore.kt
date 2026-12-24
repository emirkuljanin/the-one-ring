package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow

/** The Device screen's "Reminders" switch. */
interface ReminderStore {
    /** Off until the user switches them on. Never fails: a setting that can't be read looks off until it can. */
    val isOn: Flow<Boolean>

    /** Throws a `RingError` when it can't be saved. */
    suspend fun setOn(on: Boolean)
}

/** [ReminderStore] in a DataStore Preferences file. */
internal class DataStoreReminderStore(private val store: DataStore<Preferences>) : ReminderStore {
    override val isOn: Flow<Boolean> = store.observe(unreadable = false) { it[ON] == true }

    override suspend fun setOn(on: Boolean) {
        settingsAccess { store.edit { it[ON] = on } }
    }

    private companion object {
        val ON = booleanPreferencesKey("reminders_on")
    }
}
