package emirkuljanin.one.ring.ui.heart.live

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.live_title
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark

/** How often the seconds are looked at when nothing moves. */
private val STILL_TICK = 250.milliseconds

/** The aside goes below when the text is too large for one line. */
@Composable
internal fun Title(aside: String? = null) = FlowRow(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    itemVerticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(Res.string.live_title), style = MaterialTheme.typography.titleMedium)
    aside?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Always takes up its line, so the button below stays where it is. Screen readers announce it. */
@Composable
internal fun Status(text: String) = Text(
    text,
    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyMedium,
    textAlign = TextAlign.Center,
)

@Composable
internal fun elapsedSince(start: TimeMark, everyFrame: Boolean): State<Duration> =
    produceState(start.elapsedNow(), start, everyFrame) {
        while (true) {
            if (everyFrame) withInfiniteAnimationFrameMillis { } else delay(STILL_TICK)
            value = start.elapsedNow()
        }
    }
