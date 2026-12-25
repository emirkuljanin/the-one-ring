package emirkuljanin.one.ring.core

import emirkuljanin.one.ring.core.security.redactKey
import emirkuljanin.one.ring.core.security.redactSerial

/**
 * What a successful [RingCore.pair] installed. [keyHex] is the only copy of the ring's key:
 * store it in `KeyVault` first (ring-safety skill → Key lifecycle). [toString] never prints it.
 */
class PairResult(
    val serial: String,
    val keyHex: String,
    val minted: Boolean,
) {
    override fun toString(): String =
        "PairResult(serial=${redactSerial(serial)}, keyHex=${redactKey(keyHex)}, minted=$minted)"
}

/** What a finished [RingCore.sync] did. */
data class SyncResult(
    val serial: String,
    val eventsSynced: Int,
    val inserted: Int,
    val nextCursor: Long,
    /** What the ring measures by itself, or null if it didn't say. */
    val measurements: Measurements? = null,
    /** Whether the ring records step data, or null if it didn't say. */
    val stepDataOn: Boolean? = null,
) {
    override fun toString(): String =
        "SyncResult(serial=${redactSerial(serial)}, eventsSynced=$eventsSynced, inserted=$inserted)"
}

/**
 * What the ring says it measures by itself. Both are off after a self-pairing (ADR 0004).
 * @param heartRateLeftLive a live measurement lost its link before it could put the mode back. Then [heartRateOn] is
 *   false.
 */
data class Measurements(
    val heartRateOn: Boolean,
    val spo2On: Boolean,
    val heartRateLeftLive: Boolean = false,
) {
    val allOn: Boolean get() = heartRateOn && spo2On

    /** A ring that was left live still measures. */
    val allOff: Boolean get() = !heartRateOn && !heartRateLeftLive && !spo2On
}

/**
 * How switching them on or off ended.
 * @param measurements what the ring said afterwards
 * @param changed this run switched at least one. False when they were like that already, or the ring refused.
 */
data class SwitchReport(
    val measurements: Measurements,
    val changed: Boolean,
)

/**
 * How switching the step data on or off ended.
 * @param on what the ring said afterwards
 * @param changed this run switched it. False when it was like that already, or the ring refused.
 */
data class StepDataReport(
    val on: Boolean,
    val changed: Boolean,
)

/** What a running [RingCore.measureLive] reports. */
sealed interface LiveSignal {
    /** The ring was told to measure. The first beats take some seconds. */
    data object Started : LiveSignal

    data class Beat(val beat: HeartBeat) : LiveSignal
}

/** @param intervalMs the time since the beat before it */
data class HeartBeat(val intervalMs: Int)

/**
 * How a live measurement ended.
 * @param putBack the ring confirmed that it's back in the mode it had before
 */
data class LiveReport(val putBack: Boolean)

/**
 * Progress from a running sync. [stage] is the core's short tag ("auth", "setup", "time",
 * "sync", "rebase") or free-text diagnostics. [bytesLeft] is the ring's count of event bytes
 * still to send (0 = unknown or done); [eventsSynced] counts events pulled so far.
 */
data class SyncProgress(
    val stage: String,
    val bytesLeft: Long,
    val eventsSynced: Int,
)
