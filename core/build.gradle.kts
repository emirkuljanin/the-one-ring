import gobley.gradle.GobleyHost
import gobley.gradle.cargo.dsl.android
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :core is the only module that touches Rust. Gobley's cargo plugin builds
// rust/ring-bridge for every Kotlin target declared below, and its uniffi plugin
// generates the Kotlin bindings (package ...core.ffi.bindings) from the built library.
// Keeping this in one module means UI edits never re-run cargo. See docs/adr/0003.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.atomicfu) // the generated bindings use atomicfu
    alias(libs.plugins.gobley.cargo)
    alias(libs.plugins.gobley.uniffi)
}

cargo {
    packageDirectory = rootProject.layout.projectDirectory.dir("rust/ring-bridge")
}

uniffi {
    generateFromLibrary {
        packageName = "emirkuljanin.one.ring.core.ffi.bindings"
    }
}

// Workaround for gobley/gobley#207: on Windows, point cargo at the NDK's clang.exe
// with forward-slash paths. (Taken from Gobley's own examples.)
if (GobleyHost.Platform.Windows.isCurrent) {
    afterEvaluate {
        cargo {
            builds.android {
                val env = rustTarget.ndkEnvVariables(
                    sdkRoot = android.sdkDirectory,
                    apiLevel = android.defaultConfig.minSdk ?: 26,
                    ndkVersion = android.ndkVersion,
                    ndkRoot = android.ndkPath?.let(::File),
                ).toMutableMap()
                val names = arrayOf(
                    "ANDROID_HOME",
                    "ANDROID_NDK_HOME",
                    "ANDROID_NDK_ROOT",
                    "CC_${rustTarget.rustTriple}",
                    "CXX_${rustTarget.rustTriple}",
                    "AR_${rustTarget.rustTriple}",
                    "RANLIB_${rustTarget.rustTriple}",
                )
                for (name in names) {
                    var file = env[name]!! as File
                    if (name.startsWith("CC_")) file = file.parentFile!!.resolve("clang.exe")
                    if (name.startsWith("CXX_")) file = file.parentFile!!.resolve("clang++.exe")
                    env[name] = file.path.replace('\\', '/')
                }
                variants {
                    buildTaskProvider.configure { additionalEnvironment.putAll(env) }
                    checkTaskProvider.configure { additionalEnvironment.putAll(env) }
                }
            }
        }
    }
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
        }
    }

    // Apple targets need macOS (Xcode toolchain, Rust Apple targets). On Windows they
    // are not declared at all, so Gradle never tries to configure them. CI builds them.
    if (GobleyHost.Platform.MacOS.isCurrent) {
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            api(libs.kotlinx.datetime) // api: domain models expose LocalDate/Instant
            implementation(libs.kotlinx.io.core)
            implementation(libs.androidx.datastore.preferences.core) // PairedRingStore, SyncStatusStore
        }
        commonTest.dependencies {
            implementation(projects.coreTesting)
            implementation(libs.kotlin.test)
        }
        // androidUnitTest: JVM tests that need Android classes (Robolectric), e.g. AndroidKeyVault.
        androidUnitTest.dependencies {
            implementation(libs.junit4)
            implementation(libs.robolectric)
        }
    }
}

android {
    namespace = "emirkuljanin.one.ring.core"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    ndkVersion = libs.versions.android.ndk.get()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        // arm64: the Pixel 7 Pro. x86_64: the emulator (UI work with fake data).
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }
}
