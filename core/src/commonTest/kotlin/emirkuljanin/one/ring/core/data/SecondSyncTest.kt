package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.log.NoLog
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import emirkuljanin.one.ring.core.testing.FakeSyncStatusStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The app is opened on Today during a sync that then breaks off: [OpenSync] with the real [SyncCoordinator]. */
@OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
class SecondSyncTest {
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochSeconds(1_800_000_000)
    }
    private val ring = PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))
    private val store = FakePairedRingStore(ring)
    private val status = FakeSyncStatusStore()
    private val demoMode = MutableStateFlow<Boolean?>(false)
    private val vault = FakeKeyVault()
    private val core = FakeRingCore()
    private val connector = RingConnector(FakeRingTransport(FakeConnectedRing()))

    private fun TestScope.coordinator() = DefaultSyncCoordinator(
        ringCore = core,
        connector = connector,
        keyVault = vault,
        pairedRingStore = store,
        statusStore = status,
        dbPath = "/data/ring.db",
        demoMode = demoMode,
        databaseExists = { true },
        clock = clock,
        scope = backgroundScope,
        log = NoLog,
    )

    private suspend fun TestScope.syncsWhenTheFirstBreaksOff(meanwhile: (OpenSync) -> Unit): Int {
        vault.store(ring.serial, FakeRingCore.SYNTHETIC_KEY)
        core.syncError = RingError.Interrupted("synthetic")
        val breaksOff = CompletableDeferred<Unit>()
        core.syncGate = breaksOff
        val coordinator = coordinator()
        val openSync = OpenSync(coordinator, demoMode, store.settings, status.lastRingSyncAt, clock, backgroundScope)
        backgroundScope.launch { coordinator.syncNow(SyncTrigger.Manual) }
        runCurrent()
        openSync.onScreenShown(needsRing = false)
        openSync.onAppOpened()
        runCurrent()
        assertEquals(1, core.syncCalls.size, "opening the app joined the first one")

        meanwhile(openSync)
        breaksOff.complete(Unit)
        runCurrent()
        return core.syncCalls.size
    }

    @Test
    fun aSecondSyncFollowsOnToday() = runTest {
        assertEquals(2, syncsWhenTheFirstBreaksOff(meanwhile = { }))
    }

    @Test
    fun noSecondSyncWhenPairingIsOpenByThen() = runTest {
        assertEquals(1, syncsWhenTheFirstBreaksOff(meanwhile = { it.onScreenShown(needsRing = true) }))
        assertFalse(connector.isBusy, "the ring is free for that screen")
    }
}
