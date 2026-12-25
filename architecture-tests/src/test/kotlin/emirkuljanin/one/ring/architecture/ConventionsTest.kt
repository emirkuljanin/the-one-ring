package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test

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
                    // The name alone: a wildcard import never spells out where NSLog comes from.
                    for (phoneLog in listOf("""\bandroid\.util\.Log\b""", """\bNSLogv?\b""")) {
                        Regex(phoneLog).find(file.text)?.let { add("${file.relativePath} uses ${it.value}") }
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
        val names = "Black|DarkGray|Gray|LightGray|White|Red|Green|Blue|Yellow|Cyan|Magenta"
        val written = Regex("""\bColor(\(\s*(\w+\s*=\s*)?[\d.]+\w*|\.(Companion\.)?(hsl|hsv|oklab|$names)\b)""")
        val violations = Repo.production
            .filterNot { it.unixPath.contains("/ui/theme/") }
            .flatMap { file -> written.findAll(file.text).map { "${file.relativePath}: ${it.value}" } }
            // Only a stencil: Icon draws it in the theme's colour.
            .filterNot { it.endsWith("/ui/shell/TabIcons.kt: Color.Black") }
        assertNoViolations("take colours from the theme", "compose-ui skill -> Theme", violations)
    }

    @Test
    fun `every scrolling screen ends above the glass tab bar`() {
        fun String.count(call: String) = split(call).size - 1
        val lazy = Regex("""\bLazy(Column|VerticalGrid|VerticalStaggeredGrid)\b""")
        val violations = Repo.production.filter { it.unixPath.contains("/one/ring/ui/") }.flatMap { file ->
            val scrolling = file.text.count(".verticalScroll(")
            val clear = file.text.count(".clearOfTabBar()") - file.text.count("fun Modifier.clearOfTabBar()")
            listOfNotNull(
                "${file.relativePath}: $scrolling scrolling, $clear with clearOfTabBar()".takeIf { scrolling != clear },
                lazy.find(file.text)?.let {
                    "${file.relativePath}: ${it.value} needs the room in its contentPadding: add that first"
                },
            )
        }
        assertNoViolations(
            "the last card can be scrolled out from under the bar",
            "compose-ui skill -> App shell",
            violations,
        )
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
        val violations = listOf("Palette.kt has $inTheme, colors.xml $inWindow").filter { inTheme != inWindow }
        assertNoViolations("opening the app doesn't flash", "compose-ui skill -> Theme", violations)
    }
}
