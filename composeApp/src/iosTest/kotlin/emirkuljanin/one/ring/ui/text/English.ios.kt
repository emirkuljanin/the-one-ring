package emirkuljanin.one.ring.ui.text

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** iOS needs no context for Compose's own lookup. The simulator that runs the tests is in English. */
internal actual fun englishText(id: StringResource): String = runBlocking { getString(id) }
