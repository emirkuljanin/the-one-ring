package emirkuljanin.one.ring.architecture

import com.lemonappdev.konsist.api.declaration.KoParameterDeclaration
import com.lemonappdev.konsist.api.declaration.KoPropertyDeclaration
import org.junit.jupiter.api.Test

/** ADR 0003 layering: who may import what. */
class LayeringTest {
    private val bindings = "emirkuljanin.one.ring.core.ffi.bindings"
    private val ffi = "emirkuljanin.one.ring.core.ffi"

    @Test
    fun `generated bindings are imported only inside core ffi`() {
        val violations = Repo.scope.files
            .filter { file -> file.imports.any { it.name.startsWith(bindings) } }
            .filterNot { it.packagee?.name?.startsWith(ffi) == true }
            .map { "${it.relativePath} imports $bindings" }
        assertNoViolations("binding types never leave core/.../ffi", "AGENTS.md -> Layering; docs/adr/0003", violations)
    }

    @Test
    fun `only AppContainer and core reach into core ffi`() {
        val violations = Repo.production
            .filterNot { it.unixPath.contains("/core/src/") }
            .filterNot { it.name == "AppContainer" }
            .filter { file -> file.imports.any { it.name.startsWith(ffi) } }
            .map { "${it.relativePath} imports $ffi (only AppContainer may wire RustRingCore)" }
        assertNoViolations(
            "UI and app code depend on RingCore, not its implementation",
            "architecture skill -> Wiring",
            violations,
        )
    }

    @Test
    fun `common code is platform free`() {
        val forbidden = listOf("android.", "androidx.activity", "java.", "javax.", "platform.", "kotlinx.cinterop")
        val violations = Repo.scope.files
            .filter { it.isCommonMain }
            .flatMap { file ->
                file.imports.map { it.name }.filter { name -> forbidden.any(name::startsWith) }
                    .map { "${file.relativePath} imports $it" }
            }
        assertNoViolations(
            "commonMain uses no platform APIs (put them behind a seam)",
            "kmp-conventions skill -> Source sets",
            violations,
        )
    }

    @Test
    fun `shared UI never touches data DTOs or the Rust core`() {
        val violations = Repo.production
            .filter { it.unixPath.contains("/composeApp/src/") && it.name != "AppContainer" }
            .flatMap { file ->
                file.imports.map { it.name }
                    .filter { it.startsWith("emirkuljanin.one.ring.core.data.dto") || it.startsWith(ffi) }
                    .map { "${file.relativePath} imports $it" }
            }
        assertNoViolations(
            "ViewModels and screens use domain models and RingCore only",
            "compose-ui skill -> Screen pattern",
            violations,
        )
    }

    @Test
    fun `every ring link goes through RingConnector`() {
        // By type: code that can't hold a RingTransport can't connect around the app-wide link gate,
        // however the call is spelled. Only the connector and the two wiring points may hold one.
        val holders = setOf("RingConnector", "AppContainer", "OneRingApplication")
        fun KoParameterDeclaration.isTransport() = type.name.removeSuffix("?") == "RingTransport"
        fun KoPropertyDeclaration.isTransport() = type?.name?.removeSuffix("?") == "RingTransport"
        val byType = Repo.production.flatMap { file ->
            val classes = file.classes(includeNested = true).filterNot { it.name in holders }.flatMap { cls ->
                val held = cls.primaryConstructor?.parameters.orEmpty().any { it.isTransport() } ||
                    cls.properties(includeNested = false).any { it.isTransport() } ||
                    cls.functions(includeNested = false).any { fn -> fn.parameters.any { it.isTransport() } }
                if (held) listOf("${file.relativePath}: ${cls.name} holds a RingTransport") else emptyList()
            }
            val topLevel = file.functions().filter { fn -> fn.parameters.any { it.isTransport() } }
                .map { "${file.relativePath}: ${it.name}() takes a RingTransport" }
            classes + topLevel
        }
        // Backstop for a transport built on the spot: no connect( call outside the connector. The
        // platform transports (core/src/{androidMain,iosMain}/.../ble) talk to the OS and are exempt.
        val platformBle = Regex("""/core/src/(androidMain|iosMain)/.*/ble/""")
        val calls = Repo.production
            .filterNot { it.name == "RingConnector" || platformBle.containsMatchIn(it.unixPath) }
            .filter { file -> Regex("""\.connect\(""").containsMatchIn(file.text) }
            .map { "${it.relativePath} calls connect(...) directly: use RingConnector.withRing" }
        assertNoViolations(
            "one link to the ring at a time",
            "ble-transport skill -> One link at a time",
            byType + calls,
        )
    }

    @Test
    fun `production code never uses test fakes`() {
        val violations = Repo.production
            .filter { file -> file.imports.any { it.name.startsWith("emirkuljanin.one.ring.core.testing") } }
            .map { "${it.relativePath} imports :core-testing" }
        assertNoViolations(
            "fakes are test-only; production uses Unavailable* stubs",
            "docs/product.md -> Building ahead",
            violations,
        )
    }
}
