package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test
import javax.imageio.ImageIO

/** Code conventions from the kmp-conventions, compose-ui, testing and health-data skills. */
class ConventionsTest {
    private val productionClasses by lazy { Repo.production.flatMap { it.classes(includeNested = true) } }

    @Test
    fun `ViewModels live in ui, extend ViewModel and have a UiState`() {
        val uiStates = Repo.production.flatMap { file ->
            file.interfaces(includeNested = false).map { it.name } + file.classes(includeNested = false).map { it.name }
        }.toSet()
        val violations = productionClasses.filter { it.name.endsWith("ViewModel") }.flatMap { vm ->
            buildList {
                val inUi = vm.packagee?.name?.startsWith("emirkuljanin.one.ring.ui.") == true
                if (!inUi) add("${vm.name} is not in emirkuljanin.one.ring.ui.<feature>")
                if (!vm.hasParentWithName("ViewModel")) add("${vm.name} doesn't extend androidx.lifecycle.ViewModel")
                val state = vm.name.removeSuffix("ViewModel") + "UiState"
                if (state !in uiStates) add("${vm.name} has no $state (one sealed UiState per screen)")
            }
        }
        assertNoViolations(
            "one ViewModel + UiState per screen, in ui/<feature>/",
            "compose-ui skill -> Screen pattern",
            violations,
        )
    }

    @Test
    fun `DTOs are serializable with nullable defaulted fields`() {
        val violations = productionClasses
            .filter { it.packagee?.name?.startsWith("emirkuljanin.one.ring.core.data.dto") == true }
            .flatMap { dto ->
                buildList {
                    if (!dto.hasAnnotationWithName("Serializable")) add("${dto.name} is missing @Serializable")
                    dto.primaryConstructor?.parameters.orEmpty().forEach { p ->
                        if (!p.type.isNullable || p.defaultValue?.trim() != "null") {
                            add("${dto.name}.${p.name} must be nullable with `= null` (upstream may drop fields)")
                        }
                    }
                }
            }
        assertNoViolations(
            "DTO fields are all nullable and default to null",
            "docs/data-model.md -> Conventions",
            violations,
        )
    }

    @Test
    fun `no expect classes, only tiny expect functions and values`() {
        val violations = Repo.scope.files.flatMap {
            it.classes(includeNested = true) +
                it.interfaces(includeNested = true)
        }
            .filter { it.hasExpectModifier }
            .map { "${it.name} is an expect class/interface: use an interface + injected implementation" }
        assertNoViolations(
            "behaviour goes behind interfaces, not expect classes",
            "AGENTS.md -> Layering; ADR 0003",
            violations,
        )
    }

    @Test
    fun `actual declarations live in platform-suffixed files`() {
        val violations = Repo.scope.files
            .filter { file -> file.sourceSetName.endsWith("Main") && file.sourceSetName != "commonMain" }
            .filter { file -> Regex("""(?m)^\s*actual\s""").containsMatchIn(file.text) }
            .filterNot { file ->
                val platform = file.sourceSetName.removeSuffix("Main")
                file.unixPath.endsWith(".$platform.kt")
            }
            .map {
                val platform = it.sourceSetName.removeSuffix("Main")
                "${it.relativePath} has `actual` declarations but isn't named Foo.$platform.kt"
            }
        assertNoViolations(
            "expect/actual file naming",
            "kmp-conventions skill -> Interfaces over expect/actual",
            violations,
        )
    }

    @Test
    fun `every core interface has a fake in core-testing`() {
        val fakes = Repo.scope.files
            .filter { it.unixPath.contains("/core-testing/") }
            .flatMap { it.classes(includeNested = false) + it.objects(includeNested = false) }
            .map { it.name }
            .toSet()
        val violations = Repo.production
            .filter { it.unixPath.contains("/core/src/commonMain/") }
            .flatMap { it.interfaces(includeNested = false) }
            .filterNot { it.hasSealedModifier || it.hasPrivateModifier || it.hasInternalModifier }
            .filterNot { "Fake${it.name}" in fakes }
            .map { "${it.name} has no Fake${it.name} in :core-testing" }
        assertNoViolations("each :core interface gets a shared fake", "testing skill -> Fakes and fixtures", violations)
    }

