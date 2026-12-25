package emirkuljanin.one.ring.ui.heart.live

import emirkuljanin.one.ring.core.HeartBeat
import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.LiveResult
import emirkuljanin.one.ring.core.domain.trends.LivePulse
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakeLiveHeartRateMeter
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.ui.bluetooth.KEY_REJECTED
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState.Connecting
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState.Hidden
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState.Measuring
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState.Ready
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState.Result
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class LiveHeartRateViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-12-23T13:32:00Z")
    private val store = FakePairedRingStore(PairedRing("FAKE00001234", "00:11:22:33:44:55", now))
    private val permissions = FakeBlePermissions()
    private val meter = FakeLiveHeartRateMeter()
    private val demoMode = MutableStateFlow<Boolean?>(false)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed() = LiveHeartRateViewModel(
        meter,
        permissions,
        demoMode,
        store.settings,
        clock = object : Clock {
            override fun now(): Instant = now
        },
        timeZone = TimeZone.of("Europe/Sarajevo"),
        timeSource = testScheduler.timeSource,
    ).also {
        backgroundScope.launch { it.state.collect {} }
        runCurrent()
    }

    /** A ring that sends a beat every 800 ms until it's stopped, or [beats] of them, and then answers [result]. */
    private fun beating(beats: Int = Int.MAX_VALUE, result: LiveResult = LiveResult.Done(putBack = true)) {
        meter.onMeasure = { untilStopped, onSignal ->
            onSignal(LiveSignal.Started)
            val stopped = CompletableDeferred<Unit>()
            coroutineScope {
                val stopping = launch {
                    untilStopped()
                    stopped.complete(Unit)
                }
                var sent = 0
                while (sent < beats && !stopped.isCompleted) {
                    delay(800)
                    onSignal(LiveSignal.Beat(HeartBeat(800)))
                    sent++
                }
                stopping.cancel()
            }
            delay(1.seconds) // putting it back
            result
        }
    }

    private fun TestScope.problemAfter(result: LiveResult): String? {
        meter.onMeasure = { _, _ -> result }
        val vm = observed()
        vm.measureLiveHeartRate()
        runCurrent()
        return assertIs<Ready>(vm.state.value).problem?.english()
    }

    @Test
    fun itNeedsARingOrDemoData() = runTest(dispatcher) {
        val vm = observed()
        assertEquals(Ready("…1234"), vm.state.value)

        store.settings.value = store.settings.value.copy(ring = null)
        runCurrent()
        assertEquals(Hidden, vm.state.value)

        demoMode.value = true
        runCurrent()
        assertEquals(Ready("…0001"), vm.state.value)

        demoMode.value = null
        runCurrent()
        assertEquals(Hidden, vm.state.value)
        assertEquals(0, meter.runs, "never by itself")
    }

    @Test
    fun beatsArriveOneByOneAndEndInAResult() = runTest(dispatcher) {
        beating(beats = 10)
        val vm = observed()
        vm.measureLiveHeartRate()
        vm.measureLiveHeartRate() // a double tap
        runCurrent()
        assertNull(assertIs<Measuring>(vm.state.value).pulse)

        advanceTimeBy(4.seconds + 1.milliseconds)
        val measuring = assertIs<Measuring>(vm.state.value)
        assertEquals(75, measuring.pulse)
        assertEquals(LiveBeat(at = 800.milliseconds, intervalMs = 800), measuring.beats.first())
        assertEquals(4.seconds, measuring.beats.last().at)

        advanceTimeBy(10.seconds)
        assertEquals(Result("…1234", LivePulse(75, 75, 75), listOf(0f, 0f), "14:32"), vm.state.value)
        assertEquals(1, meter.runs)
    }

    @Test
    fun stoppingShowsThatTheRingIsPutBackAndThenTheResult() = runTest(dispatcher) {
        beating()
        val vm = observed()
        vm.measureLiveHeartRate()
        advanceTimeBy(8.seconds + 100.milliseconds)
        vm.stop()
        runCurrent()
        assertTrue(assertIs<Measuring>(vm.state.value).isEnding)

        advanceTimeBy(3.seconds)
        assertIs<Result>(vm.state.value)
    }

    @Test
    fun tooFewBeatsAreExplainedUnlessTheUserStopped() = runTest(dispatcher) {
        beating(beats = 4)
        val vm = observed()
        vm.measureLiveHeartRate()
        advanceTimeBy(10.seconds)
        assertTrue("Too few heartbeats" in assertIs<Ready>(vm.state.value).problem!!.english())

        vm.measureLiveHeartRate()
        advanceTimeBy(1.seconds)
        vm.stop()
        advanceTimeBy(10.seconds)
        assertEquals(Ready("…1234"), vm.state.value)
    }

    @Test
    fun stoppingWhileConnectingIsDoneAtOnce() = runTest(dispatcher) {
        var late: ((LiveSignal) -> Unit)? = null
        meter.onMeasure = { untilStopped, onSignal ->
            late = onSignal
            untilStopped()
            LiveResult.Done(putBack = true)
        }
        val vm = observed()
        vm.measureLiveHeartRate()
        runCurrent()
        assertEquals(Connecting, vm.state.value)

        vm.stop()
        runCurrent()
        assertEquals(Ready("…1234"), vm.state.value)

        vm.measureLiveHeartRate()
        val first = late!!
        runCurrent()
        first(LiveSignal.Started)
        runCurrent()
        assertEquals(Connecting, vm.state.value, "a signal of the stopped run")
    }

    @Test
    fun leavingTheScreenEndsItButTurningThePhoneDoesNot() = runTest(dispatcher) {
        beating()
        val vm = observed()
        vm.onShown()
        vm.measureLiveHeartRate()
        advanceTimeBy(8.seconds)

        vm.onHidden()
        advanceTimeBy(300.milliseconds)
        vm.onShown()
        advanceTimeBy(5.seconds)
        assertEquals(false, assertIs<Measuring>(vm.state.value).isEnding)

        vm.onHidden()
        advanceTimeBy(1.seconds + 1.milliseconds)
        assertEquals(true, assertIs<Measuring>(vm.state.value).isEnding)
        advanceUntilIdle()
        assertIs<Result>(vm.state.value)
    }

    @Test
    fun aRingThatMayStillMeasureIsSaidNextToTheResult() = runTest(dispatcher) {
        for (result in listOf(LiveResult.Done(putBack = false), LiveResult.Failed(RingError.Interrupted("dropped")))) {
            beating(beats = 10, result)
            val vm = observed()
            vm.measureLiveHeartRate()
            advanceTimeBy(20.seconds)
            val problem = assertIs<Result>(vm.state.value).problem
            assertTrue("couldn't check that the ring is back" in problem!!.english())
        }
    }

    /** The usual advice, the charger, is no place to find a pulse. */
    @Test
    fun problemsBeforeTheStartSayWhatToDo() = runTest(dispatcher) {
        val notFound = RingError.Transport(RingError.Transport.Kind.NotFound, "x")
        for (error in listOf(notFound, RingError.Interrupted("dropped"), RingError.Failed("no answer"))) {
            assertTrue("Hold the phone close" in problemAfter(LiveResult.Failed(error))!!)
        }
        assertEquals(KEY_REJECTED.english(), problemAfter(LiveResult.Failed(RingError.KeyRejected)))
        assertTrue("busy" in problemAfter(LiveResult.Busy)!!)
        assertTrue("No key" in problemAfter(LiveResult.NoKey)!!)
        assertEquals("No ring is linked to this phone", problemAfter(LiveResult.NotAvailable))
    }

    @Test
    fun withoutPermissionNothingStartsAndDemoDataNeedsNone() = runTest(dispatcher) {
        permissions.result = PermissionResult.BluetoothOff
        val vm = observed()
        vm.measureLiveHeartRate()
        runCurrent()
        assertEquals("Turn on Bluetooth", assertIs<Ready>(vm.state.value).problem?.english())
        assertEquals(0, meter.runs)

        demoMode.value = true
        vm.measureLiveHeartRate()
        runCurrent()
        assertEquals(1, meter.runs)
        assertIs<Measuring>(vm.state.value)
    }

    /** Five beats of 800 ms, ten seconds of nothing, and then a pulse that is twice as fast. */
    @Test
    fun aPulseFoundAgainStartsAfresh() = runTest(dispatcher) {
        meter.onMeasure = { untilStopped, onSignal ->
            onSignal(LiveSignal.Started)
            repeat(5) { onSignal(LiveSignal.Beat(HeartBeat(800))) }
            delay(10.seconds)
            repeat(4) { onSignal(LiveSignal.Beat(HeartBeat(400))) }
            delay(400.milliseconds)
            onSignal(LiveSignal.Beat(HeartBeat(400)))
            untilStopped()
            LiveResult.Done(putBack = true)
        }
        val vm = observed()
        vm.measureLiveHeartRate()
        runCurrent()
        assertEquals(75, assertIs<Measuring>(vm.state.value).pulse)

        advanceTimeBy(10.seconds + 1.milliseconds)
        assertNull(assertIs<Measuring>(vm.state.value).pulse, "four beats are too few, and older ones don't count")
        advanceTimeBy(400.milliseconds)
        assertEquals(150, assertIs<Measuring>(vm.state.value).pulse)
        vm.stop()
    }
}
