package emirkuljanin.one.ring.architecture

import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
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
        // "Holds" covers constructor and function parameters, extension receivers, and properties,
        // by declared type or (when inferred) by initializer, wrappers like Lazy<...> included.
        val holders = setOf("RingConnector", "AppContainer", "OneRingApplication")
        val transport = Regex("""RingTransport\b""")
        fun KoParameterDeclaration.isTransport() = transport.containsMatchIn(type.text)
        fun KoPropertyDeclaration.isTransport() =
            transport.containsMatchIn(type?.text.orEmpty()) || transport.containsMatchIn(value.orEmpty())
        fun KoFunctionDeclaration.isTransport() =
            parameters.any { it.isTransport() } || transport.containsMatchIn(receiverType?.text.orEmpty())
        val byType = Repo.production.flatMap { file ->
            val classes = file.classes(includeNested = true).filterNot { it.name in holders }
                .filter { cls ->
                    cls.primaryConstructor?.parameters.orEmpty().any { it.isTransport() } ||
                        cls.properties(includeNested = false).any { it.isTransport() } ||
                        cls.functions(includeNested = false).any { it.isTransport() }
                }
                .map { "${file.relativePath}: ${it.name} holds a RingTransport" }
            val objects = file.objects(includeNested = true)
                .filter { obj ->
                    obj.properties(includeNested = false).any { it.isTransport() } ||
                        obj.functions(includeNested = false).any { it.isTransport() }
                }
                .map { "${file.relativePath}: object ${it.name} holds a RingTransport" }
            val topLevel = file.functions(includeNested = false).filter { it.isTransport() }
                .map { "${file.relativePath}: ${it.name}() takes a RingTransport" } +
                file.properties(includeNested = false).filter { it.isTransport() }
                    .map { "${file.relativePath}: top-level ${it.name} holds a RingTransport" }
            classes + objects + topLevel
        }
        // Backstop for a transport reached some other way: no connect( call (with or without a
        // receiver) or ::connect reference outside the connector and the platform transports.
        val transports = setOf("RingConnector", "AndroidRingTransport", "GattLink", "IosRingTransport")
        val connectCall = Regex("""(?<!fun )\bconnect\(|::connect\b""")
        val calls = Repo.production
            .filterNot { it.name in transports }
            .filter { file -> connectCall.containsMatchIn(file.text) }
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
