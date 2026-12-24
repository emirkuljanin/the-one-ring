package emirkuljanin.one.ring.ui.device

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.ring.RingStatusPreviewData
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Sync card's states: syncing (button disabled, live stage) and a failed run (error + retry). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class DeviceScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(card: SyncCard, onSyncNow: () -> Unit = {}) =
        show(DeviceUiState(isDemo = false, sync = card), DeviceActions(onSyncNow = onSyncNow))

    private fun show(state: DeviceUiState, actions: DeviceActions, dark: Boolean = false) {
        // The spinners are indeterminate animations: freeze the clock so the golden is stable.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            TestPage(dark = dark) {
                DeviceContent(state, actions, ringStatus = RingStatusPreviewData.content)
            }
        }
        compose.mainClock.advanceTimeBy(FRAME_MS)
    }

    @Test
    fun syncingShowsTheStageAndDisablesTheButton() {
        show(
            SyncCard(
                isSyncing = true,
                progress = "Downloading · events: 120".asUiText(),
                lastSync = "06:00 · 3 h ago".asUiText(),
                result = null,
                resultIsError = false,
            ),
        )

        compose.onNodeWithText("Downloading · events: 120").assertIsDisplayed()
        compose.onNodeWithText("Sync now").assertIsNotEnabled()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aKeyWithoutABackupIsPointedOutAndDemoWaitsForTheSync() {
        var backups = 0
        val switched = mutableListOf<Boolean>()
        val syncing =
            SyncCard(
                isSyncing = true,
                progress = "Connecting".asUiText(),
                lastSync = "Never".asUiText(),
                result = null,
                resultIsError = false,
            )
        var state by mutableStateOf(
            DeviceUiState(isDemo = false, sync = syncing, ring = RingCard(serialTail = "…1234", needsBackup = true)),
        )
        compose.setContent {
            TestPage {
                DeviceContent(
                    state,
                    DeviceActions(onDemoChange = { switched += it }),
                    DeviceNavigation(onBackUpKey = { backups++ }),
                    ringStatus = RingStatusPreviewData.withoutBattery,
                )
            }
        }

        compose.onNodeWithText("Linked to ring …1234").assertIsDisplayed()
        compose.onNodeWithText("Your new key isn't backed up yet").assertIsDisplayed()
        compose.onNodeWithText("Back up").performClick()
        assertEquals(1, backups)
        compose.onNodeWithText("Demo data").assertIsNotEnabled()

        state = state.copy(sync = syncing.copy(isSyncing = false, progress = null))
        compose.onNodeWithText("Demo data").performScrollTo().performClick()
        assertEquals(listOf(true), switched)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aFailedSyncShowsTheReasonAndCanBeRetried() {
        var syncs = 0
        show(
            SyncCard(
                isSyncing = false,
                progress = null,
                lastSync = "Never".asUiText(),
                result = "Bluetooth permission is needed to sync".asUiText(),
                resultIsError = true,
            ),
            onSyncNow = { syncs++ },
        )

        compose.onNodeWithText("Bluetooth permission is needed to sync").assertIsDisplayed()
        compose.onNodeWithText("Last sync: Never").assertIsDisplayed()
        compose.onNodeWithText("Sync now").assertIsEnabled().performClick()
        assertEquals(1, syncs)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aBusyTapShowsANoticeNextToTheLastResult() {
        show(
            SyncCard(
                isSyncing = false,
                progress = null,
                lastSync = "06:00 · 3 h ago".asUiText(),
                result = "Events synced: 240".asUiText(),
                resultIsError = false,
                notice = "The ring is busy with another task: try again in a moment".asUiText(),
            ),
        )

        compose.onNodeWithText("Events synced: 240").assertIsDisplayed()
        compose.onNodeWithText("The ring is busy with another task: try again in a moment").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun darkKeepsWarningsAndButtonsReadable() {
        val failed = SyncCard(
            isSyncing = false,
            progress = null,
            lastSync = "Never".asUiText(),
            result = "Bluetooth permission is needed to sync".asUiText(),
            resultIsError = true,
        )
        val ring = RingCard(serialTail = "…1234", needsBackup = true)
        show(DeviceUiState(isDemo = false, sync = failed, ring = ring), DeviceActions(), dark = true)
        compose.onNodeWithText("Your new key isn't backed up yet").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun theCardsThatOpenAScreenAreButtons() {
        val opened = mutableListOf<String>()
        val navigation = DeviceNavigation(
            onPair = { opened += "Pair ring" },
            onDetails = { opened += "Your details" },
            onDiagnostics = { opened += "Diagnostics" },
        )
        val idle = SyncCard(
            isSyncing = false,
            progress = null,
            lastSync = "Never".asUiText(),
            result = null,
            resultIsError = false,
        )
        compose.setContent {
            TestPage {
                DeviceContent(
                    DeviceUiState(isDemo = true, sync = idle),
                    DeviceActions(),
                    navigation,
                    ringStatus = RingStatusPreviewData.content,
                )
            }
        }

        val titles = listOf("Pair ring", "Your details", "Diagnostics")
        titles.forEach {
            compose.onNode(hasText(it) and hasRole(Role.Button)).performScrollTo().performClick()
        }
        assertEquals(titles, opened)
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private companion object {
        const val FRAME_MS = 16L
    }
}
