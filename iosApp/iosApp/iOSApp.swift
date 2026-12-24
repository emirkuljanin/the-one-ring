import SwiftUI
import ComposeApp

/// iOS host: everything visible is the shared Compose UI from :composeApp.
/// Keep this file a thin shell (AGENTS.md → Layering). Feature code goes in Kotlin.
@main
struct iOSApp: App {
    /// iOS takes the handler for background sync only while the app is launching.
    init() {
        IosBackgroundSyncKt.startBackgroundSync()
    }

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
        }
    }
}

/// Wraps the Kotlin `MainViewController()` (composeApp/src/iosMain) for SwiftUI.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
