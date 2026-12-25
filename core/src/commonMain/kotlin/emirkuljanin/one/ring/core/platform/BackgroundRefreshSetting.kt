package emirkuljanin.one.ring.core.platform

/** Whether the phone lets the app run by itself. */
enum class BackgroundRefreshState {
    On,

    /** The user can switch it on in the phone's settings. */
    Off,

    /** Something else decides, such as parental controls. */
    Restricted,

    /** Low Power Mode is on, which stops all of them. */
    LowPower,
}

/**
 * iOS's "Background App Refresh". Only the iPhone has it (`IosBackgroundRefreshSetting`), so the default where nothing
 * is wired, Android included, is null.
 */
fun interface BackgroundRefreshSetting {
    suspend fun read(): BackgroundRefreshState?
}
