package emirkuljanin.one.ring.core.ble

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertFailsWith

/**
 * Whether [AndroidRingTransport] starts a connection at all. Robolectric's Bluetooth never answers, so
 * a started connection ends in a timeout (in virtual time).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidRingTransportTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val address = "00:11:22:33:44:55"
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val transport = AndroidRingTransport(app)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(adapter).setEnabled(true)
    }

    private fun bond(state: Int) = shadowOf(adapter.getRemoteDevice(address)).setBondState(state)

    @Test
    fun aBackgroundLinkNeverConnectsWithoutABond() = runTest {
        bond(BluetoothDevice.BOND_NONE)

        assertFailsWith<TransportError.BondRequired> {
            transport.connect(RingTarget.Remembered(address, bondedOnly = true))
        }
    }

    @Test
    fun aBackgroundLinkConnectsToABondedRing() = runTest {
        bond(BluetoothDevice.BOND_BONDED)

        assertFailsWith<TransportError.Timeout> {
            transport.connect(RingTarget.Remembered(address, bondedOnly = true))
        }
    }

    @Test
    fun aManualLinkLeavesBondingToThePhone() = runTest {
        bond(BluetoothDevice.BOND_NONE)

        assertFailsWith<TransportError.Timeout> { transport.connect(RingTarget.Remembered(address)) }
    }
}
