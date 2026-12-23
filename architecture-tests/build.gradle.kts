import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :architecture-tests enforces AGENTS.md and the skills at build time.
// - Konsist parses every Kotlin source file in the repo, all KMP source sets included,
//   and checks the layering, naming, DTO, fake and safety rules.
// - Plain-text checks cover the Rust crate, the toolchain pins and the docs.
// - :androidApp's preBuild depends on this task, so a rule violation fails the build.
//   Tests run on the JVM only; this module ships nothing.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
    }
}

java {
    sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
}

dependencies {
    testImplementation(libs.konsist)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // Konsist reads files from disk at runtime, so declare them as inputs. That way the
    // task re-runs when any source or rule-relevant file changes, and is up to date otherwise.
    inputs.files(
        rootProject.fileTree(rootDir) {
            include(
                "**/*.kt",
                "**/*.kts",
                "**/*.rs",
                "**/*.toml",
                "docs/**/*.md",
                "AGENTS.md",
                "androidApp/src/main/res/**/*.xml",
                "docs/images/app-icon.svg",
                "iosApp/iosApp/Assets.xcassets/**",
                "iosApp/iosApp/*.lproj/**",
                "iosApp/project.yml",
                "composeApp/src/commonMain/composeResources/**",
            )
            exclude("**/build/**", "**/.gradle/**", "**/.kotlin/**", "rust/target/**", ".claude/worktrees/**")
        },
    ).withPropertyName("repoSources").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("repo.root", rootDir.absolutePath)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
    }
}
