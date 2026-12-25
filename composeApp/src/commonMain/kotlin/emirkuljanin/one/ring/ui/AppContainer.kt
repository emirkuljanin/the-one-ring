package emirkuljanin.one.ring.ui

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTransport
import emirkuljanin.one.ring.core.ble.UnavailableRingTransport
import emirkuljanin.one.ring.core.data.AsleepSignalRepository
import emirkuljanin.one.ring.core.data.ConnectionTester
import emirkuljanin.one.ring.core.data.DataExporter
import emirkuljanin.one.ring.core.data.DefaultAsleepSignalRepository
import emirkuljanin.one.ring.core.data.DefaultConnectionTester
import emirkuljanin.one.ring.core.data.DefaultDataExporter
import emirkuljanin.one.ring.core.data.DefaultHeartRateRepository
import emirkuljanin.one.ring.core.data.DefaultLiveHeartRateMeter
import emirkuljanin.one.ring.core.data.DefaultMeasurementSwitcher
import emirkuljanin.one.ring.core.data.DefaultPairingRepository
import emirkuljanin.one.ring.core.data.DefaultStepDataSwitcher
import emirkuljanin.one.ring.core.data.DefaultSummaryRepository
import emirkuljanin.one.ring.core.data.DefaultSyncCoordinator
import emirkuljanin.one.ring.core.data.HeartRateRepository
import emirkuljanin.one.ring.core.data.LiveHeartRateMeter
import emirkuljanin.one.ring.core.data.MeasurementSwitcher
import emirkuljanin.one.ring.core.data.OpenSync
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.data.ReminderPlanner
import emirkuljanin.one.ring.core.data.RingSwitch
import emirkuljanin.one.ring.core.data.StepDataSwitcher
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.demo.DemoRingCore
import emirkuljanin.one.ring.core.demo.SwitchingRingCore
import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.ffi.RustRingCore
import emirkuljanin.one.ring.core.log.PhoneLog
import emirkuljanin.one.ring.core.log.appLog
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.platform.BackgroundRefreshSetting
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.FileExporter
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.platform.SecureScreen
import emirkuljanin.one.ring.core.platform.UnavailableBlePermissions
import emirkuljanin.one.ring.core.platform.UnavailableFileExporter
import emirkuljanin.one.ring.core.platform.UnavailablePhoneNotifications
import emirkuljanin.one.ring.core.platform.UnavailableSecureScreen
import emirkuljanin.one.ring.core.platform.appExpiresAt
import emirkuljanin.one.ring.core.platform.fileExists
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.security.UnavailableKeyVault
import emirkuljanin.one.ring.core.settings.SettingsStores
import emirkuljanin.one.ring.ui.reminders.reminderText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Manual dependency injection: the app's single object graph, **app-scoped**.
 * - Android: built once by `OneRingApplication` (so Activities and WorkManager workers share it).
 * - iOS: built once per process, by `MainViewController()` or a background sync.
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
 * @param demo whether [demoMode] is on while no ring is paired and the Device screen's "Demo data" switch
 *   is untouched (docs/product.md → Demo mode). It defaults to [isDebug].
 * @param ringTransport the BLE link: `AndroidRingTransport` or `IosRingTransport`.
 * @param keyVault `AndroidKeyVault` / `IosKeyVault`, passed in by the platform entry point.
 * @param realRingCore the Rust core. Demo mode wraps it in [ringCore]; Diagnostics' connection test
 *   always uses it, because it tests the real link.
 * @param blePermissions `AndroidBlePermissions` (Activity-bound, from `:androidApp`) or `IosBlePermissions`.
 * @param secureScreen protects the screen while the ring's key is visible: `AndroidSecureScreen` or `IosSecureScreen`.
 * @param fileExporter asks where an export goes: `AndroidFileExporter` or `IosFileExporter`.
 * @param backgroundPatience how long a background sync goes on trying to reach the ring. Zero, so one try, on iOS,
 *   where one try already takes all the time a run gets.
 * @param phoneNotifications plans the reminders: `AndroidPhoneNotifications` or `IosPhoneNotifications`.
 * @param backgroundRefreshSetting `IosBackgroundRefreshSetting`. Android has no such setting and leaves it out.
 * @param phoneLog the phone's log: `AndroidLog` or `IosLog`. Only debug builds write to it, through `appLog`.
 */
