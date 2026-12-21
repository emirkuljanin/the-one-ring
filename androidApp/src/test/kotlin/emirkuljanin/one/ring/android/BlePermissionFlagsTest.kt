package emirkuljanin.one.ring.android

import android.Manifest
import android.app.Application
import android.content.Context
import emirkuljanin.one.ring.core.platform.PermissionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The "asked before" flags behind [isPermanentDenial]: cleared once the permissions are granted,
 * so a later revoke (by the user, or Android's unused-app reset) isn't read as a permanent denial.
 * A plain Application stands in for OneRingApplication (no native core in a JVM test). The test
 * thread is Robolectric's main thread, so Main is swapped for a dispatcher that doesn't post to it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BlePermissionFlagsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val bluetooth = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    private val asked = app.getSharedPreferences("ble_permissions_asked", Context.MODE_PRIVATE)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun grantedPermissionsForgetThatTheyWereAsked() = runTest {
        asked.edit().apply { bluetooth.forEach { putBoolean(it, true) } }.commit()
        shadowOf(app).grantPermissions(*bluetooth)

        val result = AndroidBlePermissions(app).ensureGranted()

        assertNotEquals("granted permissions never read as denied", PermissionResult.Denied(false), result)
        assertTrue("the flags are cleared", asked.all.isEmpty())
    }

    @Test
    fun aRevokeAfterAGrantIsNotPermanentWithNoScreenToAsk() = runTest {
        shadowOf(app).grantPermissions(*bluetooth)
        AndroidBlePermissions(app).ensureGranted()
        shadowOf(app).denyPermissions(*bluetooth)

        // No Activity is attached: nothing can be asked, and it's not a permanent denial.
        val result = AndroidBlePermissions(app).ensureGranted()

        assertEquals(PermissionResult.Denied(permanently = false), result)
        assertTrue("nothing was asked, so nothing is recorded", asked.all.isEmpty())
    }
}
