---
name: architecture
description: Where code belongs in The One Ring and how the modules and layers fit together (rust/ring-bridge, :core, :core-testing, :composeApp, :androidApp, iosApp), covering platform seams (Context-bound vs Activity-bound), AppPaths, the app-scoped AppContainer, SyncCoordinator, the RingCore session API, package layout and ADR triggers. Use when placing new code, adding a module, interface, dependency or layer, wiring objects, or writing an ADR.
---

# Architecture

The source of truth is `docs/adr/0003-module-structure-and-layering.md` and `docs/architecture.md`. This skill covers how to apply them.

## Modules
| Module | Owns | Must not |
|---|---|---|
| `rust/ring-bridge` | FFI surface over the open_oura/open_health crates | Export tier 3 commands; hold app logic |
| `:core` | `RingCore` facade, `ffi/` (bindings), seam interfaces + Context-level Android/iOS implementations, repositories, `SyncCoordinator`, domain, demo data | Depend on Compose or `:composeApp` |
| `:core-testing` | Fakes for every `:core` interface, synthetic data builders | Be a main (non-test) dependency |
| `:composeApp` | Screens, ViewModels, theme, nav shell, `AppContainer` | Import `…ffi.bindings`; call Android/iOS APIs |
| `:androidApp` | `OneRingApplication`, `MainActivity`, manifest, Activity-bound seams, WorkManager workers | Feature logic |
| `iosApp` (phase 4) | SwiftUI host, Info.plist | Feature logic |

## `:core` package layout (create folders as needed)
```
emirkuljanin.one.ring.core
├─ RingCore.kt          facade interface (queries + ring sessions)
├─ RingError.kt         our sealed error type (mapped from SyncException in ffi/)
├─ ffi/                 RustRingCore, RingSessionAdapter, mappers. The ONLY importer of ffi.bindings
├─ ble/                 RingTransport, ConnectedRing (+ androidMain/iosMain implementations)
├─ security/            KeyVault (+ implementations), Redact.kt
├─ log/                 Log interface, appLog() (debug builds only, redacted), NoLog, PhoneLog (+ AndroidLog, IosLog)
├─ settings/            DataStore Preferences under AppPaths.settingsDir:
│                       PairedRingStore (serial, peripheral ID, pairedAt, demo toggle),
│                       SyncStatusStore (last sync outcome + time, background runs)
├─ platform/            AppPaths, seams (BlePermissions, FileExporter, SecureScreen, PhoneNotifications), expect facts
├─ data/                JsonFormat, dto/, *Repository (interface + impl), SyncCoordinator
├─ domain/              model/, trends/, scoring/
└─ demo/                DemoRingCore, SyntheticSummary (see docs/product.md "Demo mode")
```
`:composeApp` uses `emirkuljanin.one.ring.ui.<feature>/` with `<Feature>UiState.kt`, `<Feature>ViewModel.kt` and `<Feature>Screen.kt`. Shared charts go in `ui/charts/`, and the shell in `ui/shell/`.

## Platform seams: where the implementation goes
1. Declare the **interface** in `core/src/commonMain/.../platform/` (or the feature package: `ble/`, `security/`).
2. Implement it:
   - **Needs only a `Context`** (or nothing): `core/src/androidMain`. Examples: `AndroidRingTransport(context)`, `AndroidKeyVault(context)`, the settings store.
   - **Needs an `Activity`** (`ActivityResultLauncher`, window flags, SAF): `:androidApp`. Examples:
     - `BlePermissions`: `suspend fun ensureGranted(): PermissionResult` (see ble-transport)
     - `FileExporter`: `suspend fun save(path): SaveResult` (`Saved`, `Cancelled`, `NoPicker`, `NotWritten`). `DataExporter` in `data/` turns it into an `ExportOutcome`
     - `SecureScreen`: `blocksScreenshots`, `protect(coverText)` and `release()` (counted; FLAG_SECURE on Android, a cover window on iOS), `copySecret(secret)` and `clearCopiedSecret()`

     The Activity registers its launchers in `onCreate` and attaches itself to an `ActivitySeams` holder, which the container hands out. If the Activity is recreated mid-request (rotation), the new Activity re-attaches, and the pending `CompletableDeferred` completes from the new launcher. On process death the request is lost: return `Cancelled`.
   - **Android framework services** (WorkManager scheduling and workers, notification channels) live in `:androidApp`, even though they only need a `Context`. Example: `PhoneNotifications` (`isAllowed`, `askToAllow`, `schedule`, `cancel`), which also needs the Activity to ask for permission.
   - **iOS:**
     - Logic seams (transport, Keychain, stores) go in `core/src/iosMain`, in Kotlin. So does `IosSecureScreen`: it opens a window of its own, so it needs nothing from the UI. `IosPhoneNotifications` is there for the same reason.
     - Seams that must **present UI** (document picker, share sheet) from the root `UIViewController` go in `composeApp/src/iosMain`, which plays the role `:androidApp` plays on Android. They get the root `UIViewController` from `MainViewController`, as `IosFileExporter` does.
     - Use Swift only if a Swift-only API forces it.
