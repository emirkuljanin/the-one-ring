package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.open_tab
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Where tapping a card leads. [tab] is that tab's name in the bottom bar, for screen readers. It is `null` when the
 * card's own title already says what opens.
 */
internal data class CardLink(
    val tab: StringResource? = null,
    val onOpen: () -> Unit,
)

/**
 * A full-width card. With a [link] all of it can be tapped, and a screen reader calls it a button. Its title then goes
 * in a [LinkTitle], which marks it with an arrow.
 */
@Composable
internal fun LinkCard(link: CardLink?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (link == null) {
        Card(modifier.fillMaxWidth(), content = content)
    } else {
        val open = link.tab?.let { stringResource(Res.string.open_tab, stringResource(it)) }
        val button = Modifier.semantics {
            role = Role.Button
            open?.let { onClick(label = it, action = null) }
        }
        Card(onClick = link.onOpen, modifier = modifier.then(button).fillMaxWidth(), content = content)
    }
}

/** The first line of a [LinkCard]: its title, and an arrow at the end when there is a [link]. */
@Composable
internal fun LinkTitle(link: CardLink?, title: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { title() }
        if (link != null) Arrow()
    }
}

/** Gold, because it can be tapped. Only for the eye: a screen reader hears that the card is a button. */
@Composable
private fun Arrow() {
    val gold = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(20.dp)) {
        val tip = Offset(size.width * 0.9f, size.height * 0.5f)
        listOf(0.22f, 0.78f).forEach { end ->
            drawLine(gold, Offset(size.width * 0.62f, size.height * end), tip, 2.dp.toPx(), StrokeCap.Round)
        }
    }
}
