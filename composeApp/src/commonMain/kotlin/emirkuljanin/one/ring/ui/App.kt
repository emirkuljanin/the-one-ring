package emirkuljanin.one.ring.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import emirkuljanin.one.ring.ui.status.CoreStatusScreen
import emirkuljanin.one.ring.ui.status.CoreStatusViewModel
import emirkuljanin.one.ring.ui.theme.OneRingTheme

/**
 * Root composable, shared by both platforms. The platform entry point owns the app-scoped
 * [container] and passes it in: `MainActivity` gets it from `OneRingApplication`, and
 * `MainViewController` builds it once.
 *
 * Phase 1 shows only the core-status screen. The first feature that adds a second screen
 * replaces this body with `AppShell(container)` (bottom nav: docs/product.md "App shell"),
 * and moves `CoreStatusScreen` under Device → Diagnostics.
 */
@Composable
fun App(container: AppContainer) {
    OneRingTheme {
        val viewModel = viewModel { CoreStatusViewModel(container.ringCore) }
        CoreStatusScreen(viewModel)
    }
}
