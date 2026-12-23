package emirkuljanin.one.ring.ui.ring

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The "Ring and battery" card's states, from [RingStatusPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class RingStatusCardTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        vararg states: RingStatusUiState,
        dark: Boolean = false,
        fontScale: Float = 1f,
        onRetry: () -> Unit = {},
    ) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            OneRingTheme(darkTheme = dark) {
                Surface {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                        states.forEach { RingStatusCard(it, onRetry) }
                    }
                }
            }
        }
    }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun aFreshLevelShowsItsAgeAndHistory() {
        show(RingStatusPreviewData.content)
        compose.onNodeWithText("Battery · 06:00 · 3 h ago").assertIsDisplayed()
        compose.onNodeWithText("May be out of date").assertDoesNotExist()
        compose.onNodeWithText("…1234").assertIsDisplayed()
        compose.onNodeWithContentDescription(
            "Battery from Fri 4 Dec to Fri 18 Dec",
            substring = true,
        ).assertIsDisplayed()
        capture()
    }

    @Test
    fun anOldLevelIsMarkedInTheDarkToo() {
        show(RingStatusPreviewData.stale, dark = true)
        compose.onNodeWithText("May be out of date").assertIsDisplayed()
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(RingStatusPreviewData.stale, fontScale = 2f)
        capture()
    }

    @Test
    fun missingPartsSaySo() {
        var retries = 0
        show(
            RingStatusPreviewData.undated,
            RingStatusPreviewData.withoutBattery,
            RingStatusPreviewData.empty,
            RingStatusPreviewData.error,
            onRetry = { retries++ },
        )
        compose.onNodeWithText("Battery · Time unknown").assertIsDisplayed()
        compose.onNodeWithText("No battery level yet: sync again later").assertIsDisplayed()
        compose.onNodeWithText("No ring yet: pair yours below").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
        capture()
    }
}
