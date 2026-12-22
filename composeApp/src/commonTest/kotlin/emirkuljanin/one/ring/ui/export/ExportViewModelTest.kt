package emirkuljanin.one.ring.ui.export

import emirkuljanin.one.ring.core.data.ExportOutcome
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FakeDataExporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ExportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val exporter = FakeDataExporter()
    private val demoMode = MutableStateFlow<Boolean?>(false)
    private val summary = MutableStateFlow<SummaryState>(SummaryState.Loading)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed() = ExportViewModel(exporter, demoMode, summary).also { vm ->
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
    }

    @Test
    fun showsTheRunAndTheSize() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        exporter.gate = gate
        val vm = observed()
        assertEquals(ExportUiState(isAvailable = true), vm.state.value)

        vm.export()
        vm.export() // a double tap
        advanceUntilIdle()
        assertEquals(ExportUiState(isAvailable = true, isExporting = true), vm.state.value)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(ExportUiState(isAvailable = true, result = "Saved (2.3 MB)"), vm.state.value)
        assertEquals(1, exporter.exports)
    }

    @Test
    fun cancellingIsSilentAndAFailureCanBeRetried() = runTest(dispatcher) {
        val vm = observed()
        exporter.outcome = ExportOutcome.Failed("disk full")
        vm.export()
        advanceUntilIdle()
        assertEquals(
            ExportUiState(isAvailable = true, result = "Export failed: disk full", resultIsError = true),
            vm.state.value,
        )

        exporter.outcome = ExportOutcome.Cancelled
        vm.export()
        advanceUntilIdle()
        assertEquals(ExportUiState(isAvailable = true), vm.state.value)
    }

    @Test
    fun saysWhyThereIsNothingToExport() = runTest(dispatcher) {
        demoMode.value = null
        exporter.hasData = false
        val vm = observed()
        assertEquals(ExportUiState(), vm.state.value, "nothing is claimed before the settings are read")

        demoMode.value = true
        advanceUntilIdle()
        assertEquals("Not available with demo data", vm.state.value.hint)

        demoMode.value = false
        advanceUntilIdle()
        assertEquals("Sync first: there's nothing to export yet", vm.state.value.hint)

        // The first sync broke off: there is a file, but nothing in it.
        exporter.hasData = true
        summary.value = SummaryState.NoData(NoDataReason.NotSynced)
        advanceUntilIdle()
        assertEquals("Sync first: there's nothing to export yet", vm.state.value.hint)

        summary.value = SummaryState.Ready(Summary(emptyList(), generatedAt = null), fromDemo = false)
        advanceUntilIdle()
        assertEquals(ExportUiState(isAvailable = true), vm.state.value)
    }

    @Test
    fun sizesAreShort() {
        assertEquals(
            listOf("0 kB", "1 kB", "850 kB", "950 kB", "1.0 MB", "2.3 MB", "120.0 MB"),
            listOf(0L, 1L, 850_000L, 949_999L, 950_000L, 2_340_000L, 120_000_000L).map(::sizeLabel),
        )
    }
}
