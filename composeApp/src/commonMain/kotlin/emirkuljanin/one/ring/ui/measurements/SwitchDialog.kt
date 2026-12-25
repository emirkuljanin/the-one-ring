package emirkuljanin.one.ring.ui.measurements

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import emirkuljanin.one.ring.ui.components.DialogText
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.cancel
import emirkuljanin.one.ring.ui.resources.measurements_enable
import emirkuljanin.one.ring.ui.resources.measurements_turn_off
import org.jetbrains.compose.resources.stringResource

/** Asks before a setting on the ring is switched [on] or off (tier 2). */
@Composable
internal fun SwitchDialog(on: Boolean, title: String, detail: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { DialogText(detail) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(if (on) Res.string.measurements_enable else Res.string.measurements_turn_off))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
