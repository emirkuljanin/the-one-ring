package emirkuljanin.one.ring.ui.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class ExportCardTest {
    @get:Rule val compose = createComposeRule()

    private val saved = ExportUiState(isAvailable = true, result = "Saved (2.3 MB)".asUiText())
    private val failed = ExportUiState(
        isAvailable = true,
        result = "Export failed: the file couldn't be written. Check the free space or pick another place".asUiText(),
        resultIsError = true,
    )
    private val nothingYet = ExportUiState(hint = "Sync first: there's nothing to export yet".asUiText())

    private fun showAll(dark: Boolean, onExport: () -> Unit = {}) = compose.setContent {
        TestPage(dark = dark) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(saved, failed, nothingYet).forEach { ExportCard(it, onExport) }
            }
        }
    }

    @Test
    fun everyResultInLight() {
        showAll(dark = false)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun everyResultInDark() {
        showAll(dark = true)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aFailedExportCanBeTriedAgain() {
        var exports = 0
        compose.setContent { OneRingTheme(darkTheme = false) { ExportCard(failed) { exports++ } } }

        compose.onNodeWithText("Try again").assertIsEnabled().performClick()
        assertEquals(1, exports)
    }

    @Test
    fun theButtonWaitsForDataAndForTheRunningExport() {
        compose.mainClock.autoAdvance = false // the spinner never stops
        compose.setContent {
            OneRingTheme(darkTheme = false) { ExportCard(ExportUiState(isAvailable = true, isExporting = true)) {} }
        }
        compose.onNodeWithText("Export data").assertIsNotEnabled()
    }
}
