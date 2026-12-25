package emirkuljanin.one.ring.ui.shell

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import emirkuljanin.one.ring.core.data.OpenSync
import emirkuljanin.one.ring.core.data.ReminderPlanner
import emirkuljanin.one.ring.ui.AppContainer
import emirkuljanin.one.ring.ui.activity.ActivityScreen
import emirkuljanin.one.ring.ui.activity.ActivityViewModel
import emirkuljanin.one.ring.ui.details.DetailsScreen
import emirkuljanin.one.ring.ui.details.DetailsViewModel
import emirkuljanin.one.ring.ui.device.DeviceNavigation
import emirkuljanin.one.ring.ui.device.DeviceScreen
import emirkuljanin.one.ring.ui.device.DeviceViewModel
import emirkuljanin.one.ring.ui.export.ExportViewModel
import emirkuljanin.one.ring.ui.heart.HeartScreen
import emirkuljanin.one.ring.ui.heart.HeartViewModel
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateViewModel
import emirkuljanin.one.ring.ui.key.KeyBackupScreen
import emirkuljanin.one.ring.ui.key.KeyBackupViewModel
import emirkuljanin.one.ring.ui.key.KeyImportScreen
import emirkuljanin.one.ring.ui.key.KeyImportViewModel
import emirkuljanin.one.ring.ui.measurements.MeasurementsViewModel
import emirkuljanin.one.ring.ui.measurements.StepDataViewModel
import emirkuljanin.one.ring.ui.pairing.PairingScreen
import emirkuljanin.one.ring.ui.pairing.PairingViewModel
import emirkuljanin.one.ring.ui.reminders.RemindersViewModel
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.tab_activity
import emirkuljanin.one.ring.ui.resources.tab_device
import emirkuljanin.one.ring.ui.resources.tab_heart
import emirkuljanin.one.ring.ui.resources.tab_sleep
import emirkuljanin.one.ring.ui.resources.tab_spo2
import emirkuljanin.one.ring.ui.resources.tab_today
import emirkuljanin.one.ring.ui.ring.RingStatusViewModel
import emirkuljanin.one.ring.ui.sleep.SleepScreen
import emirkuljanin.one.ring.ui.sleep.SleepViewModel
import emirkuljanin.one.ring.ui.spo2.Spo2Screen
import emirkuljanin.one.ring.ui.spo2.Spo2ViewModel
import emirkuljanin.one.ring.ui.status.AsleepSignalViewModel
import emirkuljanin.one.ring.ui.status.BackgroundWakeViewModel
import emirkuljanin.one.ring.ui.status.ConnectionTestViewModel
import emirkuljanin.one.ring.ui.status.CoreStatusScreen
import emirkuljanin.one.ring.ui.status.CoreStatusViewModel
import emirkuljanin.one.ring.ui.status.SyncRunViewModel
import emirkuljanin.one.ring.ui.today.TodayNavigation
import emirkuljanin.one.ring.ui.today.TodayScreen
import emirkuljanin.one.ring.ui.today.TodayViewModel
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// Type-safe navigation routes (navigation-compose 2.9, KMP). Destinations follow
// docs/product.md → App shell. Diagnostics lives under Device.
@Serializable object TodayRoute

@Serializable object SleepRoute

@Serializable object HeartRoute

@Serializable object Spo2Route

/** [day] is the day to start on, like "2026-12-17". Without it the tab starts on today. */
@Serializable data class ActivityRoute(val day: String? = null)

@Serializable object DeviceRoute

@Serializable object DiagnosticsRoute

@Serializable object PairingRoute

@Serializable object KeyBackupRoute

@Serializable object KeyImportRoute

@Serializable object DetailsRoute

private data class Tab(
    val route: Any,
    val label: StringResource,
    val icon: ImageVector,
    /** Screens opened from this tab: it stays highlighted on them. */
    val children: List<Any> = emptyList(),
) {
    fun owns(destination: NavDestination): Boolean = (children + route).any { destination.hasRoute(it::class) }
}

private val tabs = listOf(
    Tab(TodayRoute, Res.string.tab_today, TabIcons.Today),
    Tab(SleepRoute, Res.string.tab_sleep, TabIcons.Sleep),
    Tab(HeartRoute, Res.string.tab_heart, TabIcons.Heart),
    Tab(Spo2Route, Res.string.tab_spo2, TabIcons.Spo2),
    Tab(ActivityRoute(), Res.string.tab_activity, TabIcons.Activity),
    Tab(
        DeviceRoute,
        Res.string.tab_device,
        TabIcons.Device,
        children = listOf(DiagnosticsRoute, PairingRoute, KeyBackupRoute, KeyImportRoute, DetailsRoute),
    ),
)

/** Screens that need the link to the ring themselves. A trip to the password manager must not cost them the link. */
private val screensUsingTheRing = listOf(PairingRoute, KeyBackupRoute, KeyImportRoute)

/**
 * The bottom-nav app shell: the six tabs, and the screens opened from Device. With a [floatingTabBar] the screens go on
 * under the bar, and each of them ends with room for it (`clearOfTabBar`).
 */
