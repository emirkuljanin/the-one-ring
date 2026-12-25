package emirkuljanin.one.ring.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.LifecycleResumeEffect
import emirkuljanin.one.ring.core.ble.IosBluetooth
import emirkuljanin.one.ring.core.ble.IosRingTransport
import emirkuljanin.one.ring.core.log.IosLog
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.platform.IosBackgroundRefreshSetting
import emirkuljanin.one.ring.core.platform.IosBlePermissions
import emirkuljanin.one.ring.core.platform.IosPhoneNotifications
import emirkuljanin.one.ring.core.platform.IosSecureScreen
import emirkuljanin.one.ring.core.platform.excludeFromBackup
import emirkuljanin.one.ring.core.security.IosKeyVault
import emirkuljanin.one.ring.ui.shell.glassTabBar
import emirkuljanin.one.ring.ui.theme.LocalReduceMotion
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIViewController
import kotlin.experimental.ExperimentalNativeApi

/** What system screens, such as the document picker, are shown on. */
private var rootViewController: UIViewController? = null

/**
 * Built once per process: the iOS side of "AppContainer is app-scoped". The screen or a background sync
 * (`IosBackgroundSync.kt`) comes first.
 */
@OptIn(ExperimentalNativeApi::class)
internal val container: AppContainer by lazy {
    val support = directory(NSApplicationSupportDirectory)
    excludeFromBackup(support) // health data and personal details; tried again at every start
    val bluetooth = IosBluetooth() // shared by both; creating it doesn't touch Bluetooth or ask for permission
    AppContainer(
        paths = AppPaths(
            dbPath = "$support/ring.db",
            settingsDir = directory(NSApplicationSupportDirectory, "settings"),
            cacheDir = directory(NSCachesDirectory),
        ),
        isDebug = Platform.isDebugBinary,
        ringTransport = IosRingTransport(bluetooth),
        keyVault = IosKeyVault(),
        blePermissions = IosBlePermissions(bluetooth),
        secureScreen = IosSecureScreen(),
        fileExporter = IosFileExporter { rootViewController },
        phoneNotifications = IosPhoneNotifications(),
        backgroundRefreshSetting = IosBackgroundRefreshSetting(),
        phoneLog = IosLog(),
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun directory(kind: NSSearchPathDirectory, child: String? = null): String {
    val base = NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String
    val path = if (child == null) base else "$base/$child"
    NSFileManager.defaultManager.createDirectoryAtPath(
        path,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    return path
}

/** iOS entry point. The SwiftUI host in iosApp/ (phase 4) wraps this view controller. */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    val tabBar = glassTabBar()
    return ComposeUIViewController {
        // Read again when the app comes back: iOS has the switch in its Settings and in Control Center.
        var reduceMotion by remember { mutableStateOf(UIAccessibilityIsReduceMotionEnabled()) }
        LifecycleResumeEffect(Unit) {
            reduceMotion = UIAccessibilityIsReduceMotionEnabled()
            onPauseOrDispose { }
        }
        CompositionLocalProvider(LocalReduceMotion provides reduceMotion) { App(container, tabBar) }
    }.also { rootViewController = it }
}
