package emirkuljanin.one.ring.ui.text

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app in demo mode on a phone in Norwegian: every tab, with its formats, and nothing left in English. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = "nb-rNO-" + UiTestSupport.PIXEL_7_PRO)
class NorwegianTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** The English texts without placeholders that differ in Norwegian. */
    private val englishOnly = TranslationFile.english
        .filter { (key, text) -> "%" !in text && text != TranslationFile.norwegian[key] }
        .values.toSet()

    private fun open(tab: String?, until: String) {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        tab?.let { compose.onNode(hasText(it) and hasClickAction()).performClick() }
        compose.waitUntilAtLeastOneExists(
            hasText(until, substring = true) or hasContentDescription(until, substring = true),
            timeoutMillis = 10_000,
        )
    }

    private fun check() {
        assertEquals("still in English", emptyList<String>(), shownTexts().filter { it in englishOnly })
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    /** What is seen and what a screen reader says. */
    private fun shownTexts(): List<String> = compose
        .onAllNodes(isRoot().not())
        .fetchSemanticsNodes()
        .flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                listOfNotNull(
                    node.config.getOrNull(SemanticsProperties.StateDescription),
                    node.config.getOrNull(SemanticsActions.OnClick)?.label,
                )
        }

    @Test
    fun today() {
        open(tab = null, until = "I natt")
        check()
    }

    @Test
    fun sleep() {
        open("Søvn", until = "Forrige natt")
        check()
        compose.onNode(hasContentDescription("Forrige natt") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Natt til tor. 17. des."), timeoutMillis = 10_000)
    }

    @Test
    fun heart() {
        open("Hjerte", until = "10 med data")
        check()
    }

    @Test
    fun spo2() {
        open("SpO2", until = "SpO2 fra")
        check()
    }

    @Test
    fun activity() {
        open("Aktivitet", until = "Forrige dag")
        check()
    }

    @Test
    fun deviceAndDiagnostics() {
        open("Enhet", until = "for 3 t siden")
        check()
        compose.onNodeWithText("Diagnostikk").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Ingen synkronisering registrert"), timeoutMillis = 10_000)
        assertEquals(emptyList<String>(), shownTexts().filter { it in englishOnly })
    }
}