4. **Not built yet?** Add an `Unavailable<Name>` implementation in `core` commonMain (for example `UnavailableRingTransport`) that throws `RingError.NotBuiltYet("…")`. Make it the default constructor value in `AppContainer`. Production code never uses `:core-testing` fakes.
3. Shared UI calls the seam through its ViewModel. The ViewModel never touches platform APIs.

## Wiring (DI)
- `AppContainer(paths, isDebug, demo = isDebug, …)` already exists in `:composeApp`. Add each seam as a further constructor parameter, defaulting to its `Unavailable*` stub. The container builds the pure-code graph (repositories, `SyncCoordinator`, stores) from these parameters.
- **Android:** `OneRingApplication.container` (already built, lazy) creates the single `AppContainer`, and passes in the `core/androidMain` implementations. `:androidApp` depends on `:core` directly for that. `MainActivity` and Workers read it with `(application as OneRingApplication).container`. `App(container)` takes it as a parameter.
- **iOS:** `MainViewController.kt` builds it once (a top-level `lazy`).
- **Paths:** `AppPaths(dbPath, settingsDir, cacheDir)` is already injected by both entry points. Never use `expect` for paths.
- **ViewModels:** `viewModel { FooViewModel(container.fooRepository) }`.
- Moving to Koin needs an ADR. Consider it once `AppContainer` passes about 10 dependencies.

## Ring sessions (pair and sync)
`RingCore` gets session-level members whose signatures use only our types:
```kotlin
suspend fun pair(ring: ConnectedRing, existingKeyHex: String): PairResult  // non-null: store-first by type; toString() redacts
suspend fun sync(ring: ConnectedRing, dbPath: String, keyHex: String,
                 onProgress: (SyncProgress) -> Unit): SyncResult
```
`ffi/RingSessionAdapter.kt` does the bridging:
- it creates the binding `RingSession(BleWriter)`
- it collects `ring.frames` into `pushFrame`
- it sends writes through a single-consumer channel to `ring.write`
- it maps `PairReport`, `SyncReport` and `SyncException` to our types
- in `finally`, it calls `cancel` and closes the session

Repositories and `SyncCoordinator` call `RingCore`, never the bindings.

## Sync ownership
`SyncCoordinator` (`core/data`, app-scoped, created by `AppContainer`) is the only thing that runs a sync:
- a `Mutex`, so only one sync runs at a time, and `RingConnector` (one app-wide link gate), so a sync never shares the ring with the connection test or pairing
- `StateFlow<SyncState>` (stage, progress, last result, last success time)
- `suspend fun syncNow(trigger: Manual | AppOpened | Background, mayStartAgain)`. Cancelling a background caller stops its sync, unless the app joined it; cancelling a caller from the app doesn't. `mayStartAgain` is asked before the one new sync that follows when opening the app joined a sync that broke off: `AppShell` tells `OpenSync` whether the open screen needs the ring for itself

ViewModels, `OpenSync`, Android's worker and iOS's `BackgroundRefresh` call it. Nothing else connects to the ring for sync.

## ADR triggers (write one before coding)
- A new module or Gradle plugin.
- A library that adds native code, replaces an approach an ADR chose, or touches ring I/O, crypto or health-data storage (`docs/product.md` → Libraries).
- A toolchain pin change.
- A new tier 2 or 3 ring command.
- A change to where data or secrets live.
- Replacing Gobley (Plan B).

To write one:
1. Copy `docs/adr/0000-template.md` and give it the next free number.
2. Add a row to the index table.
3. Follow the editing rule in `docs/adr/README.md`: amend before the first commit, supersede after it, and fix factual errors any time.

## Enforcement
The layering, seam, fake and module-graph rules here are checked by the build (`:architecture-tests` and the root module-graph guard, ADR 0007). Keep the rules and this skill in step: a new structural convention gets a rule.

## Plan B awareness
Everything above `core/ffi` stays Gobley-agnostic. If Gobley is dropped (ADR 0002), only `ffi/` changes.
