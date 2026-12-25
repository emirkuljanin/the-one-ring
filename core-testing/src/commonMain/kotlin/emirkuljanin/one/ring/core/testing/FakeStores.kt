package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.ConnectionTestResult
import emirkuljanin.one.ring.core.data.ConnectionTester
import emirkuljanin.one.ring.core.data.LiveHeartRateMeter
import emirkuljanin.one.ring.core.data.LiveResult
import emirkuljanin.one.ring.core.data.MeasurementSwitcher
import emirkuljanin.one.ring.core.data.StepDataSwitcher
import emirkuljanin.one.ring.core.data.SwitchResult
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.MeasurementSwitch
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.settings.UserDetails
import emirkuljanin.one.ring.core.settings.UserDetailsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** In-memory [KeyVault]. Tests use only [FakeRingCore.SYNTHETIC_KEY]. */
class FakeKeyVault(initial: Map<String, String> = emptyMap()) : KeyVault {
    private val keys = initial.toMutableMap()

    /** Serials that have a stored key (never the keys themselves). */
    val serials: Set<String> get() = keys.keys

    override suspend fun store(serial: String, keyHex: String) {
        keys[serial] = keyHex
    }

    override suspend fun load(serial: String): String? = keys[serial]

    override suspend fun delete(serial: String) {
        keys.remove(serial)
    }

    override fun toString(): String = "FakeKeyVault(serials=${keys.keys})"
}

/** In-memory [PairedRingStore]. */
@OptIn(ExperimentalTime::class)
class FakePairedRingStore(
    ring: PairedRing? = null,
    demoOverride: Boolean? = null,
    keyNeedsBackup: Boolean = false,
) : PairedRingStore {
    override val settings = MutableStateFlow(RingSettings(ring, demoOverride, keyNeedsBackup))

    override suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean) {
        settings.update {
            it.copy(
                ring = ring,
                keyNeedsBackup = keyNeedsBackup,
                measurements = null,
                measurementsAsked = false,
                lastSwitch = it.lastSwitch.takeIf { _ -> it.ring?.serial == ring.serial },
                stepDataOn = null,
                stepDataAsked = false,
                lastStepDataSwitch = it.lastStepDataSwitch.takeIf { _ -> it.ring?.serial == ring.serial },
            )
        }
    }

    override suspend fun confirmKeyBackup() {
        settings.update { it.copy(keyNeedsBackup = false) }
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        settings.update { it.copy(demoOverride = on) }
    }

    override suspend fun saveSwitchAttempt(serial: String, on: Boolean, at: Instant): Boolean {
        if (settings.value.ring?.serial != serial) return false
        settings.update { it.copy(lastSwitch = MeasurementSwitch(on, at)) }
        return true
    }

    override suspend fun saveMeasurements(serial: String, measurements: Measurements?, confirmsSwitch: Boolean) {
        settings.update {
            if (it.ring?.serial != serial) return@update it
            it.copy(
                measurements = measurements ?: it.measurements,
                measurementsAsked = true,
                lastSwitch = if (confirmsSwitch) it.lastSwitch?.copy(confirmed = true) else it.lastSwitch,
            )
        }
    }

    override suspend fun forgetMeasurements(serial: String) = settings.update {
        if (it.ring?.serial == serial) it.copy(measurements = null, measurementsAsked = false) else it
    }

    override suspend fun saveStepDataAttempt(serial: String, on: Boolean, at: Instant): Boolean {
        if (settings.value.ring?.serial != serial) return false
        settings.update { it.copy(lastStepDataSwitch = MeasurementSwitch(on, at)) }
        return true
    }

    override suspend fun saveStepData(serial: String, on: Boolean?, confirmsSwitch: Boolean) = settings.update {
        if (it.ring?.serial != serial) return@update it
        val last = it.lastStepDataSwitch
        it.copy(
            stepDataOn = on ?: it.stepDataOn,
            stepDataAsked = true,
            lastStepDataSwitch = if (confirmsSwitch) last?.copy(confirmed = true) else last,
        )
    }
}

/** In-memory [UserDetailsStore]. [problem] makes every one-off read and write fail. */
class FakeUserDetailsStore(
    initial: UserDetails? = null,
    var problem: RingError? = null,
) : UserDetailsStore {
    override val details = MutableStateFlow(initial)

    override suspend fun read(): UserDetails? {
        problem?.let { throw it }
        return details.value
    }

    override suspend fun save(details: UserDetails) {
        problem?.let { throw it }
        this.details.value = details
    }

    override suspend fun clear() {
        problem?.let { throw it }
        details.value = null
    }
}

