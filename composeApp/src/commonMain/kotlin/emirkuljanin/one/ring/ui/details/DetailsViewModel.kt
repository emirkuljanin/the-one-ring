package emirkuljanin.one.ring.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.settings.UserDetails
import emirkuljanin.one.ring.core.settings.UserDetailsStore
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.details_not_read
import emirkuljanin.one.ring.ui.resources.details_not_removed
import emirkuljanin.one.ring.ui.resources.details_not_saved
import emirkuljanin.one.ring.ui.resources.details_weight_range
import emirkuljanin.one.ring.ui.resources.details_year_range
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

/**
 * The form for the user's weight, birth year and sex. Saving is enough: `AppContainer` observes the store and
 * loads the summary again, so every screen gets the new calories.
 */
class DetailsViewModel(
    private val store: UserDetailsStore,
    private val today: () -> LocalDate,
) : ViewModel() {
    private val _state = MutableStateFlow<DetailsUiState>(DetailsUiState.Loading)
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = try {
                store.read().toForm()
            } catch (_: RingError) {
                DetailsUiState.Form(problem = uiText(Res.string.details_not_read))
            }
        }
    }

    fun typeWeight(text: String) = edit { it.copy(weight = text, weightProblem = null) }

    fun typeBirthYear(text: String) = edit { it.copy(birthYear = text, birthYearProblem = null) }

    fun pickSex(sex: Sex) = edit { it.copy(sex = sex) }

    fun save() {
        val form = _state.value as? DetailsUiState.Form ?: return
        val sex = form.sex ?: return
        if (form.isSaving) return
        val weightKg = parseWeight(form.weight)
        val years = birthYears()
        val birthYear = form.birthYear.trim().toIntOrNull()?.takeIf { it in years }
        if (weightKg == null || birthYear == null) {
            _state.value = form.copy(
                weightProblem = uiText(Res.string.details_weight_range, MIN_WEIGHT_KG, MAX_WEIGHT_KG)
                    .takeIf { weightKg == null },
                birthYearProblem = uiText(Res.string.details_year_range, years.first, years.last)
                    .takeIf { birthYear == null },
            )
            return
        }
        write(form, uiText(Res.string.details_not_saved)) { store.save(UserDetails(sex, birthYear, weightKg)) }
    }

    fun remove() {
        val form = _state.value as? DetailsUiState.Form ?: return
        if (!form.isSaving) write(form, uiText(Res.string.details_not_removed)) { store.clear() }
    }

    private fun write(form: DetailsUiState.Form, failure: UiText, block: suspend () -> Unit) {
        _state.value = form.copy(isSaving = true, problem = null)
        viewModelScope.launch {
            _state.value = try {
                block()
                DetailsUiState.Done
            } catch (_: RingError) {
                form.copy(problem = failure)
            }
        }
    }

    private fun edit(change: (DetailsUiState.Form) -> DetailsUiState.Form) =
        _state.update { if (it is DetailsUiState.Form && !it.isSaving) change(it) else it }

    private fun birthYears(): IntRange = today().year.let { it - MAX_AGE..it - MIN_AGE }
}

private fun UserDetails?.toForm() = if (this == null) {
    DetailsUiState.Form()
} else {
    DetailsUiState.Form(weightLabel(weightKg), "$birthYear", sex, isStored = true)
}

/** Accepts "72.5" and "72,5", rounded to 0.1 kg. Null when it isn't a plausible weight. */
private fun parseWeight(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
    ?.takeIf { it >= MIN_WEIGHT_KG && it <= MAX_WEIGHT_KG }
    ?.let { (it * TENTHS).roundToInt() / TENTHS }

private fun weightLabel(kg: Double): String = "$kg".removeSuffix(".0")

private const val TENTHS = 10.0
private const val MIN_WEIGHT_KG = 30
private const val MAX_WEIGHT_KG = 250
private const val MIN_AGE = 10
private const val MAX_AGE = 110
