package emirkuljanin.one.ring.ui.testing

import com.github.takahirom.roborazzi.RoborazziOptions
import emirkuljanin.one.ring.core.demo.DemoRingCore
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.ui.AppContainer
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Shared setup for Robolectric UI and screenshot tests (testing skill → UI and screenshots).
 * - Tests use `@Config(sdk = [SCREENSHOT_SDK], qualifiers = Pixel 7 Pro)` and native graphics,
 *   so golden images look like the owner's phone.
 * - The goldens come from synthetic preview data or demo mode only, never real data.
 */
object UiTestSupport {
    const val SCREENSHOT_SDK = 35

    /**
     * Allows tiny anti-aliasing differences between Windows and Linux renders. A real layout
     * change is far above 0.5 %.
     */
    val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f),
    )

    /** A demo-mode container pinned to [FIXTURE_TODAY] 09:00 UTC, so the whole app renders deterministically. */
    @OptIn(ExperimentalTime::class)
    fun demoContainer(): AppContainer {
        val zone = TimeZone.UTC
        val clock = object : Clock {
            override fun now(): Instant = LocalDateTime(FIXTURE_TODAY, LocalTime(9, 0)).toInstant(zone)
        }
        return AppContainer(
            paths = AppPaths(dbPath = "/unused/ring.db", settingsDir = "/unused", cacheDir = "/unused"),
            isDebug = true,
            demo = true,
            clock = clock,
            timeZone = zone,
            ringCore = DemoRingCore(real = FakeRingCore(version = "ring-bridge 0.1.0"), clock = clock, timeZone = zone),
        )
    }
}
