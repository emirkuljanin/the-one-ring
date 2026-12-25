package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test

/**
 * Non-negotiables that a compiler can't catch: ring safety (docs/ring-safety.md), key
 * handling (ring-safety skill) and branding (docs/product.md -> Scores).
 */
class SafetyTest {
    /** Tier 3: never. */
    private val tier3 = listOf(
        "factory_reset",
        "FACTORY_RESET",
        "0x1a, 0x00",
        "rdata_clear",
        "flight_mode",
        "dfu_",
        "firmware_update",
        "soft_reset",
    )

    /** Tier 2: only on a line marked `ring-safety: tier2-approved <date>`. */
    private val tier2 = listOf(
        "set_feature_mode",
        "set_feature_subscription",
        "set_feature_parameters",
        "set_capture_modes",
        "exercise_start",
        "rdata_configure",
        "live_heart_rate",
    )
    private val tier2Marker = "ring-safety: tier2-approved"

    /**
     * Where each step to the two tier 2 switches may be named, as code, method reference or property. Each step hides
     * the one before: core call -> its switcher -> the ViewModel -> the card's confirm dialog.
     */
    private val switchSteps: Map<Regex, Set<String>> = mapOf(
        Regex("""\bsetMeasurements\b""") to setOf(
            "$CORE/RingCore.kt",
            "$CORE/ffi/RustRingCore.kt",
            "$CORE/demo/DemoRingCore.kt",
            "$CORE/demo/SwitchingRingCore.kt",
            "$CORE/data/MeasurementSwitcher.kt",
        ),
        Regex("""\b\w*[mM]easurementSwitcher\b""") to setOf(
            "$CORE/RingCore.kt",
            "$CORE/data/MeasurementSwitcher.kt",
            "$UI/AppContainer.kt",
            "$UI/shell/AppShell.kt",
            "$UI/measurements/MeasurementsViewModel.kt",
        ),
        Regex("""\bswitchMeasurements\b""") to setOf(
            "$UI/measurements/MeasurementsViewModel.kt",
            "$UI/device/DeviceScreen.kt",
        ),
        Regex("""\bonSwitchMeasurements\b""") to setOf("$UI/device/DeviceScreen.kt"),
        Regex("""\bsetStepData\b""") to setOf(
            "$CORE/RingCore.kt",
            "$CORE/ffi/RustRingCore.kt",
            "$CORE/demo/DemoRingCore.kt",
            "$CORE/demo/SwitchingRingCore.kt",
            "$CORE/data/StepDataSwitcher.kt",
        ),
        Regex("""\b\w*[sS]tepDataSwitcher\b""") to setOf(
            "$CORE/RingCore.kt",
            "$CORE/data/StepDataSwitcher.kt",
            "$UI/AppContainer.kt",
            "$UI/shell/AppShell.kt",
            "$UI/measurements/StepDataViewModel.kt",
        ),
        Regex("""\bswitchStepData\b""") to setOf(
            "$UI/measurements/StepDataViewModel.kt",
            "$UI/device/DeviceScreen.kt",
        ),
        Regex("""\bonSwitchStepData\b""") to setOf("$UI/device/DeviceScreen.kt"),
    )

