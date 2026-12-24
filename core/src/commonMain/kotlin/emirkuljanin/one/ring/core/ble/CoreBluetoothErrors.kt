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
    private const val CB_NOT_CONNECTED = CB_ERROR_OFFSET + 3
    private const val CB_CONNECTION_TIMEOUT = CB_ERROR_OFFSET + 6
    private const val CB_PERIPHERAL_DISCONNECTED = CB_ERROR_OFFSET + 7
    private const val CB_PEER_REMOVED_PAIRING = CB_ERROR_OFFSET + 14
    private const val CB_ENCRYPTION_TIMED_OUT = CB_ERROR_OFFSET + 15

    /** The phone and the ring don't share a (valid) bond. */
    private val BOND_REQUIRED = setOf(
        ATT_INSUFFICIENT_AUTHENTICATION,
        ATT_INSUFFICIENT_ENCRYPTION,
        CB_PEER_REMOVED_PAIRING,
        CB_ENCRYPTION_TIMED_OUT,
    )

    /** The link is gone, whichever callback says so first. */
    private val LINK_LOST = setOf(CB_NOT_CONNECTED, CB_CONNECTION_TIMEOUT, CB_PERIPHERAL_DISCONNECTED)

    /** The [error] operation for a connection that never came up, so there was no link to lose. */
    const val CONNECT = TransportError.CONNECT

    fun status(domain: String?, code: Long): Int = when (domain) {
        ATT_DOMAIN -> code.toInt()
        CB_DOMAIN -> CB_ERROR_OFFSET + code.toInt()
        else -> GattOpQueue.NO_STATUS
    }

    /**
     * The error for a failed [operation], or for a lost link when it's [TransportError.LINK]. iOS may
     * report a drop through the running operation before its "disconnected" callback: same answer.
     */
    fun error(operation: String, status: Int): TransportError = when {
        status in BOND_REQUIRED -> TransportError.BondRequired()
        status in LINK_LOST && operation != CONNECT -> TransportError.Gatt(TransportError.LINK, status)
        else -> TransportError.Gatt(operation, status)
    }
}
