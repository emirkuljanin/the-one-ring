package emirkuljanin.one.ring.android

import android.app.Application
import androidx.work.WorkManager
import emirkuljanin.one.ring.core.ble.AndroidRingTransport
import emirkuljanin.one.ring.core.log.AndroidLog
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.security.AndroidKeyVault
import emirkuljanin.one.ring.ui.AppContainer
import java.io.File

/**
 * Owns the single, app-scoped [AppContainer], so Activities and WorkManager workers
 * ([RingSyncWorker], [ReminderWorker]) share one object graph and one `SyncCoordinator`.
 *
 * Android-only services (WorkManager scheduling, notification channels) are set up here or
 * in `:androidApp`. Implementations that need only a `Context` (transport, KeyVault, stores)
 * live in `core/src/androidMain`, and are constructed here and passed into [AppContainer].
 */
class OneRingApplication : Application() {
    /** App-scoped so a request survives rotation; [MainActivity] attaches its launcher. */
    val blePermissions: AndroidBlePermissions by lazy { AndroidBlePermissions(this) }

    /** App-scoped for the same reason: the protection must survive rotation. */
    val secureScreen: AndroidSecureScreen by lazy { AndroidSecureScreen(this) }

    /** App-scoped for the same reason: the answer may arrive after a rotation. */
    val fileExporter: AndroidFileExporter by lazy { AndroidFileExporter(this) }

    /** App-scoped for the same reason, and [ReminderWorker] shows reminders with it. */
    val phoneNotifications: AndroidPhoneNotifications by lazy { AndroidPhoneNotifications(this) }

    val container: AppContainer by lazy {
        AppContainer(
            paths = AppPaths(
                dbPath = File(filesDir, "ring.db").path,
                settingsDir = File(filesDir, "settings").apply { mkdirs() }.path,
                cacheDir = cacheDir.path,
            ),
            isDebug = BuildConfig.DEBUG,
            keyVault = AndroidKeyVault(this),
            ringTransport = AndroidRingTransport(this),
            blePermissions = blePermissions,
            secureScreen = secureScreen,
            fileExporter = fileExporter,
            phoneNotifications = phoneNotifications,
            backgroundPatience = RingSyncSchedule.CONNECT_PATIENCE,
            phoneLog = AndroidLog(),
        )
    }

    /** Also runs when WorkManager starts the process for a sync. [container] stays lazy. */
    override fun onCreate() {
        super.onCreate()
        RingSyncSchedule.enqueue(WorkManager.getInstance(this))
    }
}
