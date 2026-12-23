package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import javax.imageio.ImageIO
import javax.xml.parsers.DocumentBuilderFactory

/**
 * docs/images/app-icon.svg is the app icon. Android's drawables must have exactly its shapes, so anything this rule
 * doesn't know (another element or attribute) also fails. The iOS picture is compared in one spot of every part.
 */
class AppIconTest {
    private data class Shape(
        val color: String,
        val path: String,
    )

    private val drawables = "androidApp/src/main/res/drawable"
    private val svg = elements("docs/images/app-icon.svg")
    private val shapes = svg.filter {
        it.tagName == "path"
    }.map { Shape(it.getAttribute("fill"), it.getAttribute("d")) }
    private val background = svg.firstOrNull { it.tagName == "rect" }?.getAttribute("fill").orEmpty()

    @Test
    fun `the app icon is one drawing in the theme's colours`() {
        val violations = svgViolations() + paletteViolations() + androidViolations() + iosViolations()
        assertNoViolations("the same icon on Android and iOS", "docs/ios.md -> The app icon", violations)
    }

    private fun svgViolations() = buildList {
        val tags = listOf("svg", "rect", "g") + List(PARTS.size) { "path" }
        if (svg.map { it.tagName } !=
            tags
        ) {
            add("app-icon.svg must be a background and one group with the paths of $PARTS")
        }
        val group = svg.firstOrNull { it.tagName == "g" }?.attributes()
        if (group != mapOf("fill-rule" to "evenodd")) add("app-icon.svg: the group must only have fill-rule=evenodd")
        svg.filter { it.tagName == "path" && it.attributes().keys != setOf("fill", "d") }
            .forEach { add("app-icon.svg: a path must only have fill and d, not ${it.attributes().keys}") }
    }

    private fun paletteViolations(): List<String> {
        val palette = Repo.file("composeApp/src/commonMain/kotlin/emirkuljanin/one/ring/ui/theme/Palette.kt").readText()
        val dark = palette.substringAfter("DarkColors = ").substringBefore("\n)")
        return (shapes.map { it.color } + background).distinct()
            .filterNot { "Color(0xFF${it.removePrefix("#")})" in dark }
            .map { "app-icon.svg: $it isn't in DarkColors" }
    }

    private fun androidViolations() = buildList {
        val foreground = shapes.map { vectorPath(it.color, it.path) }
        if (vector("ic_launcher_foreground") != foreground) add("ic_launcher_foreground.xml differs from app-icon.svg")

        val square = listOf(mapOf("android:fillColor" to background, "android:pathData" to "M0,0H108V108H0Z"))
        if (vector("ic_launcher_background") != square) add("ic_launcher_background.xml isn't a square in $background")

        // One colour, so the band and the rim are one shape: the outline of the band with the hole of the rim.
        // The inside is see-through, or the sensors on it would disappear.
        if (shapes.size == PARTS.size) {
            val paths = PARTS.zip(shapes.map { it.path }).toMap()
            val outline = paths.getValue("band").substringBefore("Z") + "Z" + paths.getValue("rim").substringAfter("Z")
            val themed = listOf(
                vectorPath(WHITE, outline),
                vectorPath(WHITE, paths.getValue("inside")) + ("android:fillAlpha" to "0.4"),
                vectorPath(WHITE, paths.getValue("sensors")),
            )
            if (vector("ic_launcher_monochrome") != themed) {
                add("ic_launcher_monochrome.xml differs from app-icon.svg")
            }
        }
    }

    private fun iosViolations(): List<String> {
        val png = ImageIO.read(Repo.file("iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/AppIcon.png"))
        if (png.width != 1024 || png.height != 1024 || png.colorModel.hasAlpha()) {
            return listOf("AppIcon.png must be 1024 x 1024 without transparency")
        }
        val spots = PARTS.zip(shapes.map { it.color }) + listOf("corner" to background, "hole" to background)
        return spots.mapNotNull { (part, color) ->
            val (x, y) = SPOTS.getValue(part)
            val found = "#%06X".format(png.getRGB(x, y) and 0xFFFFFF)
            if (found == color) null else "AppIcon.png: the $part is $found, not $color. Render it again"
        }
    }

    private fun vectorPath(color: String, path: String) =
        mapOf("android:fillColor" to color, "android:fillType" to "evenOdd", "android:pathData" to path)

    /** The attributes of every path, or of whatever else is in there. */
    private fun vector(name: String): List<Map<String, String>> {
        val all = elements("$drawables/$name.xml")
        val size = listOf("width" to "108dp", "height" to "108dp", "viewportWidth" to "108", "viewportHeight" to "108")
        val expected = size.associate { (key, value) -> "android:$key" to value }
        val root = all.first()
        if (root.attributes().filterKeys { !it.startsWith("xmlns") } != expected) return listOf(root.attributes())
        return all.drop(1).map { if (it.tagName == "path") it.attributes() else mapOf("element" to it.tagName) }
    }

    /** Every element of the file, in drawing order. */
    private fun elements(file: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(Repo.file(file))
            .getElementsByTagName("*")
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun Element.attributes(): Map<String, String> =
        List(attributes.length) { attributes.item(it) }.associate { it.nodeName to it.nodeValue }

    private companion object {
        const val WHITE = "#FFFFFF"

        /** The paths of the drawing, in order. */
        val PARTS = listOf("band", "inside", "rim", "sensors")

        /** A pixel of the iOS picture in the middle of every part. */
        val SPOTS = mapOf(
            "band" to (512 to 720),
            "inside" to (512 to 292),
            "rim" to (512 to 250),
            "sensors" to (512 to 341),
            "corner" to (0 to 0),
            "hole" to (512 to 512),
        )
    }
}
