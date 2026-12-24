package emirkuljanin.one.ring.ui.testing

import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.platform.UnavailablePhoneNotifications
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.security.UnavailableKeyVault
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.ui.AppContainer
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import java.io.File
import java.nio.file.Files
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Shared setup for Robolectric UI and screenshot tests (testing skill → UI and screenshots).
 * - Tests use `@Config(sdk = [SCREENSHOT_SDK], qualifiers = PIXEL_7_PRO)` and native graphics,
 *   so golden images look like the owner's phone: a Pixel 7 Pro (1440 × 3120 px) on API 36.
 * - The goldens come from synthetic preview data or demo mode only, never real data.
 */
object UiTestSupport {
    /** The owner's phone runs API 36 (AGENTS.md → Environment). */
    const val SCREENSHOT_SDK = 36

    /** 411 × 891 dp at 560 dpi. */
    const val PIXEL_7_PRO = RobolectricDeviceQualifiers.Pixel7Pro

    /**
     * Allows tiny anti-aliasing differences between Windows and Linux renders. A real layout
     * change is far above 0.5 %, but a reworded sentence can stay below it: record the goldens again after every
     * text change.
     */
    val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f),
    )

    /** A fresh temp folder per container: tests never write outside the build machine's temp dir. */
    fun tempPaths(): AppPaths {
        val dir = Files.createTempDirectory("one-ring-ui-test").toFile()
        // deleteOnExit only removes empty folders: delete the whole tree when the test JVM exits.
        Runtime.getRuntime().addShutdownHook(Thread { dir.deleteRecursively() })
        val settings = File(dir, "settings").apply { mkdirs() }
        return AppPaths(dbPath = File(dir, "ring.db").path, settingsDir = settings.path, cacheDir = dir.path)
    }

    /** Always [FIXTURE_TODAY] 09:00 UTC. */
    @OptIn(ExperimentalTime::class)
    val clock = object : Clock {
        override fun now(): Instant = LocalDateTime(FIXTURE_TODAY, LocalTime(9, 0)).toInstant(TimeZone.UTC)
    }

    /** A demo-mode container pinned to [clock], so the whole app renders deterministically. */
    @OptIn(ExperimentalTime::class)
    fun demoContainer(
        paths: AppPaths = tempPaths(),
        realRingCore: RingCore = FakeRingCore(version = "ring-bridge 0.1.0"),
        clock: Clock = this.clock,
        keyVault: KeyVault = UnavailableKeyVault(),
        phoneNotifications: PhoneNotifications = UnavailablePhoneNotifications(),
    ): AppContainer = AppContainer(
        paths = paths,
        isDebug = true,
        demo = true,
        clock = clock,
        timeZone = TimeZone.UTC,
        // The real core is a fake: Robolectric must never load the native library.
        realRingCore = realRingCore,
        keyVault = keyVault,
        phoneNotifications = phoneNotifications,
    )
}
