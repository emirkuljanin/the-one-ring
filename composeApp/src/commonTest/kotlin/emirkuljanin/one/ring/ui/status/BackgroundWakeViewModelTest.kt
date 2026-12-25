package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.platform.BackgroundRefreshState
import emirkuljanin.one.ring.core.settings.WakeAnswer
import emirkuljanin.one.ring.core.testing.FakeBackgroundRefreshSetting
import emirkuljanin.one.ring.core.testing.FakeBackgroundWakeStore
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class BackgroundWakeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeBackgroundWakeStore()
    private val setting = FakeBackgroundRefreshSetting()
    private val now = Instant.parse("2026-12-18T09:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed() = BackgroundWakeViewModel(store, setting, clock, TimeZone.UTC).also { vm ->
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
    }

    private val BackgroundWakeViewModel.content get() = assertIs<BackgroundWakeUiState.Content>(state.value)

    @Test
    fun aPhoneWithoutTheSettingShowsNothing() = runTest(dispatcher) {
        setting.state = null
        assertEquals(BackgroundWakeUiState.Hidden, observed().state.value)
    }

    @Test
    fun saysWhenItAskedWhatIosSaidAndWhenItLastRan() = runTest(dispatcher) {
        val vm = observed()
        assertEquals(
            listOf("Not asked iOS for a sync yet. The app asks when you leave it."),
            vm.content.request.map { it.english() },
        )
        assertEquals("iOS hasn't started one yet", vm.content.lastRun.english())

        store.asked(now - 1.hours, WakeAnswer.Accepted)
        store.woken(now - 3.hours)
        runCurrent()

        assertEquals(
            listOf("Last asked iOS for a sync: 08:00 · 1 h ago", "iOS accepted, and decides when to start it"),
            vm.content.request.map { it.english() },
        )
        assertEquals("iOS last started one: 06:00 · 3 h ago", vm.content.lastRun.english())
    }

    @Test
    fun everyRefusalHasItsWords() = runTest(dispatcher) {
        val vm = observed()
        val texts = (WakeAnswer.entries - WakeAnswer.Accepted).map {
            store.asked(now, it)
            runCurrent()
            vm.content.request.last().english()
        }
        assertEquals(
            listOf(
                "iOS refused: this install isn't allowed to sync in the background",
                "iOS refused: background syncs aren't available to this app now",
                "iOS refused, without a reason we know",
            ),
            texts,
        )
    }

    /** The user changes it in the iPhone's Settings, so nothing tells the app. */
    @Test
    fun aSettingThatStopsTheRunsStandsOutUntilItIsFixed() = runTest(dispatcher) {
        val vm = observed()
        val seen = (BackgroundRefreshState.entries - BackgroundRefreshState.On + BackgroundRefreshState.On).map {
            setting.state = it
            advanceTimeBy(1.minutes)
            runCurrent()
            vm.content.setting.english() to vm.content.isBlocked
        }
        assertEquals(
            listOf(
                "Background App Refresh is off for this app. Switch it on in the iPhone's Settings." to true,
                "This iPhone doesn't allow Background App Refresh for this app" to true,
                "Low Power Mode is on, so iOS doesn't start background syncs" to true,
                "Background App Refresh is on" to false,
            ),
            seen,
        )
    }
}
