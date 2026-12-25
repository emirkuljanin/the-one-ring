package emirkuljanin.one.ring.ui.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.details.DetailsActions
import emirkuljanin.one.ring.ui.details.DetailsContent
import emirkuljanin.one.ring.ui.details.DetailsPreviewData
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateCard
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRatePreviewData
import emirkuljanin.one.ring.ui.key.KeyImportContent
import emirkuljanin.one.ring.ui.key.KeyImportUiState
import emirkuljanin.one.ring.ui.measurements.MeasurementsCard
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Status
import emirkuljanin.one.ring.ui.measurements.StepDataCard
import emirkuljanin.one.ring.ui.measurements.StepDataUiState
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.measured_both
import emirkuljanin.one.ring.ui.resources.measurements_last_enabled
import emirkuljanin.one.ring.ui.resources.measurements_last_turned_off
import emirkuljanin.one.ring.ui.resources.measurements_tried_enabling
import emirkuljanin.one.ring.ui.resources.measurements_tried_turning_off
import emirkuljanin.one.ring.ui.resources.step_data_tried_enabling
import emirkuljanin.one.ring.ui.resources.step_data_tried_turning_off
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Cards and forms in Norwegian that demo mode doesn't show: the ring's settings, the key warning, a saved weight. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = "nb-rNO-" + UiTestSupport.PIXEL_7_PRO)
class NorwegianCardsTest {
    @get:Rule val compose = createComposeRule()

    private fun check() {
        compose.assertNothingIsEnglish()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    /** The short month names end in a full stop, so a sentence can't end with a date. */
    @Test
    fun measurements() {
        val date = LocalDate(2026, 12, 23).shortLabel()
        val switches = listOf(
            Res.string.measurements_last_enabled,
            Res.string.measurements_last_turned_off,
            Res.string.measurements_tried_enabling,
            Res.string.measurements_tried_turning_off,
        )
        compose.setContent {
            TestPage {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    switches.forEach {
                        val status = Status.Known(on = null, off = uiText(Res.string.measured_both), uiText(it, date))
                        MeasurementsCard(MeasurementsUiState.Shown("…1234", status), onSwitch = {})
                    }
                }
            }
        }

        compose.onNodeWithText("Sist slått på ons. 23. des. fra denne telefonen.", substring = true).assertExists()
        assertEquals(emptyList<String>(), compose.shownTexts().filter { ".." in it })
        check()
    }

    @Test
    fun stepData() {
        val date = LocalDate(2026, 12, 25).shortLabel()
        val states = StepDataUiState.Status.entries.map { StepDataUiState.Shown("…1234", it) } + listOf(
            Res.string.step_data_tried_enabling,
            Res.string.step_data_tried_turning_off,
        ).map { StepDataUiState.Shown("…1234", StepDataUiState.Status.Off, lastSwitch = uiText(it, date)) }
        compose.setContent {
            TestPage {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    states.forEach { StepDataCard(it, onSwitch = {}) }
                }
            }
        }

        assertEquals(emptyList<String>(), compose.shownTexts().filter { ".." in it })
        check()
    }

    @Test
    fun liveHeartRate() {
        compose.setContent {
            TestPage {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LiveHeartRateCard(LiveHeartRatePreviewData.measuring, onMeasure = {}, onStop = {})
                    LiveHeartRateCard(LiveHeartRatePreviewData.notPutBack, onMeasure = {}, onStop = {})
                }
            }
        }
        check()
    }

    @Test
    fun replacingAKeyWarnsAsFirmlyAsInEnglish() {
        compose.setContent {
            TestPage {
                KeyImportContent(
                    KeyImportUiState.Form(askReplace = true),
                    blocksScreenshots = true,
                    onImport = { _, _ -> },
                    onDone = {},
                )
            }
        }

        compose.onNodeWithText("slettes den for godt", substring = true).assertExists()
        compose.onNodeWithText("sikkerhetskopier den først", substring = true).assertExists()
        check()
    }

    @Test
    fun englishInsideANorwegianSentenceIsFound() {
        assertTrue(isEnglish("Måler ikke av seg selv: daytime heart rate and blood oxygen."))
        assertFalse(isEnglish("Måler ikke av seg selv: puls på dagtid og oksygen i blodet."))
    }

    @Test
    fun aSavedWeightHasADecimalComma() {
        compose.setContent { TestPage { DetailsContent(DetailsPreviewData.stored, DetailsActions()) } }

        compose.onNode(hasText("Vekt i kg") and hasText("72,5")).assertExists()
        compose.assertNothingIsEnglish()
    }
}