    /** The same for the live measurement: core call -> LiveHeartRateMeter -> the ViewModel -> the card's dialog. */
    private val liveSteps: Map<Regex, Set<String>> = mapOf(
        Regex("""\bmeasureLive\b""") to setOf(
            "$CORE/RingCore.kt",
            "$CORE/RingSessionTypes.kt",
            "$CORE/ffi/RustRingCore.kt",
            "$CORE/demo/DemoRingCore.kt",
            "$CORE/demo/SwitchingRingCore.kt",
            "$CORE/data/LiveHeartRateMeter.kt",
        ),
        Regex("""\b\w*[lL]iveHeartRateMeter\b""") to setOf(
            "$CORE/RingCore.kt",
            "$CORE/data/LiveHeartRateMeter.kt",
            "$UI/AppContainer.kt",
            "$UI/shell/AppShell.kt",
            "$UI/heart/live/LiveHeartRateViewModel.kt",
        ),
        Regex("""\bmeasureLiveHeartRate\b""") to setOf(
            "$UI/heart/live/LiveHeartRateViewModel.kt",
            "$UI/heart/live/LiveHeartRateCard.kt",
        ),
    )
    private val cardCallbacks = listOf(
        "onSwitchMeasurements = measurementsViewModel::switchMeasurements",
        "MeasurementsCard(measurements, actions.onSwitchMeasurements)",
        "val onSwitchMeasurements: (on: Boolean) -> Unit",
        "onSwitchStepData = stepDataViewModel::switchStepData",
        "StepDataCard(stepData, actions.onSwitchStepData)",
        "val onSwitchStepData: (on: Boolean) -> Unit",
    )
    private val destructiveKotlin = Regex("""\b(factoryReset|factory_reset|rdataClear|flightMode)\b""")
    private val pairWithNull = Regex("""\.pair\([^)]*\bnull\b""")
    private val bannedNames = Regex(
        """(?iu)\b(readiness|sleep score|activity score|beredskap\w*|søvnpoeng\w*|aktivitetspoeng\w*)\b""",
    )
    private val hexKey = Regex("""\b[0-9a-fA-F]{32}\b""")
    private val allowedKeys = setOf("0123456789abcdef0123456789abcdef", "00000000000000000000000000000000")

