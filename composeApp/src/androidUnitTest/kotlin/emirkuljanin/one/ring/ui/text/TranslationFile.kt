package emirkuljanin.one.ring.ui.text

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The app's translation files as they are on disk. Unit tests run in the module's folder. */
internal object TranslationFile {
    val english: Map<String, String> by lazy { read("values") }
    val norwegian: Map<String, String> by lazy { read("values-nb") }

    private fun read(folder: String): Map<String, String> {
        val file = File("src/commonMain/composeResources/$folder/strings.xml")
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
            file,
        ).getElementsByTagName("string")
        return (0 until strings.length).associate { i ->
            val string = strings.item(i)
            string.attributes.getNamedItem("name").nodeValue to string.textContent.replace("\\n", "\n")
        }
    }
}
