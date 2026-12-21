package emirkuljanin.one.ring.android

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/**
 * [BlePermissions] for Android (ble-transport skill → Permissions). The API-level branch lives only
 * here:
 * - API 31+: BLUETOOTH_SCAN (neverForLocation) and BLUETOOTH_CONNECT.
 * - API 26–30: ACCESS_FINE_LOCATION, and Location services must be on, or scans find nothing.
 *
 * App-scoped (owned by `OneRingApplication`); [MainActivity] attaches its launcher in `onCreate`.
 * After a rotation the new Activity attaches again and a pending request completes from it.
 */
class AndroidBlePermissions(private val context: Context) : BlePermissions {
    private var launcher: ActivityResultLauncher<Array<String>>? = null
    private var activity = WeakReference<ComponentActivity>(null)
    private var pending: CompletableDeferred<Map<String, Boolean>>? = null

    /** Call from `onCreate`, before the Activity is started (an ActivityResult rule). */
    fun attach(activity: ComponentActivity) {
        this.activity = WeakReference(activity)
        launcher = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            pending?.complete(result)
        }
    }

    override suspend fun ensureGranted(): PermissionResult {
        val missing = required().filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            val answers = request(missing.toTypedArray()) ?: return PermissionResult.Denied(permanently = false)
            if (answers.values.any { !it }) return PermissionResult.Denied(permanently = !canAskAgain(missing))
        }
        return when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !locationOn() -> PermissionResult.LocationOff
            !bluetoothOn() -> PermissionResult.BluetoothOff
            else -> PermissionResult.Granted
        }
    }

    /** Shows the system dialog; null when no Activity is attached (the app is in the background). */
    private suspend fun request(permissions: Array<String>): Map<String, Boolean>? {
        val launch = launcher ?: return null
        val answer = CompletableDeferred<Map<String, Boolean>>()
        pending = answer
        withContext(Dispatchers.Main) { launch.launch(permissions) }
        return answer.await().also { pending = null }
    }

    /** After a denial, Android stops showing the dialog once "don't ask again" applies. */
    private fun canAskAgain(permissions: List<String>): Boolean {
        val current = activity.get() ?: return true
        return permissions.any { current.shouldShowRequestPermissionRationale(it) }
    }

    private fun required(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    /** `isLocationEnabled` is API 28+; on 26–27 a provider being on is the same signal. */
    private fun locationOn(): Boolean {
        val location = context.getSystemService(LocationManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            location.isLocationEnabled
        } else {
            location.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                location.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    private fun bluetoothOn(): Boolean =
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
}
