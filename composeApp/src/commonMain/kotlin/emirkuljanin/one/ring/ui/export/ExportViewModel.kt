package emirkuljanin.one.ring.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.DataExporter
import emirkuljanin.one.ring.core.data.ExportOutcome
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.ui.components.whileOnScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * Device → "Data export" (docs/product.md): saves a copy of the ring's database where the user wants it.
 *
 * @param demoMode null until known. Made-up data can't be exported.
 * @param summary a first sync that broke off leaves a database without any data, and only this knows.
 */
class ExportViewModel(
    private val exporter: DataExporter,
    demoMode: StateFlow<Boolean?>,
    summary: StateFlow<SummaryState>,
) : ViewModel() {
    private data class Run(
        val isExporting: Boolean = false,
        val outcome: ExportOutcome? = null,
    )

    private val run = MutableStateFlow(Run())

    val state: StateFlow<ExportUiState> = combine(demoMode, summary, run) { isDemo, summary, run ->
        uiState(isDemo, hasData = exporter.hasData() && summary !is SummaryState.NoData, run)
    }
        .stateIn(viewModelScope, whileOnScreen, ExportUiState())

    fun export() {
        if (run.value.isExporting) return
        run.value = Run(isExporting = true)
        viewModelScope.launch { run.value = Run(outcome = exporter.export()) }
    }

    private fun uiState(isDemo: Boolean?, hasData: Boolean, run: Run): ExportUiState = when {
        run.isExporting -> ExportUiState(isAvailable = true, isExporting = true)

        isDemo == null -> ExportUiState()

        isDemo -> ExportUiState(hint = "Not available with demo data")

        !hasData -> ExportUiState(hint = "Sync first: there's nothing to export yet")

        else -> ExportUiState(
            isAvailable = true,
            result = when (run.outcome) {
                is ExportOutcome.Saved -> "Saved (${sizeLabel(run.outcome.bytes)})"
                is ExportOutcome.Failed -> "Export failed: ${run.outcome.message}"
                ExportOutcome.Cancelled, null -> null
            },
            resultIsError = run.outcome is ExportOutcome.Failed,
        )
    }
}

private const val KB = 1_000L
private const val MB = 1_000_000.0
private const val TENTHS = 10

/** In the decimal units that Android and iOS show for files: "850 kB", "2.3 MB". */
internal fun sizeLabel(bytes: Long): String {
    val tenthsOfMb = (bytes / MB * TENTHS).roundToLong()
    return if (tenthsOfMb < TENTHS) {
        "${(bytes + KB - 1) / KB} kB"
    } else {
        "${tenthsOfMb / TENTHS}.${tenthsOfMb % TENTHS} MB"
    }
}
