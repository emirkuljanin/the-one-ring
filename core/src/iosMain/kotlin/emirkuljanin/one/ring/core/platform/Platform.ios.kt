package emirkuljanin.one.ring.core.platform

import platform.UIKit.UIDevice

actual fun platformName(): String =
    UIDevice.currentDevice.let { "${it.systemName()} ${it.systemVersion}" }