/** In-memory [SyncStatusStore] that keeps every record. */
@OptIn(ExperimentalTime::class)
class FakeSyncStatusStore : SyncStatusStore {
    val records = mutableListOf<SyncRecord>()
    private val lastFlow = MutableStateFlow<SyncRecord?>(null)

    override val last: Flow<SyncRecord?> = lastFlow
    override val lastBackground = MutableStateFlow<SyncRecord?>(null)
    override val lastFailedBackground = MutableStateFlow<SyncRecord?>(null)
    override val lastRingSyncAt = MutableStateFlow<Instant?>(null)

    override suspend fun record(record: SyncRecord) {
        records += record
        lastFlow.value = record
        if (record.trigger == SyncTrigger.Background) {
            lastBackground.value = record
            if (record.result.isFailure) lastFailedBackground.value = record
        }
        if (record.ringSynced) lastRingSyncAt.value = record.at
    }
}

/** [SyncCoordinator] for UI tests: returns [outcome] and lets tests drive [state] directly. */
class FakeSyncCoordinator(
    var outcome: SyncOutcome = SyncOutcome.Success(inserted = 10, eventsSynced = 12),
    initial: SyncState = SyncState(),
) : SyncCoordinator {
    val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<SyncState> = mutableState
    val triggers = mutableListOf<SyncTrigger>()

    /** What the last caller passed: call it to ask whether a second sync may start now. */
    var mayStartAgain: () -> Boolean = { true }
        private set

    override suspend fun syncNow(trigger: SyncTrigger, mayStartAgain: () -> Boolean): SyncOutcome {
        triggers += trigger
        this.mayStartAgain = mayStartAgain
        mutableState.value = mutableState.value.copy(lastOutcome = outcome)
        return outcome
    }
}

/** [BlePermissions] that answers [result] and counts the requests. */
class FakeBlePermissions(var result: PermissionResult = PermissionResult.Granted) : BlePermissions {
    var requests = 0
        private set

    override suspend fun ensureGranted(): PermissionResult {
        requests++
        return result
    }
}

/** [ConnectionTester] that returns [result] and counts the runs. */
class FakeConnectionTester(var result: ConnectionTestResult = ConnectionTestResult.Connected("…1234")) :
    ConnectionTester {
    var runs = 0
        private set

    override suspend fun run(): ConnectionTestResult {
        runs++
        return result
    }
}

/** [LiveHeartRateMeter] that does what [onMeasure] says and counts the runs. Without it, it waits to be stopped. */
class FakeLiveHeartRateMeter(
    var onMeasure: suspend (suspend () -> Unit, (LiveSignal) -> Unit) -> LiveResult = { untilStopped, onSignal ->
        onSignal(LiveSignal.Started)
        untilStopped()
        LiveResult.Done(putBack = true)
    },
) : LiveHeartRateMeter {
    var runs = 0
        private set

    override suspend fun measure(untilStopped: suspend () -> Unit, onSignal: (LiveSignal) -> Unit): LiveResult {
        runs++
        return onMeasure(untilStopped, onSignal)
    }
}

/** [MeasurementSwitcher] that answers with [onSwitch] and records what it was told. */
class FakeMeasurementSwitcher(
    var onSwitch: suspend (Boolean) -> SwitchResult<Measurements> = { on ->
        SwitchResult.Done(Measurements(heartRateOn = on, spo2On = on))
    },
) : MeasurementSwitcher {
    val runs = mutableListOf<Boolean>()

    override suspend fun switchTo(on: Boolean): SwitchResult<Measurements> {
        runs += on
        return onSwitch(on)
    }
}

/** [StepDataSwitcher] that answers with [onSwitch] and records what it was told. */
class FakeStepDataSwitcher(
    var onSwitch: suspend (Boolean) -> SwitchResult<Boolean> = { on -> SwitchResult.Done(on) },
) : StepDataSwitcher {
    val runs = mutableListOf<Boolean>()

    override suspend fun switchTo(on: Boolean): SwitchResult<Boolean> {
        runs += on
        return onSwitch(on)
    }
}
