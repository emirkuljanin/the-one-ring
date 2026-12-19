rootProject.name = "the-one-ring"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

// The JDK Gradle runs on (21) is described in gradle/gradle-daemon-jvm.properties, which includes
// download URLs, so Gradle can provision it without any resolver plugin. To regenerate it:
// `./gradlew updateDaemonJvm --jvm-version=21` (temporarily add the foojay-resolver-convention plugin).
include(":core")
include(":core-testing")
include(":composeApp")
include(":androidApp")
include(":architecture-tests")