    @Test
    fun `rust bridge exports no tier 3 command and no unapproved tier 2 command`() {
        val violations = Repo.rustSources().flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                val code = line.substringBefore("//")
                val where = "rust/ring-bridge/src/${file.name}:${i + 1}"
                when {
                    tier3.any { it in code } ->
                        "$where uses a tier 3 command: never allowed without a new ADR and the owner's go-ahead"

                    tier2.any { it in code } && tier2Marker !in line ->
                        "$where uses a tier 2 command without a `// $tier2Marker <date>` marker (owner approval)"

                    else -> null
                }
            }
        }
        assertNoViolations("ring command tiers", "docs/ring-safety.md; ring-safety skill", violations)
    }

    @Test
    fun `kotlin never calls a destructive ring command`() {
        val violations = Repo.production
            .filter { file -> destructiveKotlin.containsMatchIn(file.text) }
            .map { "${it.relativePath} references a destructive ring command" }
        assertNoViolations("no tier 3 commands in app code", "docs/ring-safety.md", violations)
    }

    /** Tier 2 runs only after the user confirmed, so nothing that syncs or starts by itself may reach it. */
    @Test
    fun `only the confirmed paths switch the ring's settings or measure live`() {
        val named = (switchSteps + liveSteps).flatMap { (name, files) ->
            Repo.production
                .filter { it.relativePath !in files }
                .mapNotNull { file -> name.find(file.text)?.let { "${file.relativePath} uses ${it.value}" } }
        }
        val screen = Repo.file("$UI/device/DeviceScreen.kt").readLines()
        val elsewhere = screen
            .filter { line -> listOf("witchMeasurements", "witchStepData").any { it in line } }
            .filter { line -> cardCallbacks.none { it in line } }
            .map { "DeviceScreen.kt may only hand a switch to its card, not: ${it.trim()}" }
        // In the live card, only the confirm button calls it. Everything else hands it on.
        val live = Repo.file("$UI/heart/live/LiveHeartRateCard.kt").readText()
        val liveCalls = listOf("onMeasure()", "measureLiveHeartRate").mapNotNull { call ->
            val count = live.split(call).size - 1
            "LiveHeartRateCard.kt names $call $count times, not once".takeIf { count != 1 }
        }
        val confirms = Regex("""confirmButton = \{\s*TextButton\(\s*onClick = \{\s*isAsking = false\s*onMeasure\(\)""")
        val unconfirmed = listOf("LiveHeartRateCard.kt: onMeasure() must be in the dialog's confirm button")
            .filterNot { confirms.containsMatchIn(live) }
        assertNoViolations(
            "tier 2 never runs unattended: only the card's confirm dialog may start it",
            "docs/ring-safety.md; ring-safety skill",
            named + elsewhere + liveCalls + unconfirmed,
        )
    }

    /** The last step of [switchSteps]: a card's button only opens the dialog, and the dialog's button switches. */
    @Test
    fun `only the confirm button of a switch card changes the ring`() {
        val confirmed = mapOf(
            "MeasurementsCard.kt" to Regex(
                """ConfirmSwitch\([^{]*\{ asking = null \}\) \{\s*asking = null\s*onSwitch\(on\)""",
            ),
            "StepDataCard.kt" to Regex("""onConfirm = \{\s*asking = null\s*onSwitch\(asked\)"""),
            "SwitchDialog.kt" to Regex("""confirmButton = \{\s*TextButton\(onClick = onConfirm\)"""),
        )
        // How often each file names the callback, KDoc included. Handing it to anything else, such as a toggle,
        // changes the count.
        val names = listOf(
            Triple("MeasurementsCard.kt", "onSwitch", 5),
            Triple("MeasurementsCard.kt", "onConfirm", 3),
            Triple("StepDataCard.kt", "onSwitch", 5),
            Triple("SwitchDialog.kt", "onConfirm", 2),
        )
        fun text(name: String) = Repo.file("$UI/measurements/$name").readText()
        val elsewhere = names.mapNotNull { (name, callback, expected) ->
            val count = Regex("\\b$callback\\b").findAll(text(name)).count()
            "$name names $callback $count times, not $expected: only the confirm button may use it"
                .takeIf { count != expected }
        }
        val unconfirmed = confirmed.filterNot { (name, confirm) -> confirm.containsMatchIn(text(name)) }
            .map { (name, _) -> "$name: the switch must be in the dialog's confirm button" }
        assertNoViolations(
            "tier 2 never runs unconfirmed: only the dialog's confirm button may switch a ring setting",
            "docs/ring-safety.md; ring-safety skill",
            elsewhere + unconfirmed,
        )
    }

    @Test
    fun `pairing always passes the stored key`() {
        val violations = Repo.production
            .filter { file -> pairWithNull.containsMatchIn(file.text) }
            .map { "${it.relativePath} calls pair(..., null): mint -> KeyVault.store -> pair(existingKey = key)" }
        assertNoViolations("store-first pairing", "ring-safety skill -> Key lifecycle", violations)
    }

    @Test
    fun `classes holding a key redact it in toString`() {
        fun String.isKey() = contains("keyHex", ignoreCase = true)
        val violations = Repo.production.flatMap { it.classes(includeNested = true) }
            .filter { cls ->
                cls.primaryConstructor?.parameters.orEmpty().any { it.name.isKey() } ||
                    cls.properties(includeNested = false).any { it.name.isKey() }
            }
            .filterNot { cls ->
                cls.functions(includeNested = false).any { it.name == "toString" && it.hasOverrideModifier }
            }
            .map { "${it.name} holds a key but doesn't override toString()" }
        assertNoViolations("the auth key never prints", "ring-safety skill -> Key lifecycle", violations)
    }

    @Test
    fun `no Oura score names in the app`() {
        val code = Repo.production
            .filter { it.unixPath.contains("/composeApp/") || it.unixPath.contains("/androidApp/") }
            .map { it.relativePath to it.text }
        val texts = Repo.file("composeApp/src/commonMain/composeResources").walkTopDown().filter {
            it.extension == "xml"
        }
            .map { it.relativeTo(Repo.root).path to it.readText() }
        val violations = (code + texts)
            .flatMap { (path, text) -> bannedNames.findAll(text).map { "$path: \"${it.value}\"" }.toList() }
        assertNoViolations(
            "our own names, in every language: Recharge, Rest, Motion",
            "docs/product.md -> Scores",
            violations,
        )
    }

    @Test
    fun `only synthetic test keys appear in code`() {
        val kotlin = Repo.scope.files.flatMap { f ->
            hexKey.findAll(f.text).map { f.relativePath to it.value }.toList()
        }
        val rust = Repo.rustSources().flatMap { f ->
            hexKey.findAll(f.readText()).map { "rust/ring-bridge/src/${f.name}" to it.value }.toList()
        }
        val violations = (kotlin + rust)
            .filterNot { (_, value) -> value.lowercase() in allowedKeys }
            .map { (path, value) -> "$path contains a 32-hex value ${value.take(4)}...: real keys never go in code" }
        assertNoViolations("no real auth keys in the repo", "secrets-and-privacy skill -> Repo hygiene", violations)
    }

    private companion object {
        const val CORE = "core/src/commonMain/kotlin/emirkuljanin/one/ring/core"
        const val UI = "composeApp/src/commonMain/kotlin/emirkuljanin/one/ring/ui"
    }
}
