package emirkuljanin.one.ring.ui.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A text that a mapper or ViewModel picked but that isn't written in a language yet (ADR 0010). The screen does that
 * with [asString], so mappers and ViewModels need no platform or Compose context, and a new phone language shows
 * at once.
 *
 * Two texts are equal when they are the same text with the same values, whatever the language.
 */
@Immutable
sealed interface UiText {
    /** From the translation files. [args] fill the placeholders, and can be texts themselves. */
    data class Translated(
        val id: StringResource,
        val args: List<Any>,
    ) : UiText

    /** The same in every language: a number, a clock time, or a technical detail. */
    data class Plain(val text: String) : UiText

    data class Joined(
        val parts: List<UiText>,
        val separator: String,
    ) : UiText
}

/** Args are numbers, strings or other [UiText]s. */
internal fun uiText(id: StringResource, vararg args: Any): UiText = UiText.Translated(id, args.asList())

internal fun String.asUiText(): UiText = UiText.Plain(this)

/** For lists and for parts that stand next to each other. Never to build a sentence: word order differs. */
internal fun List<UiText>.joined(separator: String = ", "): UiText = UiText.Joined(this, separator)

/** In the phone's language, or English. */
@Suppress("SpreadOperator") // the only way to pass a list of values, and it has a handful at most
@Composable
internal fun UiText.asString(): String = when (this) {
    is UiText.Plain -> text

    is UiText.Joined -> parts.map { it.asString() }.joinToString(separator)

    is UiText.Translated -> {
        val values = args.map { if (it is UiText) it.asString() else it }
        stringResource(id, *values.toTypedArray())
    }
}
