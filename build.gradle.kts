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
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.detekt)
}

// ── Static analysis (ADR 0008) ─────────────────────────────────────────────────
// spotlessCheck: ktlint formatting for every Kotlin source and build script. `spotlessApply` fixes it.
// detekt: code smells and complexity, using config/detekt/detekt.yml on top of the defaults.
// Both run in CI's "static" job and in the pre-push QA (pre-push-qa skill).
spotless {
    // .claude/worktrees: other sessions' checkouts inside this folder. Each is checked by its own build, and
    // spotlessApply here must never rewrite them. The patterns are relative, so this holds inside a worktree too.
    kotlin {
        target("**/*.kt")
        targetExclude(
            "**/build/**",
            "**/.gradle/**",
            "**/.kotlin/**",
            "rust/target/**",
            "iosApp/**",
            ".claude/worktrees/**",
        )
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build/**", "**/.gradle/**", "rust/target/**", ".claude/worktrees/**")
        ktlint(libs.versions.ktlint.get())
    }
}

detekt {
    source.setFrom(
        fileTree(rootDir) {
            include("**/src/**/*.kt")
            exclude("**/build/**", "rust/target/**", "iosApp/**", ".claude/worktrees/**")
        },
    )
    config.setFrom(files("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    parallel = true
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    jvmTarget = libs.versions.jvmTarget.get()
    reports {
        html.required.set(true)
        sarif.required.set(true)
        xml.required.set(false)
        txt.required.set(false)
        md.required.set(true)
    }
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
                if (target in forbiddenModuleDependencies[path].orEmpty() &&
                    !(target == ":core-testing" && isTestConfiguration)
                ) {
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
