package emirkuljanin.one.ring.ui.shell

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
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
import emirkuljanin.one.ring.ui.key.KeyBackupScreen
import emirkuljanin.one.ring.ui.key.KeyBackupViewModel
import emirkuljanin.one.ring.ui.key.KeyImportScreen
import emirkuljanin.one.ring.ui.key.KeyImportViewModel
import emirkuljanin.one.ring.ui.pairing.PairingScreen
import emirkuljanin.one.ring.ui.pairing.PairingViewModel
import emirkuljanin.one.ring.ui.sleep.SleepScreen
import emirkuljanin.one.ring.ui.sleep.SleepViewModel
import emirkuljanin.one.ring.ui.spo2.Spo2Screen
import emirkuljanin.one.ring.ui.spo2.Spo2ViewModel
import emirkuljanin.one.ring.ui.status.ConnectionTestViewModel
import emirkuljanin.one.ring.ui.status.CoreStatusScreen
import emirkuljanin.one.ring.ui.status.CoreStatusViewModel
import emirkuljanin.one.ring.ui.status.SyncRunViewModel
import emirkuljanin.one.ring.ui.today.TodayScreen
import emirkuljanin.one.ring.ui.today.TodayViewModel
import kotlinx.serialization.Serializable

// Type-safe navigation routes (navigation-compose 2.9, KMP). Destinations follow
// docs/product.md → App shell. Diagnostics lives under Device.
@Serializable object TodayRoute

@Serializable object SleepRoute

@Serializable object HeartRoute

@Serializable object Spo2Route

@Serializable object ActivityRoute

@Serializable object DeviceRoute

@Serializable object DiagnosticsRoute

@Serializable object PairingRoute

@Serializable object KeyBackupRoute

@Serializable object KeyImportRoute

@Serializable object DetailsRoute

private data class Tab(
    val route: Any,
    val label: String,
    val glyph: String,
    /** Screens opened from this tab: it stays highlighted on them. */
    val children: List<Any> = emptyList(),
) {
    fun owns(destination: NavDestination): Boolean = (children + route).any { destination.hasRoute(it::class) }
}

// Text glyphs stand in for icons until the design tokens and icon set land in phase 3.
private val tabs = listOf(
    Tab(TodayRoute, "Today", "◎"),
    Tab(SleepRoute, "Sleep", "☾"),
    Tab(HeartRoute, "Heart", "♥\uFE0E"), // \uFE0E = text style, not the red emoji
    Tab(Spo2Route, "SpO2", "O₂"),
    Tab(ActivityRoute, "Activity", "↗"),
    Tab(
        DeviceRoute,
        "Device",
        "⚙\uFE0E",
        children = listOf(DiagnosticsRoute, PairingRoute, KeyBackupRoute, KeyImportRoute, DetailsRoute),
    ),
)

/** On one line at every text size: a name that is too wide gets smaller, because a broken word is hard to read. */
@Composable
private fun TabLabel(name: String) = Text(
    name,
    maxLines = 1,
    softWrap = false,
    autoSize = TextAutoSize.StepBased(
        minFontSize = 6.sp,
        maxFontSize = LocalTextStyle.current.fontSize,
        stepSize = 0.5.sp,
    ),
)

/** The bottom-nav app shell. Tabs that aren't built yet show a "Coming soon" placeholder. */
@Composable
fun AppShell(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val current = backStackEntry?.destination

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current?.hierarchy?.any(tab::owns) == true,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text(tab.glyph) },
                        label = { TabLabel(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        // Consumed, so a screen's imePadding() adds only what the keyboard covers above the tab bar.
        val insets = Modifier.padding(padding).consumeWindowInsets(padding)
        NavHost(navController, startDestination = TodayRoute, modifier = insets) {
            composable<TodayRoute> {
                val demoMode by container.demoMode.collectAsStateWithLifecycle()
                TodayScreen(
                    viewModel {
                        TodayViewModel(container.summaryRepository, container.syncCoordinator, today = container::today)
                    },
                    isDemo = demoMode == true,
                )
            }
            composable<SleepRoute> {
                val demoMode by container.demoMode.collectAsStateWithLifecycle()
                SleepScreen(
                    viewModel {
                        SleepViewModel(container.summaryRepository, container.timeZone, today = container::today)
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
                    isDemo = demoMode == true,
                )
            }
            composable<Spo2Route> {
                val demoMode by container.demoMode.collectAsStateWithLifecycle()
                Spo2Screen(
                    viewModel {
                        Spo2ViewModel(container.summaryRepository, container.timeZone, today = container::today)
                    },
                    isDemo = demoMode == true,
                )
            }
            composable<ActivityRoute> {
                val demoMode by container.demoMode.collectAsStateWithLifecycle()
                ActivityScreen(
                    viewModel { ActivityViewModel(container.summaryRepository, today = container::today) },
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
                        ExportViewModel(container.dataExporter, container.demoMode, container.summaryRepository.state)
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
