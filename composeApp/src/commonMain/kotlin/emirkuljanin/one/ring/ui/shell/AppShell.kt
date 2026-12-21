package emirkuljanin.one.ring.ui.shell

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import emirkuljanin.one.ring.ui.AppContainer
import emirkuljanin.one.ring.ui.device.DeviceScreen
import emirkuljanin.one.ring.ui.device.DeviceViewModel
import emirkuljanin.one.ring.ui.status.ConnectionTestViewModel
import emirkuljanin.one.ring.ui.status.CoreStatusScreen
import emirkuljanin.one.ring.ui.status.CoreStatusViewModel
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

private data class Tab(
    val route: Any,
    val label: String,
    val glyph: String,
)

// Text glyphs stand in for icons until the design tokens and icon set land in phase 3.
private val tabs = listOf(
    Tab(TodayRoute, "Today", "◎"),
    Tab(SleepRoute, "Sleep", "☾"),
    Tab(HeartRoute, "Heart", "♥\uFE0E"), // \uFE0E = text style, not the red emoji
    Tab(Spo2Route, "SpO2", "O₂"),
    Tab(ActivityRoute, "Activity", "↗"),
    Tab(DeviceRoute, "Device", "⚙\uFE0E"),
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
                        selected = current?.hierarchy?.any { it.hasRoute(tab.route::class) } == true,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Text(tab.glyph) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(navController, startDestination = TodayRoute, modifier = Modifier.padding(padding)) {
            composable<TodayRoute> {
                TodayScreen(
                    viewModel {
                        TodayViewModel(container.summaryRepository, container.syncCoordinator, container::today)
                    },
                    isDemo = container.demo,
                )
            }
            composable<SleepRoute> { ComingSoonScreen("Sleep", "Hypnogram and a 14-night chart") }
            composable<HeartRoute> { ComingSoonScreen("Heart", "Resting HR and HRV trends") }
            composable<Spo2Route> { ComingSoonScreen("SpO2", "Overnight curve and a 30-night trend") }
            composable<ActivityRoute> { ComingSoonScreen("Activity", "Steps and calories") }
            composable<DeviceRoute> {
                DeviceScreen(
                    viewModel {
                        DeviceViewModel(container.syncCoordinator, container.demo, container.clock, container.timeZone)
                    },
                    onDiagnostics = { navController.navigate(DiagnosticsRoute) },
                )
            }
            composable<DiagnosticsRoute> {
                CoreStatusScreen(
                    viewModel { CoreStatusViewModel(container.ringCore) },
                    viewModel { ConnectionTestViewModel(container.blePermissions, container.connectionTester) },
                )
            }
        }
    }
}
