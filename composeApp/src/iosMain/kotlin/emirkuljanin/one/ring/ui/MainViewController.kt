package emirkuljanin.one.ring.ui

import androidx.compose.ui.window.ComposeUIViewController
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.security.IosKeyVault
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIViewController
import kotlin.experimental.ExperimentalNativeApi

/** Built once per process: the iOS side of "AppContainer is app-scoped". */
@OptIn(ExperimentalNativeApi::class)
private val container: AppContainer by lazy {
    val support = directory(NSApplicationSupportDirectory)
    AppContainer(
        paths = AppPaths(
            dbPath = "$support/ring.db",
            settingsDir = directory(NSApplicationSupportDirectory, "settings"),
            cacheDir = directory(NSCachesDirectory),
        ),
        isDebug = Platform.isDebugBinary,
        keyVault = IosKeyVault(),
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
fun MainViewController(): UIViewController = ComposeUIViewController { App(container) }