@Composable
fun AppShell(container: AppContainer, floatingTabBar: FloatingTabBar? = null) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val current = backStackEntry?.destination
    val selected = tabs.indexOfFirst { tab -> current?.hierarchy?.any(tab::owns) == true }
    val items = tabs.map { TabBarItem(stringResource(it.label), it.icon) }
    val openTab = { index: Int -> navController.openTab(tabs[index].route) }

    // In landscape the notch is at a side, and an iPhone reports it on both.
    val barsAndNotch = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    Scaffold(
        contentWindowInsets = barsAndNotch,
        bottomBar = {
            if (floatingTabBar != null) {
                floatingTabBar(items, selected, openTab)
            } else {
                MaterialTabBar(items, selected, openTab, barsAndNotch)
            }
        },
    ) { bars ->
        val floating = floatingTabBar != null
        val padding = if (floating) bars.withoutBottom() else bars
        // Consumed, so a screen's imePadding() adds only what the keyboard covers above Material's bar. A floating bar
        // takes nothing here: clearOfTabBar() weighs it against the keyboard.
        val insets = Modifier.padding(padding).consumeWindowInsets(padding)
        val barSpace = if (floating) bars.calculateBottomPadding() else 0.dp
        CompositionLocalProvider(LocalTabBarSpace provides barSpace) {
            Screens(container, navController, insets)
        }
        SyncWhenOpened(container.openSync, navController)
        PlanRemindersWhenOpened(container.reminderPlanner)
    }
}

/** Every screen of the app, one at a time. */
@Composable
private fun Screens(container: AppContainer, navController: NavHostController, modifier: Modifier) {
    NavHost(navController, startDestination = TodayRoute, modifier = modifier) {
        composable<TodayRoute> {
            val demoMode by container.demoMode.collectAsStateWithLifecycle()
            TodayScreen(
                viewModel {
                    TodayViewModel(container.summaryRepository, container.syncCoordinator, today = container::today)
                },
                isDemo = demoMode == true,
                navigation = TodayNavigation(
                    onSleep = { navController.openTabAfresh(SleepRoute) },
                    onHeart = { navController.openTabAfresh(HeartRoute) },
                    onSpo2 = { navController.openTabAfresh(Spo2Route) },
                    onActivity = { navController.openTabAfresh(ActivityRoute(it?.toString())) },
                ),
            )
        }
        composable<SleepRoute> {
            val demoMode by container.demoMode.collectAsStateWithLifecycle()
            SleepScreen(
                viewModel {
                    SleepViewModel(
                        container.summaryRepository,
                        createSavedStateHandle(),
                        container.timeZone,
                        today = container::today,
                    )
                },
                isDemo = demoMode == true,
            )
        }
        composable<HeartRoute> {
            val demoMode by container.demoMode.collectAsStateWithLifecycle()
            HeartScreen(
                viewModel {
                    HeartViewModel(
                        container.summaryRepository,
                        container.heartRateRepository,
                        isDemo = { container.demoMode.value },
                        today = container::today,
                    )
                },
                viewModel {
                    LiveHeartRateViewModel(
                        container.liveHeartRateMeter,
                        container.blePermissions,
                        container.demoMode,
                        container.settings.pairedRing.settings,
                        container.clock,
                        container.timeZone,
                    )
                },
                isDemo = demoMode == true,
            )
        }
        composable<Spo2Route> {
            val demoMode by container.demoMode.collectAsStateWithLifecycle()
            Spo2Screen(
                viewModel {
                    Spo2ViewModel(
                        container.summaryRepository,
                        container.settings.pairedRing.settings,
                        container.timeZone,
                        today = container::today,
                    )
                },
                isDemo = demoMode == true,
            )
        }
        composable<ActivityRoute> { entry ->
            val startOn = entry.toRoute<ActivityRoute>().day?.let(LocalDate::parse)
            val demoMode by container.demoMode.collectAsStateWithLifecycle()
            ActivityScreen(
                viewModel {
                    ActivityViewModel(
                        container.summaryRepository,
                        createSavedStateHandle(),
                        startOn,
                        today = container::today,
                    )
                },
                isDemo = demoMode == true,
            )
        }
        composable<DeviceRoute> {
            DeviceScreen(
                viewModel {
                    DeviceViewModel(
                        container.syncCoordinator,
                        container.demoMode,
                        container.settings.pairedRing,
                        container.clock,
                        container.timeZone,
                    )
                },
                viewModel {
                    RingStatusViewModel(container.summaryRepository, container.clock, container.timeZone)
                },
                viewModel {
                    ExportViewModel(container.dataExporter, container.demoMode, container.summaryRepository.state)
                },
                viewModel {
                    MeasurementsViewModel(
                        container.measurementSwitcher,
                        container.blePermissions,
                        container.demoMode,
                        container.settings.pairedRing.settings,
                        container.timeZone,
                    )
                },
                viewModel {
                    StepDataViewModel(
                        container.stepDataSwitcher,
                        container.blePermissions,
                        container.demoMode,
                        container.settings.pairedRing.settings,
                        container.timeZone,
                    )
                },
                viewModel {
                    RemindersViewModel(
                        container.settings.reminders,
                        container.phoneNotifications,
                        container.appExpiresAt,
                        container.timeZone,
                        container::today,
                    )
                },
                navigation = DeviceNavigation(
                    onPair = { navController.open(PairingRoute) },
                    onBackUpKey = { navController.open(KeyBackupRoute) },
                    onImportKey = { navController.open(KeyImportRoute) },
                    onDetails = { navController.open(DetailsRoute) },
                    onDiagnostics = { navController.open(DiagnosticsRoute) },
                ),
            )
        }
        composable<DiagnosticsRoute> {
            CoreStatusScreen(
                viewModel { CoreStatusViewModel(container.ringCore) },
                viewModel { SyncRunViewModel(container.settings.syncStatus, container.clock, container.timeZone) },
                viewModel { ConnectionTestViewModel(container.blePermissions, container.connectionTester) },
                viewModel {
                    AsleepSignalViewModel(
                        container.summaryRepository,
                        container.asleepSignalRepository,
                        isDemo = { container.demoMode.value },
                    )
                },
                viewModel {
                    BackgroundWakeViewModel(
                        container.settings.backgroundWakes,
                        container.backgroundRefreshSetting,
                        container.clock,
                        container.timeZone,
                    )
                },
            )
        }
        composable<DetailsRoute> {
            DetailsScreen(
                viewModel { DetailsViewModel(container.settings.userDetails, container::today) },
                onDone = navController::backToDevice,
            )
        }
        keyAndPairingScreens(container, navController)
    }
}

