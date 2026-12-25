package emirkuljanin.one.ring.ui

import androidx.compose.runtime.Composable
import emirkuljanin.one.ring.ui.shell.AppShell
import emirkuljanin.one.ring.ui.shell.FloatingTabBar
import emirkuljanin.one.ring.ui.theme.OneRingTheme

/**
 * Root composable, shared by both platforms. The platform entry point owns the app-scoped
 * [container] and passes it in: `MainActivity` gets it from `OneRingApplication`, and
 * `MainViewController` builds it once. [floatingTabBar] is the phone's own tab bar, where it has one that fits.
 */
@Composable
fun App(container: AppContainer, floatingTabBar: FloatingTabBar? = null) {
    OneRingTheme {
        AppShell(container, floatingTabBar)
    }
}
