package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The cards on Today open their tab, in the whole app in demo mode. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class TodayCardsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val lastNight = hasContentDescription("Last night: asleep", substring = true)

    @Before
    fun openToday() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.waitUntilAtLeastOneExists(lastNight, timeoutMillis = 10_000)
    }

    private fun tab(name: String) = compose.onNode(hasText(name) and isSelectable())

    private fun tapCard(card: SemanticsMatcher) =
        compose.onNode(card and hasClickAction() and !isSelectable()).performScrollTo().performClick()

    @Test
    fun everyCardOpensItsTab() {
        val cards = listOf(
            lastNight to "Sleep",
            hasText("Rest") to "Sleep",
            hasText("Recharge") to "Heart",
            hasText("Heart vs usual") to "Heart",
            hasText("Blood oxygen") to "Oxygen",
            hasText("Activity") to "Activity",
            hasText("Motion") to "Activity",
        )
        cards.forEach { (card, name) ->
            tapCard(card)
            tab(name).assertIsSelected()
            tab("Today").performClick()
            compose.waitUntilAtLeastOneExists(lastNight, timeoutMillis = 10_000)
        }
    }

    @Test
    fun motionOpensTheDayItIsAbout() {
        tapCard(hasText("Motion"))
        compose.waitUntilAtLeastOneExists(hasText("Thu 17 Dec"), timeoutMillis = 10_000)

        // The card about today forgets that day.
        tab("Today").performClick()
        tapCard(hasText("Activity"))
        compose.waitUntilAtLeastOneExists(hasContentDescription("Previous day"), timeoutMillis = 10_000)
        compose.onNodeWithText("Thu 17 Dec").assertDoesNotExist()
    }

    @Test
    fun aCardOpensItsOwnNightAndTheTabTheOneLeftThere() {
        tab("Sleep").performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Previous night"), timeoutMillis = 10_000)
        compose.onNode(hasContentDescription("Previous night") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Night to Thu 17 Dec"), timeoutMillis = 10_000)

        tab("Today").performClick()
        tab("Sleep").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Night to Thu 17 Dec"), timeoutMillis = 10_000)

        tab("Today").performClick()
        tapCard(lastNight)
        compose.waitUntilAtLeastOneExists(hasContentDescription("Previous night"), timeoutMillis = 10_000)
        compose.onNodeWithText("Night to Thu 17 Dec").assertDoesNotExist()
        compose.onNodeWithText("Last night").assertIsDisplayed()
    }
}
