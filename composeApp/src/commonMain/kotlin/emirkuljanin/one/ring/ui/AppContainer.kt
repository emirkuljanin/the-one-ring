package emirkuljanin.one.ring.ui

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTransport
import emirkuljanin.one.ring.core.ble.UnavailableRingTransport
import emirkuljanin.one.ring.core.data.ConnectionTester
import emirkuljanin.one.ring.core.data.DefaultConnectionTester
import emirkuljanin.one.ring.core.data.DefaultSummaryRepository
import emirkuljanin.one.ring.core.data.DefaultSyncCoordinator
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.demo.DemoRingCore
import emirkuljanin.one.ring.core.ffi.RustRingCore
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.UnavailableBlePermissions
import emirkuljanin.one.ring.core.platform.fileExists
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.security.UnavailableKeyVault
import emirkuljanin.one.ring.core.settings.SettingsStores
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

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
 *
 * @param isDebug true in debug builds (Android `BuildConfig.DEBUG`, iOS `Platform.isDebugBinary`).
 *   It gates payload logging and the demo default.
 * @param demo synthetic data instead of the ring (docs/product.md → Demo mode). It defaults
 *   to [isDebug] until a ring is paired; `PairedRingStore` decides once pairing exists.
 * @param ringTransport the BLE link: `AndroidRingTransport` on Android, and `UnavailableRingTransport`
 *   on iOS until phase 4.
 * @param keyVault `AndroidKeyVault` / `IosKeyVault`, passed in by the platform entry point.
 * @param realRingCore the Rust core. Demo mode wraps it in [ringCore]; Diagnostics' connection test
 *   always uses it, because it tests the real link.
 * @param blePermissions `AndroidBlePermissions` (Activity-bound, from `:androidApp`).
 */
@OptIn(ExperimentalTime::class)
class AppContainer(
    val paths: AppPaths,
    val isDebug: Boolean,
    val demo: Boolean = isDebug,
    val clock: Clock = Clock.System,
    val timeZone: TimeZone = TimeZone.currentSystemDefault(),
    val realRingCore: RingCore = RustRingCore(),
    val ringCore: RingCore = if (demo) DemoRingCore(realRingCore, clock, timeZone) else realRingCore,
    private val ringTransport: RingTransport = UnavailableRingTransport(),
    val keyVault: KeyVault = UnavailableKeyVault(),
    val blePermissions: BlePermissions = UnavailableBlePermissions(),
) {
    /** Lives as long as the process: syncs and DataStore writes outlive any one screen. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStores(paths.settingsDir, appScope)

    /** The transport behind one app-wide link gate: shared by sync, the connection test and (later) pairing. */
    val ringConnector = RingConnector(ringTransport)

    val summaryRepository: SummaryRepository = DefaultSummaryRepository(
        ringCore = ringCore,
        dbPath = paths.dbPath,
        databaseExists = { demo || fileExists(paths.dbPath) },
        clock = clock,
        timeZone = timeZone,
    )

    val syncCoordinator: SyncCoordinator = DefaultSyncCoordinator(
        ringCore = ringCore,
        connector = ringConnector,
        keyVault = keyVault,
        pairedRingStore = settings.pairedRing,
        statusStore = settings.syncStatus,
        dbPath = paths.dbPath,
        isDemo = { demo },
        databaseExists = { fileExists(paths.dbPath) },
        clock = clock,
        scope = appScope,
        afterSync = { summaryRepository.refresh() },
    )

    /** Diagnostics → "Test connection": tier 0 over the real core and link, even in demo mode. */
    val connectionTester: ConnectionTester = DefaultConnectionTester(
        realCore = realRingCore,
        connector = ringConnector,
        pairedRingStore = settings.pairedRing,
    )

    /** Today's local date, the anchor for "last night" and every trend window. */
    fun today(): LocalDate = clock.todayIn(timeZone)
}
