package emirkuljanin.one.ring.ui.components

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

/**
 * The day or night picked on a tab: `null` follows the newest one. It's kept in the tab's saved state, so it's still
 * there when Android has ended the app in the background and the user comes back.
 *
 * @param startOn what to show until the user picks something. A restored pick wins, also when that is `null`.
 */
internal class PickedDate(
    savedState: SavedStateHandle,
    startOn: LocalDate? = null,
) {
    private val saved = savedState.getMutableStateFlow(key, startOn?.toString())

    val date: LocalDate? get() = saved.value.toDate()
    val changes: Flow<LocalDate?> = saved.map { it.toDate() }

    fun pick(date: LocalDate?) {
        saved.value = date?.toString()
    }

    private fun String?.toDate(): LocalDate? = this?.let(LocalDate::parse)

    private companion object {
        /** Navigation keeps a route's arguments in the same saved state, so this can't be the name of one. */
        val key = PickedDate::date.name
    }
}
