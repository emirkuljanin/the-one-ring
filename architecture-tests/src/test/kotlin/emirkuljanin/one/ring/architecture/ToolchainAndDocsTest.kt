package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test

/**
 * Locks the pinned toolchain (ADR 0002) and keeps the docs that agents rely on in step with
 * the code. Changing a pin means editing this file too: that's deliberate. It forces the
 * `toolchain-upgrade` skill and the owner's OK.
 */
class ToolchainAndDocsTest {
    private val catalog by lazy { Repo.file("gradle/libs.versions.toml").readText() }

    private fun pin(key: String): String? =
        Regex("""(?m)^${Regex.escape(key)}\s*=\s*"([^"]+)"""").find(catalog)?.groupValues?.get(1)

    @Test
    fun `pinned toolchain matches ADR 0002`() {
        val expected = mapOf(
            "kotlin" to "2.4.21",
            "agp" to "8.13.2",
            "gobley" to "0.3.7",
            "compose-multiplatform" to "1.11.1",
            "android-ndk" to "28.2.13676358",
            "android-compileSdk" to "36",
            "android-minSdk" to "26",
        )
        val violations = expected.mapNotNull { (key, value) ->
            pin(key).takeIf { it != value }?.let { "libs.versions.toml $key = $it, expected $value" }
        }.toMutableList()
        val rustToolchain = Repo.file("rust/rust-toolchain.toml").readText()
        if (!rustToolchain.contains("channel = \"1.99.1\"")) {
            violations +=
                "rust-toolchain.toml channel isn't 1.99.1 (gobley#298)"
        }
        val bridge = Repo.file("rust/ring-bridge/Cargo.toml").readText()
        if (!bridge.contains("version = \"=0.29.4\"")) {
            violations +=
                "ring-bridge uniffi isn't pinned to =0.29.4 (Gobley 0.3.7 bindgen)"
        }
        val workspace = Repo.file("rust/Cargo.toml").readText()
        if (Regex("""(?m)^\s*strip\s*=\s*true""").containsMatchIn(workspace)) {
            violations +=
                "rust/Cargo.toml has strip = true (erases UniFFI metadata)"
        }
        val gradle = Repo.file("gradle/wrapper/gradle-wrapper.properties").readText()
        if (!gradle.contains("gradle-8.14.9-bin.zip")) violations += "Gradle wrapper isn't 8.14.9"
        assertNoViolations(
            "pinned toolchain changed outside the toolchain-upgrade process",
            "docs/adr/0002; toolchain-upgrade skill",
            violations,
        )
    }

    @Test
    fun `every DTO is documented in data-model`() {
        val doc = Repo.file("docs/data-model.md").readText()
        val violations = Repo.production
            .flatMap { it.classes(includeNested = false) }
            .filter { it.packagee?.name?.startsWith("emirkuljanin.one.ring.core.data.dto") == true }
            .filterNot { doc.contains(it.name) }
            .map { "${it.name} isn't mentioned in docs/data-model.md" }
        assertNoViolations("DTOs and the fields they use are documented", "docs/data-model.md", violations)
    }

    @Test
    fun `every ADR is listed in the ADR index`() {
        val index = Repo.file("docs/adr/README.md").readText()
        val violations = Repo.file("docs/adr").listFiles().orEmpty()
            .map { it.name }
            .filter { Regex("""^\d{4}-.+\.md$""").matches(it) && !it.startsWith("0000") }
            .filterNot { index.contains(it) }
            .map { "docs/adr/$it is missing from docs/adr/README.md" }
        assertNoViolations("ADR index is complete", "docs/adr/README.md", violations)
    }
}
