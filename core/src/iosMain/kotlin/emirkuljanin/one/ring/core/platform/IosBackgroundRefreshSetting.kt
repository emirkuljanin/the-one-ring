package emirkuljanin.one.ring.core.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSProcessInfo
import platform.Foundation.lowPowerModeEnabled
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundRefreshStatus

/** Low Power Mode comes first: it stops the runs whatever the setting says. */
class IosBackgroundRefreshSetting : BackgroundRefreshSetting {
    /** UIKit wants the main thread. */
    override suspend fun read(): BackgroundRefreshState = withContext(Dispatchers.Main) {
        if (NSProcessInfo.processInfo.lowPowerModeEnabled) {
            BackgroundRefreshState.LowPower
        } else {
            when (UIApplication.sharedApplication.backgroundRefreshStatus) {
                UIBackgroundRefreshStatus.UIBackgroundRefreshStatusAvailable -> BackgroundRefreshState.On
                UIBackgroundRefreshStatus.UIBackgroundRefreshStatusDenied -> BackgroundRefreshState.Off
                else -> BackgroundRefreshState.Restricted
            }
        }
    }
}
