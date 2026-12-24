package emirkuljanin.one.ring.architecture

import org.junit.jupiter.api.Test

/**
 * Background sync on iOS is spread over three files that no compiler compares. A mismatch builds fine: iOS then never
 * runs the sync, or ends the app when it asks for one.
 */
class IosBackgroundSyncTest {
    @Test
    fun `the iOS app declares and starts its background sync`() {
        val kotlin = Repo.file("composeApp/src/iosMain/kotlin/emirkuljanin/one/ring/ui/IosBackgroundSync.kt").readText()
        val project = Repo.file("iosApp/project.yml").readText()
        val swift = Repo.file("iosApp/iosApp/iOSApp.swift").readText()
        val task = Regex("""const val SYNC_TASK = "([^"]+)"""").find(kotlin)?.groupValues?.get(1)

        val violations = buildList {
            if (project.list("BGTaskSchedulerPermittedIdentifiers") != listOf(task)) {
                add("BGTaskSchedulerPermittedIdentifiers in project.yml must be [$task], as in IosBackgroundSync.kt")
            }
            if (project.list("UIBackgroundModes") != listOf("fetch", "bluetooth-central")) {
                add("UIBackgroundModes in project.yml must be [fetch, bluetooth-central]")
            }
            val init = Regex("""init\(\) \{([^}]*)}""").find(swift)?.groupValues?.get(1).orEmpty()
            if ("IosBackgroundSyncKt.startBackgroundSync()" !in init) {
                add("iOSApp.swift must call startBackgroundSync() in init(): iOS accepts it only during the launch")
            }
        }
        assertNoViolations("iOS background sync is wired", "docs/product.md -> Background sync", violations)
    }

    private fun String.list(key: String): List<String>? =
        Regex("""(?m)^\s*$key: \[([^\]]*)]""").find(this)?.groupValues?.get(1)?.split(", ")
}
