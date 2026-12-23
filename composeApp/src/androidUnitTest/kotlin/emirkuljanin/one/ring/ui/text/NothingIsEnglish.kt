package emirkuljanin.one.ring.ui.text

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.isRoot
import org.junit.Assert.assertEquals

private val placeholder = Regex("""%\d\$[sd]""")
private val word = Regex("""\p{L}{3}""")

/** The English texts without placeholders that differ in Norwegian. */
private val englishTexts = TranslationFile.english
    .filter { (key, text) -> "%" !in text && text != TranslationFile.norwegian[key] }
    .values.toSet()

/** The English sentences with placeholders, matching any value. */
private val englishSentences = TranslationFile.english
    .filter { (key, text) -> "%" in text && text != TranslationFile.norwegian[key] }
    .values.map { it.split(placeholder) }
    .filter { parts -> parts.any { word.containsMatchIn(it) } }
    .map { parts -> Regex(parts.joinToString(".+") { Regex.escape(it) }) }

/** Long enough not to turn up inside a Norwegian sentence by chance. */
private val longEnglishTexts = englishTexts.filter { it.length >= 12 }

/** Finds whole English texts, and longer ones inside a Norwegian sentence. Short ones inside a sentence go unseen. */
internal fun isEnglish(text: String): Boolean =
    text in englishTexts || longEnglishTexts.any { it in text } || englishSentences.any { it.matches(text) }

/** What is seen and what a screen reader says. */
internal fun SemanticsNodeInteractionsProvider.shownTexts(): List<String> = onAllNodes(isRoot().not())
    .fetchSemanticsNodes()
    .flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            listOfNotNull(
                node.config.getOrNull(SemanticsProperties.StateDescription),
                node.config.getOrNull(SemanticsActions.OnClick)?.label,
            )
    }

/** For a screen in Norwegian. */
internal fun SemanticsNodeInteractionsProvider.assertNothingIsEnglish() {
    assertEquals("still in English", emptyList<String>(), shownTexts().filter(::isEnglish))
}