    @Test
    fun `logging goes through the Log seam`() {
        val violations = Repo.production
            .filterNot { it.packagee?.name?.startsWith("emirkuljanin.one.ring.core.log") == true }
            .flatMap { file ->
                buildList {
                    if (Regex("""\bprintln\(""").containsMatchIn(file.text)) add("${file.relativePath} calls println")
                    if (file.imports.any {
                            it.name == "android.util.Log"
                        }
                    ) {
                        add("${file.relativePath} imports android.util.Log")
                    }
                }
            }
        assertNoViolations(
            "log through core/log (redaction, isDebug gating)",
            "secrets-and-privacy skill -> Logging",
            violations,
        )
    }

    @Test
    fun `colours are defined only in the theme`() {
        val violations = Repo.production
            .filter { it.unixPath.contains("/composeApp/") && !it.unixPath.contains("/ui/theme/") }
            .flatMap { file ->
                Regex("""\bColor\(\s*0x\w+""").findAll(file.text).map { "${file.relativePath}: ${it.value})" }.toList()
            }
        assertNoViolations("take colours from the theme", "compose-ui skill -> Theme", violations)
    }

    @Test
    fun `the launch window has the theme's background`() {
        val palette = Repo.file("composeApp/src/commonMain/kotlin/emirkuljanin/one/ring/ui/theme/Palette.kt").readText()
        val inTheme = Regex("""\n    background = Color\(0xFF(\w{6})\)""").findAll(palette).map {
            it.groupValues[1]
        }.toList()
        val inWindow = listOf("values", "values-night").map { folder ->
            val colors = Repo.file("androidApp/src/main/res/$folder/colors.xml").readText()
            Regex("""name="window_background">#(\w{6})<""").find(colors)?.groupValues?.get(1)
        }
        val violations = if (inTheme ==
            inWindow
        ) {
            emptyList()
        } else {
            listOf("Palette.kt has $inTheme, colors.xml $inWindow")
        }
        assertNoViolations("opening the app doesn't flash", "compose-ui skill -> Theme", violations)
    }

    @Test
    fun `the app icon is one drawing in the theme's colours`() {
        val palette = Repo.file("composeApp/src/commonMain/kotlin/emirkuljanin/one/ring/ui/theme/Palette.kt").readText()
        val dark = palette.substringAfter("DarkColors = ").substringBefore("\n)")
        val svg = Repo.file("docs/images/app-icon.svg").readText()
        val shapes = shapesIn(svg, Regex("""fill="#(\w{6})" d="([^"]+)""""))
        val background = Regex("""<rect [^>]*fill="#(\w{6})"""").find(svg)?.groupValues?.get(1)

        val drawables = "androidApp/src/main/res/drawable"
        val foreground = Repo.file("$drawables/ic_launcher_foreground.xml").readText()
        val androidShapes = shapesIn(foreground, Regex("""fillColor="#(\w{6})"[^>]*?pathData="([^"]+)""""))
        val androidBackground = Repo.file("$drawables/ic_launcher_background.xml").readText()

        val violations = buildList {
            if (shapes.isEmpty() || shapes != androidShapes) add("ic_launcher_foreground.xml differs from app-icon.svg")
            if ("\"#$background\"" !in androidBackground) add("ic_launcher_background.xml isn't #$background")
            (shapes.map { it.first } + background).distinct()
                .filterNot { "Color(0xFF$it)" in dark }
                .forEach { add("#$it isn't in DarkColors") }
            addAll(iosIconViolations(background, band = shapes.firstOrNull()?.first))
        }
        assertNoViolations("the same icon on Android and iOS", "docs/ios.md -> The app icon", violations)
    }

    /** The colour and the path of every shape, in drawing order. */
    private fun shapesIn(xml: String, shape: Regex): List<Pair<String, String>> =
        shape.findAll(xml).map { it.groupValues[1] to it.groupValues[2] }.toList()

    /** The iOS picture is rendered by hand, so look at its size, a spot of the background and a spot of the band. */
    private fun iosIconViolations(background: String?, band: String?): List<String> {
        val png = ImageIO.read(Repo.file("iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/AppIcon.png"))
        if (png.width != 1024 || png.height != 1024 || png.colorModel.hasAlpha()) {
            return listOf("AppIcon.png must be 1024 x 1024 without transparency")
        }
        val found = listOf(png.getRGB(0, 0), png.getRGB(512, 720)).map { "%06X".format(it and 0xFFFFFF) }
        val expected = listOf(background, band)
        return if (found ==
            expected
        ) {
            emptyList()
        } else {
            listOf("AppIcon.png has $found, app-icon.svg $expected: render it again")
        }
    }
}
