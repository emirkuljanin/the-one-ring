package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.RingError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** iOS's error codes, checked on every platform because Windows can't compile iosMain. */
class CoreBluetoothErrorsTest {
    private fun error(domain: String?, code: Long, operation: String = "subscribe") =
        CoreBluetoothErrors.error(operation, CoreBluetoothErrors.status(domain, code))

    @Test
    fun aMissingBondIsRecognisedInBothDomains() {
        assertIs<TransportError.BondRequired>(error("CBATTErrorDomain", 5)) // insufficient authentication
        assertIs<TransportError.BondRequired>(error("CBATTErrorDomain", 15)) // insufficient encryption
        assertIs<TransportError.BondRequired>(error("CBErrorDomain", 14)) // the ring removed the pairing
        assertIs<TransportError.BondRequired>(error("CBErrorDomain", 15, TransportError.LINK)) // encryption timed out
    }

    @Test
    fun theSameNumberMeansSomethingElseInTheOtherDomain() {
        // CBErrorDomain 5 is "operation cancelled", not a missing bond.
        assertEquals(1005, assertIs<TransportError.Gatt>(error("CBErrorDomain", 5)).status)
        assertEquals(14, assertIs<TransportError.Gatt>(error("CBATTErrorDomain", 14)).status)
    }

    @Test
    fun aLostLinkIsAnInterruptionLikeOnAndroid() {
        val lost = error("CBErrorDomain", 7, TransportError.LINK) // peripheral disconnected
        val withoutReason = CoreBluetoothErrors.error(TransportError.LINK, GattOpQueue.NO_STATUS)

        assertIs<RingError.Interrupted>(lost.toRingError())
        assertIs<RingError.Interrupted>(withoutReason.toRingError())
    }

    @Test
    fun aDropReportedByTheRunningOperationIsStillADrop() {
        for (code in listOf(3L, 6L, 7L)) { // not connected, connection timeout, peripheral disconnected
            assertIs<RingError.Interrupted>(error("CBErrorDomain", code, "subscribe").toRingError())
        }
        // A connection that never came up had no link to lose.
        val connect = assertIs<TransportError.Gatt>(error("CBErrorDomain", 6, CoreBluetoothErrors.CONNECT))
        assertEquals(CoreBluetoothErrors.CONNECT, connect.operation)
    }

    @Test
    fun anUnknownDomainStillGivesAnError() {
        assertEquals(GattOpQueue.NO_STATUS, assertIs<TransportError.Gatt>(error("NSPOSIXErrorDomain", 1)).status)
        assertEquals(GattOpQueue.NO_STATUS, assertIs<TransportError.Gatt>(error(null, 0)).status)
    }
}
