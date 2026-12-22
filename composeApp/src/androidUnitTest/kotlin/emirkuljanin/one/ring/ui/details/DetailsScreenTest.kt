package emirkuljanin.one.ring.ui.details

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI behaviour and screenshots of the "Your details" form, from [DetailsPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class DetailsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private val actions = DetailsActions(
        onWeight = { done += "weight $it" },
        onBirthYear = { done += "year $it" },
        onSex = { done += "$it" },
        onSave = { done += "save" },
        onRemove = { done += "remove" },
    )

    private fun show(state: DetailsUiState, dark: Boolean = false, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            OneRingTheme(darkTheme = dark) { Surface { DetailsContent(state, actions) } }
        }
    }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun emptyFormTakesInputButCantBeSaved() {
        show(DetailsPreviewData.empty)
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Remove my details").assertDoesNotExist()
        compose.onNode(hasText("Weight in kg") and hasSetTextAction()).performTextInput("7")
        compose.onNode(hasText("Birth year") and hasSetTextAction()).performTextInput("1")
        compose.onNodeWithText("Female").performClick()

        // The state here never changes, so a field also reports its text being put back.
        assertEquals(listOf("weight 7", "year 1", "${Sex.Female}"), done.filterNot { it.endsWith(" ") })
    }

    @Test
    fun storedDetailsCanBeSavedOrRemoved() {
        show(DetailsPreviewData.stored)
        compose.onNodeWithText("Prefer not to say", substring = true).assertIsSelected()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.onNodeWithText("Remove my details").performClick()

        assertEquals(listOf("save", "remove"), done)
        capture()
    }

    @Test
    fun problemsAreShownAtTheirField() {
        show(DetailsPreviewData.problems, dark = true)
        compose.onNodeWithText("Between 30 and 250 kg", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Between 1916 and 2016", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Couldn't save your details: try again").assertIsDisplayed()
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(DetailsPreviewData.stored, fontScale = 2f)
        compose.onNodeWithText("Remove my details").performScrollTo().assertIsDisplayed()
        capture()
    }
}
