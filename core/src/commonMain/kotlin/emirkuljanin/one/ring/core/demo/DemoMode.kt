package emirkuljanin.one.ring.core.demo

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * Demo mode is null until the settings have been read (`AppContainer.demoMode`). Everything that
 * loads, syncs or pairs waits for the real answer here, so made-up data never stands in for the ring's.
 */
suspend fun StateFlow<Boolean?>.awaitKnown(): Boolean = filterNotNull().first()
