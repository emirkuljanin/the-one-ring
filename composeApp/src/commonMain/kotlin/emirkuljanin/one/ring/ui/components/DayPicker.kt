package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.choose_day
import emirkuljanin.one.ring.ui.resources.choose_night
import emirkuljanin.one.ring.ui.resources.next_day
import emirkuljanin.one.ring.ui.resources.next_night
import emirkuljanin.one.ring.ui.resources.previous_day
import emirkuljanin.one.ring.ui.resources.previous_night
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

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
    val label: UiText,
)

/** ‹ and › step through the days; the title opens the whole list. */
@Composable
internal fun DayPickerRow(picker: DayPicker, span: Span, onSelect: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val choose = stringResource(span.choose)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Step("‹", stringResource(span.previous), picker.older, onSelect)
        Box {
            TextButton(
                onClick = { open = true },
                modifier = Modifier.semantics { onClick(label = choose, action = null) },
            ) {
                Text(picker.selected.label.asString(), style = MaterialTheme.typography.titleMedium)
                Text(" ▾", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                picker.options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label.asString()) },
                        onClick = {
                            open = false
                            onSelect(option.date)
                        },
                    )
                }
            }
        }
        Step("›", stringResource(span.next), picker.newer, onSelect)
    }
}

private val Span.previous get() = if (this == Span.Night) Res.string.previous_night else Res.string.previous_day
private val Span.next get() = if (this == Span.Night) Res.string.next_night else Res.string.next_day
private val Span.choose get() = if (this == Span.Night) Res.string.choose_night else Res.string.choose_day

@Composable
private fun Step(glyph: String, description: String, target: DayOption?, onSelect: (LocalDate) -> Unit) {
    IconButton(
        onClick = { target?.let { onSelect(it.date) } },
        enabled = target != null,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
    ) {
        Text(
            glyph,
            Modifier.clearAndSetSemantics { contentDescription = description },
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}
