package emirkuljanin.one.ring.core.ble

/**
 * Turns CoreBluetooth's `NSError`s into our statuses and errors. Only iOS uses it, but it's plain
 * Kotlin and lives in commonMain on purpose: `iosMain` can't be compiled on Windows, and this way
 * the mapping is tested there too.
 *
 * The two error domains reuse the same numbers (5 is "insufficient authentication" in one and
 * "operation cancelled" in the other), so `CBErrorDomain` codes are offset by [CB_ERROR_OFFSET].
 */
internal object CoreBluetoothErrors {
    private const val ATT_DOMAIN = "CBATTErrorDomain"
    private const val CB_DOMAIN = "CBErrorDomain"
    const val CB_ERROR_OFFSET = 1000

    private const val ATT_INSUFFICIENT_AUTHENTICATION = 5
    private const val ATT_INSUFFICIENT_ENCRYPTION = 15
    private const val CB_PEER_REMOVED_PAIRING = CB_ERROR_OFFSET + 14
    private const val CB_ENCRYPTION_TIMED_OUT = CB_ERROR_OFFSET + 15

    /** The phone and the ring don't share a (valid) bond. */
    private val BOND_REQUIRED = setOf(
        ATT_INSUFFICIENT_AUTHENTICATION,
        ATT_INSUFFICIENT_ENCRYPTION,
        CB_PEER_REMOVED_PAIRING,
        CB_ENCRYPTION_TIMED_OUT,
    )

    fun status(domain: String?, code: Long): Int = when (domain) {
        ATT_DOMAIN -> code.toInt()
        CB_DOMAIN -> CB_ERROR_OFFSET + code.toInt()
        else -> GattOpQueue.NO_STATUS
    }

    /** The error for a failed [operation], or for a lost link when it's [TransportError.LINK]. */
    fun error(operation: String, status: Int): TransportError =
        if (status in BOND_REQUIRED) TransportError.BondRequired() else TransportError.Gatt(operation, status)
}
