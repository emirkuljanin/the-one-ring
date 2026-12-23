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
    )
    private val tier2Marker = "ring-safety: tier2-approved"
    private val enableMeasurementsFiles =
        setOf("RingCore", "RustRingCore", "DemoRingCore", "SwitchingRingCore", "MeasurementEnabler")
    private val measurementEnablerFiles =
        setOf("RingCore", "MeasurementEnabler", "MeasurementsViewModel", "AppContainer")
    private val destructiveKotlin = Regex("""\b(factoryReset|factory_reset|rdataClear|flightMode)\b""")
    private val pairWithNull = Regex("""\.pair\([^)]*\bnull\b""")
    private val bannedNames = Regex("""(?i)\b(readiness|sleep score|activity score)\b""")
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
    fun `only the confirmed path switches measurements on`() {
        val violations = Repo.production.flatMap { file ->
            buildList {
                if ("enableMeasurements(" in file.text && file.name !in enableMeasurementsFiles) {
                    add("${file.relativePath} calls RingCore.enableMeasurements: only DefaultMeasurementEnabler may")
                }
                if ("MeasurementEnabler" in file.text && file.name !in measurementEnablerFiles) {
                    add("${file.relativePath} uses MeasurementEnabler: only MeasurementsViewModel may, after a yes")
                }
            }
        }
        assertNoViolations("tier 2 never runs unattended", "docs/ring-safety.md; ring-safety skill", violations)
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
        val violations = Repo.production
            .filter { it.unixPath.contains("/composeApp/") || it.unixPath.contains("/androidApp/") }
            .flatMap { file -> bannedNames.findAll(file.text).map { "${file.relativePath}: \"${it.value}\"" }.toList() }
        assertNoViolations("our own names: Recharge, Rest, Motion", "docs/product.md -> Scores", violations)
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
}
