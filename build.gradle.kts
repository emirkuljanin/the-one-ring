// Root build: declare every plugin once (apply false) so all modules share a single
// classloader and plugin version. Each module applies only the plugins it needs.
plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.atomicfu) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.gobley.cargo) apply false
    alias(libs.plugins.gobley.uniffi) apply false
}

// ── Module-graph guard (ADR 0003) ───────────────────────────────────────────────
// Fails the build at configuration time if a module depends on one it must not,
// for example :core on UI code, or production code on the test fakes in :core-testing.
// Kotlin-level rules live in :architecture-tests (Konsist).
val forbiddenModuleDependencies = mapOf(
    ":core" to setOf(":composeApp", ":androidApp", ":core-testing"),
    ":core-testing" to setOf(":composeApp", ":androidApp"),
    ":composeApp" to setOf(":androidApp"),
)
subprojects {
    afterEvaluate {
        configurations.forEach { configuration ->
            val isTestConfiguration = configuration.name.contains("test", ignoreCase = true)
            configuration.dependencies.withType(ProjectDependency::class.java).forEach { dependency ->
                val target = dependency.path
                if (target in forbiddenModuleDependencies[path].orEmpty() && !(target == ":core-testing" && isTestConfiguration)) {
                    throw GradleException(
                        "Architecture rule broken: $path must not depend on $target " +
                            "(configuration '${configuration.name}'). See docs/adr/0003-module-structure-and-layering.md.",
                    )
                }
                if (target == ":core-testing" && !isTestConfiguration && path != ":core-testing") {
                    throw GradleException(
                        "Architecture rule broken: $path uses :core-testing in '${configuration.name}'. " +
                            "Fakes are test-only; production code uses Unavailable* stubs. See docs/product.md -> Building ahead.",
                    )
                }
            }
        }
    }
}
