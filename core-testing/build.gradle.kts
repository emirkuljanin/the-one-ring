import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :core-testing holds the test doubles (fakes) and synthetic data builders for :core's
// interfaces. KMP has no "testFixtures" feature, and one module's commonTest can't see
// another's, so shared fakes live here and modules add it as a *test* dependency:
//   commonTest.dependencies { implementation(projects.coreTesting) }
// It must never be a main (production) dependency. See docs/adr/0003.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
}

val isMacHost = System.getProperty("os.name").startsWith("Mac")

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
        }
    }
    if (isMacHost) {
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            api(libs.kotlinx.coroutines.test)
        }
    }
}

android {
    namespace = "emirkuljanin.one.ring.core.testing"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }
}
