package emirkuljanin.one.ring.ui.text

import org.jetbrains.compose.resources.StringResource

/**
 * What the user reads in English, for tests of mappers and ViewModels: those return texts without a language.
 * Compose resolves them in the app and in the UI tests; `commonTest` has no composition.
 */
internal fun UiText.english(): String = when (this) {
    is UiText.Plain -> text

    is UiText.Joined -> parts.joinToString(separator) { it.english() }

    is UiText.Translated -> args.foldIndexed(englishText(id)) { index, text, arg ->
        text.replace("%${index + 1}\$s", if (arg is UiText) arg.english() else "$arg")
    }
}

/** The text in `values/strings.xml`, with its placeholders. */
internal expect fun englishText(id: StringResource): String
