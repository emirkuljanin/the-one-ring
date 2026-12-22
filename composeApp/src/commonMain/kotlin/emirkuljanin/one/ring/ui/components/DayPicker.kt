package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import kotlinx.datetime.LocalDate

/** Every day or night that can be shown, newest first. */
data class DayPicker(
    val options: List<DayOption>,
    val selectedIndex: Int,
) {
    val selected: DayOption get() = options[selectedIndex]
    val older: DayOption? get() = options.getOrNull(selectedIndex + 1)
    val newer: DayOption? get() = options.getOrNull(selectedIndex - 1)
}

data class DayOption(
    val date: LocalDate,
    val label: String,
)

/** ‹ and › step through the days; the title opens the whole list. [noun] is "day" or "night". */
@Composable
internal fun DayPickerRow(picker: DayPicker, noun: String, onSelect: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Step("‹", "Previous $noun", picker.older, onSelect)
        Box {
            TextButton(
                onClick = { open = true },
                // The gold accent is too faint for text on a light background.
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.semantics { onClick(label = "Choose a $noun", action = null) },
            ) {
                Text(picker.selected.label, style = MaterialTheme.typography.titleMedium)
                Text(" ▾", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                picker.options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            open = false
                            onSelect(option.date)
                        },
                    )
                }
            }
        }
        Step("›", "Next $noun", picker.newer, onSelect)
    }
}

@Composable
private fun Step(glyph: String, description: String, target: DayOption?, onSelect: (LocalDate) -> Unit) {
    IconButton(onClick = { target?.let { onSelect(it.date) } }, enabled = target != null) {
        Text(
            glyph,
            Modifier.clearAndSetSemantics { contentDescription = description },
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}
