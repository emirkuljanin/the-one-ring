package emirkuljanin.one.ring.core

/**
 * Every failure that crosses `:core`'s public API. Repositories return `Result<T>`
 * holding one of these, and ViewModels turn them into the Error or Empty UI state.
 *
 * `core/…/ffi` maps the binding's `SyncException` here. Transports map platform
 * errors here. Messages never contain the auth key or a full peripheral ID.
 */
sealed class RingError(message: String) : Exception(message) {
    /** A JSON query returned `{"error": …}`, or its JSON couldn't be decoded. */
    class Query(message: String) : RingError(message)

    /** The Rust core reported a failure (`SyncException.Failed`). */
    class Failed(message: String) : RingError(message)

    /**
     * A panic inside the Rust core (the binding's `InternalException`), or an error nothing
     * expected. The message is fixed: the original text could contain anything. Never retried.
     */
    class Internal(message: String = "internal error in the ring core") : RingError(message)

    /**
     * SQLite failed (`SyncException.Storage`). [retryable] is true for BUSY/LOCKED.
     * [checkpoint] is the last cursor that was durably committed.
     */
    class Storage(
        message: String,
        val retryable: Boolean,
        val checkpoint: Long,
    ) : RingError(message)

    /**
     * Something was interrupted before it finished: a cancelled ring session
     * (`SyncException.Interrupted`), a dropped link, or a key store that didn't respond. Retrying may help.
     */
    class Interrupted(val reason: String) : RingError("interrupted: $reason")

    /** No ring is paired yet, or there's no key for the paired ring. */
    data object NotPaired : RingError("no ring is paired")

    /** The ring answered, but this phone's key isn't the one it holds (`SyncException.KeyRejected`). */
    data object KeyRejected : RingError("the ring rejected the key")

    /** Bluetooth/permission/link problems, mapped from the transport's error. */
    class Transport(
        val kind: Kind,
        message: String,
    ) : RingError(message) {
        enum class Kind {
            PermissionMissing,
            BluetoothOff,
            BluetoothNotReady,
            LocationOff,
            NotFound,
            BondRequired,
            Timeout,
            Gatt,
        }
    }

    /**
     * Production placeholder for a capability that isn't built yet: the `Unavailable*`
     * implementations throw this. The UI shows "Coming in a later phase".
     */
    class NotBuiltYet(val capability: String) : RingError("$capability is not built yet")
}
