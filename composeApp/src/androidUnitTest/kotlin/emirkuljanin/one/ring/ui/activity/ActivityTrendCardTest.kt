package emirkuljanin.one.ring.ui.activity

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The 14-day card on its own. It has the narrowest columns of all charts, because of its long axis labels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class ActivityTrendCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun thePickedDateIsClearOfItsFrameInTheLargestText() {
        val trend = (ActivityPreviewData.content as ActivityUiState.Content).trend
        compose.setContent { TestPage(fontScale = 2f) { TrendCard(trend, onSelect = {}) } }
        compose.onNodeWithContentDescription("Steps in the last 14 days", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
