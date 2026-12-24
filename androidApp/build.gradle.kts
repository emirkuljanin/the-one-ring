import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The Android application shell: MainActivity, manifest, permissions, packaging.
// Keeping it separate from the KMP modules is what AGP 9 / Kotlin 2.5 expect, so
// that later migration stays mechanical. See docs/adr/0003.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "emirkuljanin.one.ring.android"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "emirkuljanin.one.ring"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Match the ABIs :core builds Rust for. This also drops JNA's unused 32-bit/MIPS libs.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.DEBUG feeds AppContainer.isDebug
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal sideloaded app: sign release builds with the debug key for now.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true // the notification tests read the channel name and the icon
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    // Android Lint across the app and its library modules (ADR 0008). Errors fail the build;
    // warnings are reported to the QA agents.
    lint {
        checkDependencies = true
        abortOnError = true
        warningsAsErrors = false
        sarifReport = true
        htmlReport = true
        xmlReport = false
        // Versions are pinned on purpose (ADR 0002); the toolchain-upgrade skill handles bumps.
        disable += setOf("NewerVersionAvailable", "GradleDependency", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
    }
}

// Architecture and safety rules (AGENTS.md) are part of every build: a violation fails assemble.
tasks.named("preBuild") { dependsOn(":architecture-tests:test") }

dependencies {
    testImplementation(libs.junit4) // JVM tests (src/test)
    testImplementation(libs.robolectric) // for the permission seam's stored flags
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
    testImplementation(projects.coreTesting)
    implementation(projects.composeApp)
    implementation(projects.core) // to construct core's androidMain implementations (transport, KeyVault, stores)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime) // background sync (RingSyncWorker) and reminders (ReminderWorker)
}
