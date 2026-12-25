package emirkuljanin.one.ring.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.wake_title
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** Diagnostics → "Background sync on this iPhone". Shows nothing on Android. */
@Composable
fun BackgroundWakeCard(state: BackgroundWakeUiState) {
    if (state !is BackgroundWakeUiState.Content) return
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.wake_title), style = MaterialTheme.typography.titleSmall)
            Text(
                state.setting.asString(),
                color = if (state.isBlocked) MaterialTheme.colorScheme.error else LocalContentColor.current,
                style = MaterialTheme.typography.bodyMedium,
            )
            state.request.forEach { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
            Text(state.lastRun.asString(), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
