package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Card
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.open_tab
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Where tapping a card leads. [tab] is that tab's name in the bottom bar, for screen readers. */
internal data class CardLink(
    val tab: StringResource,
    val onOpen: () -> Unit,
)

/** A full-width card. With a [link] all of it can be tapped, and a screen reader says which tab it opens. */
@Composable
internal fun LinkCard(link: CardLink?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (link == null) {
        Card(modifier.fillMaxWidth(), content = content)
    } else {
        val open = stringResource(Res.string.open_tab, stringResource(link.tab))
        val button = Modifier.semantics {
            role = Role.Button
            onClick(label = open, action = null)
        }
        Card(onClick = link.onOpen, modifier = modifier.then(button).fillMaxWidth(), content = content)
    }
}
