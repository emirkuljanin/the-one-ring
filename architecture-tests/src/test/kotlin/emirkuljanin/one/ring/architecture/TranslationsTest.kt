package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Every text a user can see or hear comes from the translation files, in every language (ADR 0010). */
class TranslationsTest {
    private val resources = Repo.file("composeApp/src/commonMain/composeResources")
    private val literal = Regex("""\"((?:[^"\\]|\\.)*)\"""")
    private val interpolated = Regex("""\$\{[^}]*\}|\$\w+""")
    private val word = Regex("""\p{L}{2}""")
    private val annotations = Regex("""^(@[\w:.]+(\([^)]*\))?\s*)+""")

    /** Compose fills only these in. It would show any other kind, such as "%s", as it is. */
    private val placeholder = Regex("""%\d+\$[sd]""")
    private val otherPlaceholder = Regex("""%[\w$]""")
    private val docs = "docs/adr/0010-translations.md"

    /** Names, units and abbreviations that aren't translated. Any other text equal to the English one was forgotten. */
    private val sameInEveryLanguage = setOf(
        "app_name", "input_hrv", "measured_spo2", "metric_spo2", "score_beta", "stage_rem", "tab_spo2",
        "pairing_link_problem", // only a placeholder and a full stop
        "size_kb", "size_mb", "unit_celsius", "unit_kcal", "unit_km", "unit_minutes", "unit_ms", "unit_percent",
    )

    private val folders = resources.listFiles().orEmpty().filter { it.name.startsWith("values") }

    /** "nb" to its texts by key; English is "en". */
    private val languages: Map<String, Map<String, String>> = folders.associate { folder ->
        folder.name.removePrefix("values").removePrefix("-").ifEmpty { "en" } to
            elements(File(folder, "strings.xml")).associate { it.getAttribute("name") to it.textContent }
    }

    private fun elements(file: File): List<Element> {
        val children = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return (0 until children.length).map(children::item).filterIsInstance<Element>()
    }

    @Test
    fun `shared UI code holds no texts`() {
        val violations = Repo.production
            .filter { "/composeApp/src/commonMain/" in it.unixPath }
            // Made-up values for previews, and drawings.
            .filterNot { it.name == "PreviewData" || it.name == "TabIcons" }
            .flatMap { file ->
                file.text.lines().mapIndexedNotNull { i, line ->
                    val code = line.trimStart().takeUnless { it.startsWith("*") || it.startsWith("/") }.orEmpty()
                        .replace(annotations, "").substringBefore(" // ")
                    val texts = literal.findAll(code).map { it.groupValues[1] }
                    val hasText = texts.any { word.containsMatchIn(it.replace(interpolated, "")) }
                    "${file.relativePath}:${i + 1}: ${line.trim()}"
                        .takeIf { hasText && "fun toString()" !in code }
                }
            }
        assertNoViolations("texts come from composeResources, in every language", docs, violations)
    }

    @Test
    fun `every language has every text with the same placeholders`() {
        val english = languages.getValue("en")
        fun placeholders(text: String?) = placeholder.findAll(text.orEmpty()).map { it.value }.toList().sorted()
        val violations = languages.flatMap { (language, texts) ->
            (english.keys - texts.keys).map { "$language: $it is missing" } +
                (texts.keys - english.keys).map { "$language: $it isn't in English" } +
                texts.filterValues { it.isBlank() }.keys.map { "$language: $it is empty" } +
                texts.filter { (key, text) -> key in english && placeholders(text) != placeholders(english[key]) }
                    .keys.map { "$language: $it has other placeholders than the English text" } +
                texts.filterValues { otherPlaceholder.containsMatchIn(it.replace(placeholder, "")) }
                    .keys.map { "$language: $it has a placeholder that isn't like %1\$s" } +
                texts.filter { (key, text) -> language != "en" && text == english[key] && key !in sameInEveryLanguage }
                    .keys.map { "$language: $it is still in English" }
        }
        assertNoViolations("translations are complete", docs, violations)
    }

    /** The other rules only read `<string>`, so nothing else may hold texts. */
    @Test
    fun `translation files hold only plain texts`() {
        val violations = folders.flatMap { folder ->
            folder.list().orEmpty().filter {
                it != "strings.xml"
            }.map { "${folder.name}/$it: only strings.xml is checked" } +
                elements(File(folder, "strings.xml")).filter { it.tagName != "string" }
                    .map {
                        "${folder.name}: <${it.tagName}> ${it.getAttribute("name")} isn't checked by these rules yet"
                    }
        }
        assertNoViolations("every text is a <string>", docs, violations)
    }

    /** Both phones only offer the languages that they are told about. */
    @Test
    fun `Android and iOS know every language`() {
        val android = Repo.file("androidApp/src/main/res/xml/locales_config.xml").readText()
        val ios = Repo.file(
            "iosApp/project.yml",
        ).readText().substringAfter("CFBundleLocalizations: [").substringBefore("]")
        val violations = languages.keys.flatMap { language ->
            listOfNotNull(
                "$language isn't in locales_config.xml".takeIf { "android:name=\"$language\"" !in android },
                "$language isn't in CFBundleLocalizations in project.yml".takeIf { language !in ios.split(", ") },
                "$language has no iosApp/iosApp/$language.lproj/InfoPlist.strings".takeIf {
                    language != "en" && !Repo.file("iosApp/iosApp/$language.lproj/InfoPlist.strings").isFile
                },
            )
        }
        assertNoViolations("both apps list the languages of the translation files", docs, violations)
    }
}
