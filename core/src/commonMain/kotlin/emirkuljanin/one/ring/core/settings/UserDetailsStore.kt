package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Sex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * What the user entered about themselves, for the calories. A birth year instead of an age, so it doesn't go
 * out of date. Personal, so it never prints its values.
 */
data class UserDetails(
    val sex: Sex,
    val birthYear: Int,
    val weightKg: Double,
) {
    /** The age is the one they reach in [year]. */
    fun personIn(year: Int): Person = Person(sex, (year - birthYear).coerceAtLeast(0), weightKg)

    override fun toString(): String = "UserDetails(redacted)"
}

/** The user's own details. They stay in the app: nothing here is ever sent to the ring. */
interface UserDetailsStore {
    /** Null until they are entered. Never fails: details that can't be read look like none until they can. */
    val details: Flow<UserDetails?>

    /** One read, for the form. Throws a `RingError` when the details can't be read, as the other functions do. */
    suspend fun read(): UserDetails? = details.first()

    suspend fun save(details: UserDetails)

    suspend fun clear()
}

/** [UserDetailsStore] in a DataStore Preferences file. */
internal class DataStoreUserDetailsStore(private val store: DataStore<Preferences>) : UserDetailsStore {
    override val details: Flow<UserDetails?> = store.observe(unreadable = null, ::toDetails)

    override suspend fun read(): UserDetails? = settingsAccess { toDetails(store.data.first()) }

    override suspend fun save(details: UserDetails) {
        settingsAccess {
            store.edit {
                it[SEX] = details.sex.name
                it[BIRTH_YEAR] = details.birthYear
                it[WEIGHT_KG] = details.weightKg
            }
        }
    }

    override suspend fun clear() {
        settingsAccess { store.edit { it.clear() } }
    }

    private fun toDetails(prefs: Preferences): UserDetails? {
        val sex = Sex.entries.find { it.name == prefs[SEX] } ?: return null
        val birthYear = prefs[BIRTH_YEAR] ?: return null
        return prefs[WEIGHT_KG]?.let { UserDetails(sex, birthYear, it) }
    }

    private companion object {
        val SEX = stringPreferencesKey("sex")
        val BIRTH_YEAR = intPreferencesKey("birth_year")
        val WEIGHT_KG = doublePreferencesKey("weight_kg")
    }
}