@Suppress("LongParameterList") // one per platform seam, always passed by name
@OptIn(ExperimentalTime::class)
class AppContainer(
    val paths: AppPaths,
    val isDebug: Boolean,
    demo: Boolean = isDebug,
    val clock: Clock = Clock.System,
    val timeZone: TimeZone = TimeZone.currentSystemDefault(),
    val realRingCore: RingCore = RustRingCore(),
    private val ringTransport: RingTransport = UnavailableRingTransport(),
    val keyVault: KeyVault = UnavailableKeyVault(),
    val blePermissions: BlePermissions = UnavailableBlePermissions(),
    val secureScreen: SecureScreen = UnavailableSecureScreen(),
    fileExporter: FileExporter = UnavailableFileExporter(),
    val phoneNotifications: PhoneNotifications = UnavailablePhoneNotifications(),
    val backgroundRefreshSetting: BackgroundRefreshSetting = BackgroundRefreshSetting { null },
    backgroundPatience: Duration = Duration.ZERO,
    phoneLog: PhoneLog = PhoneLog { _, _ -> },
) {
    /** Lives as long as the process: syncs and DataStore writes outlive any one screen. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStores(paths.settingsDir, appScope)

    /**
     * Synthetic data instead of the ring: the "Demo data" switch decides, or else [demo] until a ring is
     * paired. It can change while the app runs. Null for the first moments after a start, until the
     * settings are read: wait with `awaitKnown()` before loading or syncing anything.
     */
    val demoMode: StateFlow<Boolean?> =
        settings.pairedRing.settings.map { it.usesDemoData(byDefault = demo) }
            .stateIn(appScope, SharingStarted.Eagerly, null)

    /** The Rust core, or synthetic data while [demoMode] is on. */
    val ringCore: RingCore =
        SwitchingRingCore(realRingCore, DemoRingCore(realRingCore, clock, timeZone), isDemo = { demoMode.awaitKnown() })

    /** The transport behind one app-wide link gate: shared by sync, the connection test and pairing. */
    val ringConnector = RingConnector(ringTransport, patience = backgroundPatience)

    val summaryRepository: SummaryRepository = DefaultSummaryRepository(
        ringCore = ringCore,
        dbPath = paths.dbPath,
        databaseExists = { fileExists(paths.dbPath) },
        demoMode = demoMode,
        clock = clock,
        timeZone = timeZone,
        isPaired = { settings.pairedRing.read().ring != null },
        userDetails = { settings.userDetails.details.first() },
    )

    val heartRateRepository: HeartRateRepository =
        DefaultHeartRateRepository(ringCore, paths.dbPath, clock, timeZone)

    /** Diagnostics → "The ring's asleep signal". */
    val asleepSignalRepository: AsleepSignalRepository = DefaultAsleepSignalRepository(ringCore, paths.dbPath)

    val syncCoordinator: SyncCoordinator = DefaultSyncCoordinator(
        ringCore = ringCore,
        connector = ringConnector,
        keyVault = keyVault,
        pairedRingStore = settings.pairedRing,
        statusStore = settings.syncStatus,
        dbPath = paths.dbPath,
        demoMode = demoMode,
        databaseExists = { fileExists(paths.dbPath) },
        clock = clock,
        scope = appScope,
        log = appLog(phoneLog, isDebug),
        afterSync = { summaryRepository.refresh() },
    )

    /** Syncs by itself when the app is opened. `AppShell` tells it when. */
    val openSync = OpenSync(
        syncCoordinator = syncCoordinator,
        demoMode = demoMode,
        ringSettings = settings.pairedRing.settings,
        lastRingSyncAt = settings.syncStatus.lastRingSyncAt,
        clock = clock,
        scope = appScope,
    )

    /** When this install of the app stops opening, or null. It can't change while the app runs. */
    val appExpiresAt: Instant? by lazy { appExpiresAt() }

    /** Device → "Reminders". Android's `ReminderWorker` asks it whether a planned one is still right. */
    val reminderPlanner = ReminderPlanner(
        notifications = phoneNotifications,
        isOn = settings.reminders.isOn,
        demoMode = demoMode,
        ringSettings = settings.pairedRing.settings,
        lastRingSyncAt = settings.syncStatus.lastRingSyncAt,
        appExpiresAt = { appExpiresAt },
        textOf = ::reminderText,
        clock = clock,
        timeZone = timeZone,
    )

    /** Diagnostics → "Test connection": tier 0 over the real core and link, even in demo mode. */
    val connectionTester: ConnectionTester = DefaultConnectionTester(
        realCore = realRingCore,
        connector = ringConnector,
        pairedRingStore = settings.pairedRing,
    )

    private val ringSwitch = RingSwitch(
        connector = ringConnector,
        keyVault = keyVault,
        pairedRingStore = settings.pairedRing,
        isDemo = { demoMode.awaitKnown() },
        clock = clock,
        scope = appScope,
    )

    /** Device → "Measurements": enable and turn off (tier 2). Always the real core: it does nothing in demo mode. */
    val measurementSwitcher: MeasurementSwitcher = DefaultMeasurementSwitcher(realRingCore, ringSwitch)

    /** Device → "Step data": the same, for what the ring records about how the finger moves (tier 2). */
    val stepDataSwitcher: StepDataSwitcher = DefaultStepDataSwitcher(realRingCore, ringSwitch)

    /** Heart → "Live heart rate" (tier 2). With demo data it makes up the beats and connects to nothing. */
    val liveHeartRateMeter: LiveHeartRateMeter = DefaultLiveHeartRateMeter(
        ringCore = ringCore,
        connector = ringConnector,
        keyVault = keyVault,
        pairedRingStore = settings.pairedRing,
        isDemo = { demoMode.awaitKnown() },
        scope = appScope,
    )

    /** Holds a key while the user backs it up. In memory only. */
    val keyBackupTicket = KeyBackupTicket()

    /** Pairing, key backup and key import. Always the real core: demo mode refuses to pair. */
    val pairingRepository: PairingRepository = DefaultPairingRepository(
        realCore = realRingCore,
        connector = ringConnector,
        keyVault = keyVault,
        pairedRingStore = settings.pairedRing,
        ticket = keyBackupTicket,
        isDemo = { demoMode.awaitKnown() },
        clock = clock,
        scope = appScope,
    )

    private val defaultDataExporter = DefaultDataExporter(ringCore, fileExporter, paths, today = ::today)

    /** Device → "Data export". */
    val dataExporter: DataExporter = defaultDataExporter

    init {
        appScope.launch { defaultDataExporter.deleteLeftovers() }
        appScope.launch { reminderPlanner.keepPlanned() }
        // The first load, and a new one when the data source, the linked ring or the user's details change.
        // Screens only observe it.
        appScope.launch {
            combine(
                demoMode.filterNotNull(),
                settings.pairedRing.settings.map { it.ring?.serial },
                settings.userDetails.details,
            ) { demo, serial, details -> Triple(demo, serial, details) }
                .distinctUntilChanged()
                .collect { summaryRepository.refresh() }
        }
    }

    /** Today's local date, the anchor for "last night" and every trend window. */
    fun today(): LocalDate = clock.todayIn(timeZone)
}
