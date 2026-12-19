package emirkuljanin.one.ring.ui

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.ffi.RustRingCore
import emirkuljanin.one.ring.core.platform.AppPaths

/**
 * Manual dependency injection: the app's single object graph, **app-scoped**.
 * - Android: built once by `OneRingApplication` (so Activities and WorkManager workers share it).
 * - iOS: built once by `MainViewController()`.
 * Tests skip it and hand fakes straight to ViewModels.
 *
 * How to extend it (docs/adr/0003, the `architecture` skill):
 * - Pure-code pieces (repositories, `SyncCoordinator`, stores) are built here from [paths] and [ringCore].
 * - Platform seams (RingTransport, KeyVault, BlePermissions, FileExporter, SecureScreen…) become
 *   constructor parameters. Until a seam's real implementation exists, its default is the
 *   `Unavailable*` stub from `:core`, which throws `RingError.NotBuiltYet`. Never use a
 *   `:core-testing` fake here.
 * - Demo mode: when [demo] is true, [ringCore] becomes `DemoRingCore` (synthetic data; see
 *   docs/product.md "Demo mode"). The first feature that needs demo data creates `DemoRingCore`.
 *
 * @param isDebug true in debug builds (Android `BuildConfig.DEBUG`, iOS `Platform.isDebugBinary`).
 *   It gates payload logging and the demo default.
 * @param demo synthetic data instead of the ring. Defaults to [isDebug] until a ring is paired
 *   (`PairedRingStore` decides once it exists).
 */
class AppContainer(
    val paths: AppPaths,
    val isDebug: Boolean,
    val demo: Boolean = isDebug,
    val ringCore: RingCore = RustRingCore(),
)
