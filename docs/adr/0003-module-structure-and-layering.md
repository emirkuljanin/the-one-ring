# 0003. Module structure and layering

- Status: Accepted (amended 2026-12-18, before the first commit, after the guideline dry run)
- Date: 2026-12-18

## Context
We want:
- maximum shared code
- a thin platform layer, since iOS can't be compiled on Windows
- UI edits that don't trigger Rust builds
- testable logic without a ring or the native library
- an easy future move to AGP 9 and Kotlin 2.5, which deprecates `androidTarget` inside KMP application modules

## Decision

### Modules
| Module | Kind | Contents |
|---|---|---|
| `rust/ring-bridge` | Rust crate | The only UniFFI crate ([0001](0001-rust-core-bridge-crate.md)) |
| `:core` | KMP library (`com.android.library` + Gobley) | Generated bindings (in `ffi/` only), `RingCore` facade, platform-seam interfaces, repositories, `SyncCoordinator`, domain models, scoring, demo data |
| `:core-testing` | KMP library, **test-only dependency** | Fakes for every `:core` interface, plus synthetic data builders. KMP has no `testFixtures`, so this replaces them |
| `:composeApp` | KMP library | Compose UI, ViewModels, navigation, theme, `AppContainer`. Exported as the `ComposeApp` iOS framework |
| `:androidApp` | `com.android.application` | `OneRingApplication` (owns the app-scoped `AppContainer`), `MainActivity`, manifest, permissions, WorkManager workers, and the Activity-bound platform seams |
| `iosApp/` | Xcode project (phase 4) | SwiftUI host for `MainViewController()` and the iOS platform seams |

### Layer rule
Each layer calls only the one below it:
```
UI (Composable) → ViewModel → Repository / SyncCoordinator → RingCore facade → generated bindings → Rust
                                                              ↘ RingTransport (platform BLE bytes) ↗
```
- Generated binding types live in package **`emirkuljanin.one.ring.core.ffi.bindings`**. They are imported only inside `core/…/core/ffi/`, which maps them to our own types: results, errors and progress. That includes `RingSession`, `BleWriter`, `PairReport` and `SyncException`.
- `RingCore` exposes ring sessions as plain Kotlin. Session-level members such as `pair(ring: ConnectedRing, …)` and `sync(ring: ConnectedRing, …)` are implemented in `ffi/` by an adapter that bridges `ConnectedRing` to `BleWriter` and `pushFrame`.

### Platform seams
Behaviour lives behind **interfaces** declared in `core` commonMain and injected through `AppContainer`. Where each implementation lives depends on what it needs:

| Needs | Implemented in | Examples |
|---|---|---|
| Only a `Context` (or nothing) on Android | `core/src/androidMain` | `AndroidRingTransport`, `AndroidKeyVault`, settings store |
| An `Activity` (result launchers, window flags) | `:androidApp` | `BlePermissions`, `FileExporter` (SAF), `SecureScreen` (FLAG_SECURE) |
| Android framework services (WorkManager, notification channels) | `:androidApp` | `RingSyncWorker`, scheduling |
| iOS logic | `core/src/iosMain` (Kotlin) | CoreBluetooth transport, Keychain, stores |
| iOS UI presentation (needs the root `UIViewController`) | `composeApp/src/iosMain` | Document picker, share sheet |
| Not built yet | an `Unavailable*` stub in `core` commonMain that throws `RingError.NotBuiltYet` | Production default until the real implementation exists |

`expect`/`actual` is only for tiny pure facts, such as `platformName()`.

**Paths** are injected, not `expect`ed. The platform entry point builds `AppPaths(dbPath, settingsDir, cacheDir)` and passes it to `AppContainer`:
- Android: `filesDir/ring.db`
- iOS: `Application Support/ring.db`

### Other rules
- **Lifetime:** `AppContainer` is app-scoped. On Android it's owned by `OneRingApplication`, so Activities and Workers share it. Sync is owned by `SyncCoordinator` (app scope, a single mutex), not by a ViewModel.
- **Threading:** blocking FFI calls run on an injected dispatcher (default `Dispatchers.Default`), never on Main.

## Consequences
- Fakes in `:core-testing` make nearly all logic testable in `commonTest` without a ring.
- iOS-only code stays small: the BLE transport, Keychain, the document picker and paths.
- Moving to AGP 9 changes only the plugin setup of the KMP library modules.

## Alternatives considered
- **A single `composeApp` module:** simpler, but every UI edit would re-run cargo, and the AGP 9 migration would be harder.
- **`expect class` BLE transports:** harder to fake in tests, and Swift can't provide the `actual`.
- **Fakes in `core/src/commonTest`:** other modules' tests can't see them.