@Composable
private fun MaterialTabBar(items: List<TabBarItem>, selected: Int, onSelect: (Int) -> Unit, insets: WindowInsets) {
    val names = items.map { it.name }
    NavigationBar(windowInsets = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) {
        items.forEachIndexed { index, item ->
            NavigationBarItem(
                selected = index == selected,
                onClick = { onSelect(index) },
                icon = { Icon(item.icon, contentDescription = null) }, // the label names it
                label = { TabLabel(item.name, names) },
            )
        }
    }
}

/**
 * Runs at every start: the app was opened, or came back to the front. [OpenSync] decides whether a sync is due.
 * It also hears of every screen that opens, right away, so a later sync can keep off the pairing and key screens.
 * Call it **after** the `NavHost`: only that restores the screen that was open, after the phone was turned or
 * Android had ended the app.
 */
@Composable
private fun SyncWhenOpened(openSync: OpenSync, navController: NavController) {
    LifecycleStartEffect(openSync, navController) {
        val listener = NavController.OnDestinationChangedListener { _, shown, _ ->
            openSync.onScreenShown(needsRing = screensUsingTheRing.any { shown.hasRoute(it::class) })
        }
        // Adding it also reports the screen that is open now. At every start, not once: Android can put the app
        // on top of itself, and the other one reported its own screens meanwhile.
        navController.addOnDestinationChangedListener(listener)
        openSync.onAppOpened()
        onStopOrDispose { navController.removeOnDestinationChangedListener(listener) }
    }
}

/** At every start too, on any screen: the user may come back from allowing notifications in the phone's settings. */
@Composable
private fun PlanRemindersWhenOpened(planner: ReminderPlanner) {
    LifecycleStartEffect(planner) {
        planner.planAgain()
        onStopOrDispose { }
    }
}

/** Opens a tab as it was left: same day or night, same place on the page. */
private fun NavController.openTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Opens a tab from a card on Today: forgets how it was left, so it starts on what the card shows. */
private fun NavController.openTabAfresh(route: Any) {
    clearBackStack(route::class)
    openTab(route)
}

/** Opens a screen on top of a tab. A double tap opens it once. */
private fun NavController.open(route: Any) = navigate(route) { launchSingleTop = true }

private fun NavController.backToDevice() {
    popBackStack<DeviceRoute>(inclusive = false)
}

/** Device → pairing, key backup and key import. All three may show or take the ring's key. */
private fun NavGraphBuilder.keyAndPairingScreens(container: AppContainer, navController: NavController) {
    composable<PairingRoute> {
        PairingScreen(
            viewModel {
                PairingViewModel(
                    container.pairingRepository,
                    container.blePermissions,
                    container.syncCoordinator,
                    container.settings.pairedRing,
                    container.keyBackupTicket,
                    container.demoMode,
                )
            },
            container.keyBackupTicket,
            container.secureScreen,
            onImportKey = { navController.open(KeyImportRoute) },
            onClose = navController::backToDevice,
        )
    }
    composable<KeyBackupRoute> {
        KeyBackupScreen(
            viewModel { KeyBackupViewModel(container.pairingRepository, container.keyBackupTicket) },
            container.keyBackupTicket,
            container.secureScreen,
            onDone = navController::backToDevice,
        )
    }
    composable<KeyImportRoute> {
        KeyImportScreen(
            viewModel { KeyImportViewModel(container.pairingRepository, container.blePermissions) },
            container.secureScreen,
            onDone = navController::backToDevice,
        )
    }
}
