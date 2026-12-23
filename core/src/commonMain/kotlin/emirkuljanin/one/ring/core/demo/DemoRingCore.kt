package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.PairResult
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.SwitchReport
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.SyncResult
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.domain.model.Person
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime

/**
 * Demo-mode [RingCore] (docs/product.md → Demo mode).
 * - Queries return [SyntheticSummary] data ending today, so the app looks alive on the
 *   emulator, in previews and in the iOS CI screenshot, without a ring.
 * - [sync] ignores the link: it walks the stages `auth → setup → time → sync` with short
 *   delays and returns a synthetic result.
 * - [pair], [setMeasurements] and [backupDatabase] aren't available in demo mode.
 * - [coreVersion], [mintKeyHex] and [isValidKeyHex] still ask the real core, so Device →
 *   Diagnostics keeps proving the Rust bridge works.
 */
@OptIn(ExperimentalTime::class)
@Suppress("TooManyFunctions") // one per core call
class DemoRingCore(
    private val real: RingCore,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : RingCore {
    override suspend fun coreVersion(): String = real.coreVersion()

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String {
        val now = clock.now().toLocalDateTime(timeZone)
        return SyntheticSummary.json(now, timeZone, person = person)
    }

    override suspend fun hourlyHrJson(dbPath: String, tzOffsetHours: Double, days: Int): String =
        SyntheticHeartRate.json(clock.now().toLocalDateTime(timeZone))

    override suspend fun quickSummaryJson(dbPath: String): String {
        val lastSync = (clock.now() - DEMO_LAST_SYNC_AGE).epochSeconds
        return """{"serials":["$DEMO_SERIAL"],"device":{"serial":"$DEMO_SERIAL","firmware":"$DEMO_FIRMWARE",""" +
            """"last_sync_unix":$lastSync},"total_events":$DEMO_STORED_EVENTS}"""
    }

    override suspend fun backupDatabase(dbPath: String, destPath: String): Long =
        throw RingError.Failed("turn off demo data to export")

    override suspend fun mintKeyHex(): String = real.mintKeyHex()

    override suspend fun isValidKeyHex(hex: String): Boolean = real.isValidKeyHex(hex)

    override suspend fun readSerial(ring: ConnectedRing): String = DEMO_SERIAL

    override suspend fun pair(ring: ConnectedRing, existingKeyHex: String): PairResult =
        throw RingError.Failed("Turn off demo data to pair")

    override suspend fun sync(
        ring: ConnectedRing,
        dbPath: String,
        keyHex: String,
        onProgress: (SyncProgress) -> Unit,
    ): SyncResult {
        for (stage in listOf("auth", "setup", "time")) {
            onProgress(SyncProgress(stage, bytesLeft = 0, eventsSynced = 0))
            delay(STEP)
        }
        for (batch in 1..BATCHES) {
            val synced = batch * DEMO_EVENTS / BATCHES
            onProgress(SyncProgress("sync", bytesLeft = (BATCHES - batch) * BYTES_PER_BATCH, eventsSynced = synced))
            delay(STEP)
        }
        return SyncResult(
            DEMO_SERIAL,
            eventsSynced = DEMO_EVENTS,
            inserted = DEMO_EVENTS,
            nextCursor = DEMO_EVENTS.toLong(),
        )
    }

    override suspend fun setMeasurements(ring: ConnectedRing, keyHex: String, on: Boolean): SwitchReport =
        throw RingError.Failed("Turn off demo data first")

    companion object {
        const val DEMO_SERIAL = "DEMO00000001"
        internal const val DEMO_FIRMWARE = "1.0.0-demo"
        internal const val DEMO_STORED_EVENTS = 48_200
        private const val DEMO_EVENTS = 240
        private const val BATCHES = 4
        private const val BYTES_PER_BATCH = 4096L
        private val STEP = 350.milliseconds
        private val DEMO_LAST_SYNC_AGE = 3.hours
    }
}

/** The link used for demo syncs: no frames, writes go nowhere. */
object DemoConnectedRing : ConnectedRing {
    override val peripheralId: String = "demo"
    override val frames: Flow<ByteArray> = emptyFlow()

    override suspend fun write(frame: ByteArray) = Unit

    override fun close() = Unit
}
