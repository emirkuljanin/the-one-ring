package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class CoreStatusViewModelTest {
    // viewModelScope runs on Dispatchers.Main, so swap in a test dispatcher.
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun startsLoadingThenShowsCoreVersion() = runTest(dispatcher) {
        val viewModel = CoreStatusViewModel(FakeRingCore(version = "ring-bridge 1.2.3"))
        assertEquals(CoreStatusUiState.Loading, viewModel.state.value)

        advanceUntilIdle()

        val ready = assertIs<CoreStatusUiState.Content>(viewModel.state.value)
        assertEquals("ring-bridge 1.2.3", ready.coreVersion)
    }

    @Test
    fun failureIsShownAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val core = object : RingCore {
            override suspend fun coreVersion(): String =
                if (fail) error("native library missing") else "ring-bridge 1.2.3"

            override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double): String = "{}"
        }
        val viewModel = CoreStatusViewModel(core)
        advanceUntilIdle()
        assertEquals(CoreStatusUiState.Error("native library missing"), viewModel.state.value)

        fail = false
        viewModel.refresh()
        advanceUntilIdle()
        assertIs<CoreStatusUiState.Content>(viewModel.state.value)
    }
}
