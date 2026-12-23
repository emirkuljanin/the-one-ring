package emirkuljanin.one.ring.ui.details

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton

/** What the form does. */
class DetailsActions(
    val onWeight: (String) -> Unit = {},
    val onBirthYear: (String) -> Unit = {},
    val onSex: (Sex) -> Unit = {},
    val onSave: () -> Unit = {},
    val onRemove: () -> Unit = {},
)

/** Stateful entry of Device → "Your details". */
@Composable
fun DetailsScreen(viewModel: DetailsViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state is DetailsUiState.Done) LaunchedEffect(Unit) { onDone() }
    DetailsContent(
        state,
        DetailsActions(
            onWeight = viewModel::typeWeight,
            onBirthYear = viewModel::typeBirthYear,
            onSex = viewModel::pickSex,
            onSave = viewModel::save,
            onRemove = viewModel::remove,
        ),
    )
}

@Composable
fun DetailsContent(state: DetailsUiState, actions: DetailsActions) {
    val focus = LocalFocusManager.current
    Column(
        // iPhone's number pads have no key that closes them, so a tap next to the fields does.
        modifier = Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your details", style = MaterialTheme.typography.headlineMedium)
        when (state) {
            DetailsUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            is DetailsUiState.Form -> DetailsForm(state, actions)
            DetailsUiState.Done -> Unit // closing
        }
    }
}

@Composable
private fun DetailsForm(form: DetailsUiState.Form, actions: DetailsActions) {
    Text(
        "The calories in this app depend on your weight, age and sex. These details are only used in this " +
            "app, and never sent to the ring.",
        style = MaterialTheme.typography.bodyMedium,
    )
    val weightKeys = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)
    val yearKeys = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
    val focus = LocalFocusManager.current
    NumberField("Weight in kg", form.weight, form.weightProblem, weightKeys, actions.onWeight)
    NumberField("Birth year", form.birthYear, form.birthYearProblem, yearKeys, actions.onBirthYear)
    SexChoice(form.sex) {
        focus.clearFocus() // done typing: show the rest of the form
        actions.onSex(it)
    }
    form.problem?.let { ProblemText(it) }
    Button(onClick = actions.onSave, enabled = form.canSave) { Text("Save") }
    if (form.isStored) {
        SecondaryButton(onClick = actions.onRemove, enabled = !form.isSaving) { Text("Remove my details") }
    }
    Text(
        "Calories stay an estimate. Your weight now is used for every day, also for past ones.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    problem: String?,
    keyboard: KeyboardOptions,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = problem != null,
        supportingText = problem?.let { { Text(it) } },
        keyboardOptions = keyboard,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SexChoice(selected: Sex?, onPick: (Sex) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text("Sex", style = MaterialTheme.typography.titleSmall)
        Sex.entries.forEach { sex ->
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = sex == selected, role = Role.RadioButton) { onPick(sex) }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = sex == selected, onClick = null)
                Text(sex.label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private val Sex.label: String
    get() = when (this) {
        Sex.Female -> "Female"
        Sex.Male -> "Male"
        Sex.Unspecified -> "Prefer not to say (uses the average of both)"
    }
