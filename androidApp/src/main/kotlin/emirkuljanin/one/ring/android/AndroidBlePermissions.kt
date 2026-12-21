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
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/**
 * [BlePermissions] for Android (ble-transport skill → Permissions). The API-level branch lives only
 * here:
 * - API 31+: BLUETOOTH_SCAN (neverForLocation) and BLUETOOTH_CONNECT.
 * - API 26–30: ACCESS_FINE_LOCATION, and Location services must be on, or scans find nothing.
 *
 * App-scoped (owned by `OneRingApplication`); [MainActivity] attaches its launcher in `onCreate`.
 * - When that Activity is destroyed, its launcher is dropped, so nothing keeps the old Activity alive
 *   and a request with no Activity returns `Denied(permanently = false)` instead of crashing.
 * - After a rotation the new Activity attaches again, and a pending request completes from it.
 * - Requests are serialised; the result is read back from the system, not from the dialog's answer
 *   map (an interrupted request answers with an empty map).
 */
class AndroidBlePermissions(private val context: Context) : BlePermissions {
    private var launcher: ActivityResultLauncher<Array<String>>? = null
    private var activity = WeakReference<ComponentActivity>(null)
    private var pending: CompletableDeferred<Unit>? = null
    private val requests = Mutex()

    /** Which permissions the app has asked for before: no health data, just "asked: yes". */
    private val asked = context.getSharedPreferences("ble_permissions_asked", Context.MODE_PRIVATE)

    /** Call from `onCreate`, before the Activity is started (an ActivityResult rule). */
    fun attach(activity: ComponentActivity) {
        this.activity = WeakReference(activity)
        launcher = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            pending?.complete(Unit)
        }
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    // Only forget it if a newer Activity hasn't attached in the meantime (rotation).
                    if (this@AndroidBlePermissions.activity.get() === activity) {
                        launcher = null
                        this@AndroidBlePermissions.activity = WeakReference(null)
                    }
                }
            },
        )
    }

    override suspend fun ensureGranted(): PermissionResult = requests.withLock {
        val missing = missing()
        if (missing.isEmpty()) forgetAsked()
        if (missing.isNotEmpty()) {
            val rationaleBefore = canAskAgain(missing)
            val requestedBefore = missing.all { asked.getBoolean(it, false) }
            if (!request(missing.toTypedArray())) return@withLock PermissionResult.Denied(permanently = false)
            asked.edit { missing.forEach { putBoolean(it, true) } }
            val stillMissing = missing()
            if (stillMissing.isEmpty()) forgetAsked()
            if (stillMissing.isNotEmpty()) {
                val permanently = isPermanentDenial(rationaleBefore, canAskAgain(stillMissing), requestedBefore)
                return@withLock PermissionResult.Denied(permanently)
            }
        }
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !locationOn() -> PermissionResult.LocationOff
            !bluetoothOn() -> PermissionResult.BluetoothOff
            else -> PermissionResult.Granted
        }
    }

    /** Shows the system dialog; false when no Activity is attached (the app is in the background). */
    private suspend fun request(permissions: Array<String>): Boolean {
        val answered = CompletableDeferred<Unit>()
        pending = answered
        try {
            // Read the launcher on Main, where onDestroy clears it, so it can't vanish in between.
            val launched = withContext(Dispatchers.Main) {
                val launch = launcher ?: return@withContext false
                launchOrFalse(launch, permissions)
            }
            if (launched) answered.await()
            return launched
        } finally {
            pending = null
        }
    }

    /** An Activity finishing at this instant unregisters the launcher: treat it as "no Activity". */
    @Suppress("SwallowedException")
    private fun launchOrFalse(launch: ActivityResultLauncher<Array<String>>, permissions: Array<String>): Boolean =
        try {
            launch.launch(permissions)
            true
        } catch (e: IllegalStateException) {
            false
        }

    /** Once granted, a later revoke (by the user, or Android's unused-app reset) starts afresh. */
    private fun forgetAsked() {
        if (asked.all.isNotEmpty()) asked.edit { clear() }
    }

    private fun missing(): List<String> =
        required().filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    private fun canAskAgain(permissions: List<String>): Boolean {
        val current = activity.get() ?: return false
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

/**
 * Whether a denial is permanent, so the only fix is the system settings. Android only exposes
 * `shouldShowRequestPermissionRationale`, which is ambiguous on its own:
 * - after the denial it's true: the dialog can still be shown, not permanent
 * - it went from true to false on this denial: "don't ask again" just applied
 * - false before and after: permanent if we asked before (the system now denies without a dialog),
 *   otherwise a first denial or a dismissed dialog, which can still be asked again
 *
 * One case can't be told apart: a dialog dismissed (Back, or a tap outside) again after an earlier
 * request also reads false, false, asked before, so it counts as permanent. The settings still
 * fix it, and the next tap shows the dialog again. The flags are cleared once the permissions are
 * granted, so a later revoke isn't mistaken for a permanent denial.
 */
internal fun isPermanentDenial(rationaleBefore: Boolean, rationaleAfter: Boolean, requestedBefore: Boolean): Boolean =
    when {
        rationaleAfter -> false
        rationaleBefore -> true
        else -> requestedBefore
    }
