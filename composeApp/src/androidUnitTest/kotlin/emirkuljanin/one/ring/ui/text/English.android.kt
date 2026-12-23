package emirkuljanin.one.ring.ui.text

import org.jetbrains.compose.resources.StringResource

/** Reads the file itself: Compose's own lookup needs an Android context, and these tests run without one. */
internal actual fun englishText(id: StringResource): String = TranslationFile.english.getValue(id.key)
