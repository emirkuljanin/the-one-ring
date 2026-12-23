import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :composeApp holds the shared UI (Compose Multiplatform), ViewModels and app wiring.
// It's a library: Android consumes it from :androidApp, and iOS consumes it as the
// `ComposeApp` framework (built only on macOS). See docs/adr/0003.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization) // type-safe navigation routes (@Serializable)
    alias(libs.plugins.roborazzi) // screenshot tests (ADR 0008)
}

val isMacHost = System.getProperty("os.name").startsWith("Mac")

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
        }
    }

    if (isMacHost) {
        listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
            target.binaries.framework {
                baseName = "ComposeApp"
                isStatic = true
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core) // api: AppContainer exposes core types (AppPaths, RingCore) to the platform entry points
            api(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.components.resources) // the translation files
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.navigation.compose)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(projects.coreTesting)
            implementation(libs.kotlin.test)
        }
        // UI and screenshot tests: Compose on Robolectric, in the JVM (testing skill).
        androidUnitTest.dependencies {
            implementation(libs.junit4)
            implementation(libs.robolectric)
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.roborazzi)
            implementation(libs.roborazzi.compose)
            implementation(libs.roborazzi.junit.rule)
        }
    }
}

android {
    namespace = "emirkuljanin.one.ring.ui"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true // Robolectric needs merged resources for Compose
    }
}

// Every text a user can see is in src/commonMain/composeResources/values*/strings.xml (ADR 0010).
// Gradle generates `Res.string.<name>` from the English file.
compose.resources {
    packageOfResClass = "emirkuljanin.one.ring.ui.resources"
    generateResClass = always
}

// Golden images live next to the tests and are committed. They come from synthetic preview data only.
// Record: ./gradlew :composeApp:recordRoborazziDebug   Verify (CI): ./gradlew :composeApp:verifyRoborazziDebug
roborazzi {
    outputDir.set(file("src/androidUnitTest/screenshots"))
}

dependencies {
    // Compose UI tests on Robolectric need a host ComponentActivity in the debug manifest.
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
