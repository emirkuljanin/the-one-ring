# What exists

Check this before building a prerequisite, and update it with every feature. The current phase, the next step and the hardware state are in [`AGENTS.md`](../AGENTS.md) → Status.

## Exists
- Rust `ring-bridge`: queries, `mint_key_hex`, `RingSession` (`read_serial`, `pair`, `sync`)
- `RingCore`: `coreVersion`, `summaryJson`, `hourlyHrJson`, `quickSummaryJson`, `mintKeyHex`, `isValidKeyHex`, and the session members `readSerial`, `pair(ring, existingKeyHex: String)` (non-null: store-first by type), `sync`. `RustRingCore` bridges sessions through `ffi/RingSessionAdapter` (`runRingSession`, `SyncException` → `RingError`)
- `DemoRingCore` + `SyntheticSummary` and `SyntheticHeartRate` (demo mode; debug builds start in it): demo `sync` walks the stages, demo `pair` refuses, `DemoConnectedRing`
- the data path: `SummaryDto`/`NightDto`/`NightMetricsDto`, `Summary`/`Night` with main-sleep selection, and `SummaryRepository` (`SummaryState`, missing-DB and no-data handling)
- sync: `SyncCoordinator` / `DefaultSyncCoordinator` (`core/data`: mutex, join, connects through `RingConnector`, `SyncState`, `SyncOutcome`, `SyncStage`, `SyncTrigger`, last sync from `quick_summary_json`), refreshing the summary after a success
- background sync (Android): `RingSyncWorker` and `RingSyncSchedule` in `:androidApp` (WorkManager, `ring-sync`, scheduled in `OneRingApplication.onCreate`), and Diagnostics → "Last sync run" (`SyncRunViewModel` + card). Seen skipping in demo mode on the emulator; a real background sync is untested on hardware until pairing day
- BLE: `ble/RingTransport` + `ConnectedRing` + `TransportError` (`RingTarget.Remembered(peripheralId, bondedOnly)` / `Nearby`; a dropped link maps to `RingError.Interrupted`), `ble/RingConnector` + `RingLinkGate` (one app-wide link; a second caller gets busy; a build rule keeps it the only caller of `connect`), the shared link pieces in commonMain (`OuraGatt` UUIDs and scan rules, `RingLinkState`, and `GattOpQueue`: one GATT op at a time, callbacks matched to their kind, sticky link loss, busy retry), `AndroidRingTransport` (`GattLink`: 0003 required plus the other notify channels when present, subscribe waits 60 s, 133/257 reconnects, `frames` ends on disconnect), `IosRingTransport` (`IosBluetooth`: the one lazily created `CBCentralManager` and its serial queue; `IosGattLink`; `CoreBluetoothErrors` and `BluetoothState` in commonMain), BLE manifest permissions, and the `platform/BlePermissions` seam (`AndroidBlePermissions` in `:androidApp`, attached by `MainActivity`; `IosBlePermissions` in `:core`)
- Diagnostics → "Test connection" (tier 0): `data/ConnectionTester` over the real core (even in demo mode), `ConnectionTestViewModel` + card
- seams: `UnavailableRingTransport`, `UnavailableKeyVault`, `UnavailableBlePermissions`, `UnavailableSecureScreen` stubs, `security/KeyVault` (`AndroidKeyVault`: Keystore AES-GCM; `IosKeyVault`: Keychain), `security/Redact.kt`
- pairing: `data/PairingRepository` (`DefaultPairingRepository`: find → confirm → store-first install, key import, key backup; always the real core, refuses in demo mode), `security/KeyBackupTicket`, the screens `ui/pairing/` and `ui/key/` (backup and import), the `platform/SecureScreen` seam (`AndroidSecureScreen` in `:androidApp`; `IosSecureScreen` in `:core`, with the shared `ScreenCover` deciding when to cover the app), and shared Bluetooth messages in `ui/bluetooth/`
- the runtime demo switch: `demo/SwitchingRingCore`, `AppContainer.demoMode` (null until the settings are read: use `awaitKnown()`), and "Demo data" on the Device screen
- settings: `settings/SettingsStores` (DataStore files under `AppPaths.settingsDir`): `PairedRingStore` (ring, demo override, `keyNeedsBackup`) and `SyncStatusStore` (last run)
- the nav shell (`ui/shell/AppShell`, 6 tabs, type-safe routes): Today has the "last night", "heart vs usual", SpO2 and activity cards and pull-to-refresh; Device has the Sync card (button, stage, last sync, last result, pull-to-refresh), Pair ring, Ring key, the Demo data switch, Coming soon cards and Diagnostics; every tab is built. Today still has a Coming soon card for our recovery score
- the Sleep screen (`ui/sleep/`): night picker, totals, hypnogram and the 14-night stacked bars. Its parts are reusable: `ui/charts/` (`HypnogramChart`, `BarsChart`), `LocalStageColors` in the theme, `Hypnogram`/`StageMinutes` in `domain/model`, `nightWindow` in `domain/trends`, and shared labels in `ui/components/NightLabels.kt`
- the Heart screen (`ui/heart/`): resting HR and HRV as 30-night lines over the usual range, and today by the hour. Reusable for temperature: `metricTrend` and `TrendChart` in `ui/components/MetricTrend.kt`, `nightlyTrend`, `NightMetric` and `Baseline` in `domain/trends`, `LineWithBandChart` and `RangeBarsChart` in `ui/charts/`, `UsualComparison` in `ui/components/UsualLabels.kt`, and `ChartCard`
- the SpO2 screen (`ui/spo2/`): last night's average and overnight curve, the 30-night trend, and an explainer when the ring doesn't measure SpO2 (turning it on isn't built: tier 2). Reusable: `OvernightCurveChart`, `hourTicks` in `ui/components/NightAxis.kt`, `TimedValue`/`stretches()` in `domain/model`
- the Activity screen (`ui/activity/`): steps, calories, distance and movement by the hour for any of the last 14 days, and the 14-day steps bars. Reusable: `DayPicker`/`DayPickerRow` in `ui/components/` (shared with Sleep), `ActivityDay` in `domain/model`, `countLabel`.
- Your details (`ui/details/`, Device → "Your details"): weight, birth year and sex for the calories. `UserDetailsStore` in `core/settings`, `Person` in `domain/model`, `Summary.caloriesFor` (ADR 0009). On a real database only the Rust tests cover it so far
- `RingError`, `JsonFormat`, `AppPaths`
- `AppContainer(paths, isDebug, demo, clock, timeZone, realRingCore, ringTransport, keyVault, blePermissions, secureScreen)` with `appScope`, `settings`, `demoMode`, `ringCore`, `keyBackupTicket`, `pairingRepository`, `summaryRepository`, `heartRateRepository`, `syncCoordinator`, `ringConnector`, `connectionTester`; owned by `OneRingApplication` (passes `AndroidKeyVault`, `AndroidRingTransport`, `AndroidBlePermissions`, `AndroidSecureScreen`) and `MainViewController` (passes `IosKeyVault`, `IosRingTransport`, `IosBlePermissions`, `IosSecureScreen`)
- `App(container)` hosting `AppShell`. The screen templates are `ui/status/`, `ui/today/`, `ui/sleep/`, `ui/spo2/`, `ui/activity/` and `ui/device/`
- the `:core-testing` module: `FakeRingCore`, `FakeRingTransport`/`FakeConnectedRing`, `FakeKeyVault`, `FakePairedRingStore`, `FakeSyncStatusStore`, `FakeSyncCoordinator`, `FakeBlePermissions`, `FakeConnectionTester`, `FakeSummaryRepository`, `FakeHeartRateRepository`, `FakePairingRepository`, `FakeSecureScreen`, `syntheticSummaryJson`, `FIXTURE_TODAY`
- catalog entries for navigation-compose, kotlinx-datetime, kotlinx-io, DataStore and WorkManager (all in use)
- `:architecture-tests` (Konsist, 21 rules) wired into `preBuild`, the module-graph guard and the gitleaks pre-commit hook (ADR 0007)
- the QA process (ADR 0008): `pre-push-qa` skill, `.claude/agents/qa-reviewer.md` and `code-analyzer.md`, the gate hook (`scripts/qa-gate.sh`), Spotless/ktlint, detekt, Android Lint, and Robolectric + Roborazzi UI and screenshot tests (`composeApp/src/androidUnitTest`)
- the agent helpers: the session checkpoint (`scripts/checkpoint.sh`, a SessionStart hook that prints the local `.claude/checkpoint.md`) and the path-scoped reminders in `.claude/rules/`
- the serialization plugin on `:composeApp`

## Not yet
- `Log` (unknown sync progress tags are dropped until it exists)
- real tab icons (text glyphs for now)
- the `FileExporter` seam and its `Unavailable*` stub
- the iOS transport on a real iPhone: CI compiles it and tests the shared parts, but the simulator has no Bluetooth
- the iOS key protection on a real iPhone: CI only compiles `IosSecureScreen`. The app-switcher cover, the recording cover and the expiring copy need a check by hand (`testing` skill)
- the Android transport past the bond. "Test connection" on the Pixel (2026-12-22) proved scan, connect, MTU, discovery and the bond request on the real ring. Notify channels, `read_serial` and frames stay untested on hardware until pairing day

The first feature that needs a missing piece builds it to spec (`docs/product.md` → Building ahead).
