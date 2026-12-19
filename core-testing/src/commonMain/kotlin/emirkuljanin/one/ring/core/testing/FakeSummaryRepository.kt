package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Summary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Test double for [SummaryRepository]. Set [nextRefresh] to the state the next `refresh()`
 * should produce; [state] starts as [SummaryState.Loading].
 */
class FakeSummaryRepository(
    var nextRefresh: SummaryState = SummaryState.Loading,
) : SummaryRepository {
    private val _state = MutableStateFlow<SummaryState>(SummaryState.Loading)
    override val state: StateFlow<SummaryState> = _state

    var refreshCalls = 0
        private set

    override suspend fun refresh(): Result<Summary> {
        refreshCalls++
        _state.value = nextRefresh
        return when (val s = nextRefresh) {
            is SummaryState.Ready -> Result.success(s.summary)
            is SummaryState.Failed -> Result.failure(s.error)
            else -> Result.failure(RingError.NotPaired)
        }
    }
}
