# The One Ring: guide for AI coding agents

A personal Kotlin Multiplatform app (Android + iOS) for an Oura Ring 5. It syncs **directly over BLE** with no Oura cloud, stores data locally, and shows sleep, HR, HRV, SpO2, activity and trends with **our own scores**. It is a portfolio piece in a **public** repo, and personal use only (no app stores).

This file is the single source of truth for every AI coding agent (Claude Code, Codex, Gemini CLI, Cursor, Copilot…), following the [AGENTS.md](https://agents.md) convention. `CLAUDE.md` only imports it.

**The owner is learning KMP.** When you make a KMP-specific choice (source sets, interfaces vs `expect`/`actual`, Gradle setup, Kotlin/Native interop, coroutines across FFI), explain it in a sentence or two in your reply.

## How to work here
- For any "add/build/show/make X" request, start with the **`add-feature` skill**. Skills are plain Markdown playbooks in `.claude/skills/<name>/SKILL.md`. Claude Code loads them as skills; other agents open and follow the file directly.
- **Don't ask the owner what a request means.** Resolve it with [`docs/product.md`](docs/product.md): screen specs, feature defaults and building ahead. Build it, then list your choices under "Decisions I made" in the reply.
- **Ask only at the hard stops** listed in `docs/product.md` → "When to ask":
  - tier 2 or 3 ring commands
  - the first real pairing (pairing day waits until both Android and iOS pairing are built: ADR 0004)
  - deleting or overwriting device data
  - changing a non-negotiable or an accepted ADR
  - new tools or pinned version bumps
  - tags, releases, or publishing anywhere other than this repo (commits and pushes to `main` are allowed: see "Git workflow")

## Non-negotiables
1. **Ring safety.** Never call, add or export a factory reset, DFU, firmware, flight-mode, soft-reset or `rdata_clear` command. Tier 2 commands (features, profile, capture modes) need the owner's approval. See `docs/ring-safety.md` and the `ring-safety` skill.
2. **The auth key** (16 bytes, 32 hex) is the only copy. It lives only in `KeyVault` (Keystore/Keychain).
   - Never commit, log, print, toast or put it in errors or analytics.
   - Never keep it in ViewModel state. The key-backup display rule is in the `ring-safety` skill.
3. **No real health data in git.** No `*.db`, captures, logs or real screenshots. Fixtures and demo data are synthetic. Run `gitleaks git --staged` before committing (`secrets-and-privacy` skill).
4. **No Oura proprietary assets or names.** No models, firmware, decompiled code or brand assets, and none of Oura's score names. Credit open_oura/open_health and keep their MIT notices.
5. **Pinned toolchain.** Don't bump Kotlin, AGP, CMP, Gobley, UniFFI, Rust or Gradle except through the `toolchain-upgrade` skill and with the owner's OK. Adding catalog libraries follows `docs/product.md` → Libraries.

## Repo map
```
rust/ring-bridge/   The only UniFFI crate (Rust). Ports open_health's oura-core glue. Pinned upstream revs.
core/               KMP library + Gobley.
                    RingCore facade; ffi/ is the only place that imports bindings.
                    ble/, security/, data/ (DTOs, repos, SyncCoordinator),
                    domain/ (models, trends, scoring), demo/, platform/
core-testing/       Fakes and synthetic data for tests. Test-only dependency.
architecture-tests/ Konsist + text rules that enforce this file. They run on every Android build (ADR 0007)
composeApp/         Compose UI, ViewModels, theme, navigation, AppContainer. iOS framework "ComposeApp"
androidApp/         Application (owns AppContainer), MainActivity, manifest, Activity-bound seams, workers
iosApp/             SwiftUI host + XcodeGen spec (project.yml). Built on GitHub Actions; see docs/ios.md
docs/               product.md (what to build), architecture.md, adr/, data-model.md (JSON field map),
                    scores.md (metrics, trends, scores), ring-safety.md, upstream.md, research/
.github/workflows/  android.yml: static, unit, ui, then build. ios.yml: test, then build (ADR 0008)
config/detekt/     detekt rules. scripts/: qa-gate.sh (QA gate). .claude/agents/: the review agents
```
Packages:
- `emirkuljanin.one.ring.core.*` (`:core`)
- `….core.testing` (`:core-testing`)
- `emirkuljanin.one.ring.ui.*` (`:composeApp`)
- `emirkuljanin.one.ring.android` (`:androidApp`)

Generated bindings live in `emirkuljanin.one.ring.core.ffi.bindings`. The app ID is `emirkuljanin.one.ring`.

## Layering (ADR 0003)
`Composable → ViewModel → Repository / SyncCoordinator → RingCore facade → bindings → Rust`
- Binding types (`RingSession`, `BleWriter`, `PairReport`, `SyncException`, …) never leave `core/…/ffi`. Map them to our own types there.
- Platform behaviour goes behind interfaces declared in `core` commonMain:
  - Context-only implementations go in `core/src/androidMain`.
  - Activity-bound ones (permissions, file pickers, FLAG_SECURE) go in `:androidApp`.
  - `expect`/`actual` is only for tiny pure facts.
- Paths come in as `AppPaths`, injected by the platform entry point.
- Blocking FFI runs on an injected dispatcher (default `Dispatchers.Default`), never on Main.
- `commonTest` can't load the native library (host JVM), so tests use fakes from `:core-testing`.

## Toolchain (pinned, see ADR 0002)
- Kotlin 2.4.21 · AGP 8.13.2 · Gradle 8.14.9 · CMP 1.11.1 (Material3 1.11.0-alpha07)
- Gobley 0.3.7 · UniFFI =0.29.4 · Rust 1.99.1 (`rust/rust-toolchain.toml`) · NDK 28.2.13676358
- compile/target SDK 36, minSdk 26 (API 26–30 use the legacy BLE permission path; see the ble-transport skill)
- JDK 21 for Gradle, downloaded through `gradle/gradle-daemon-jvm.properties`
- Libraries available in the catalog: coroutines, serialization, kotlinx-datetime, navigation-compose, DataStore Preferences, lifecycle, kotlinx-io
- Test and analysis tools in the catalog (ADR 0008): junit4, Robolectric, Roborazzi, compose ui-test, androidx ui-test-manifest; plugins detekt, Spotless (ktlint), Roborazzi

## Environment
- Development happens on **Windows 10**, with a **Pixel 7 Pro (Android 16, API 36.1)** and the emulator AVD `Pixel_7_Pro_34` (API 34, for demo mode).
- **iOS is built only by CI** (`ios.yml` on a macOS runner): tests, a simulator launch with a screenshot, and an unsigned `.ipa` the owner sideloads from Windows (`docs/ios.md`). Windows can't compile `iosMain`, Swift or Apple Rust targets, so push and read the CI log. Keep iOS code thin. A Mac is optional.
- `local.properties` (gitignored) holds `sdk.dir`. Cargo lives in `%USERPROFILE%\.cargo\bin`. Use PowerShell for Windows commands.
- The emulator has no BLE, so use **demo mode** there (`docs/product.md`). Real ring work needs the phone.
- Ask before installing any tool.

## Commands (the standard check, run all of them)
```powershell
cd rust; cargo fmt --check; cargo clippy --all-targets -- -D warnings; cargo test; cd ..
.\gradlew.bat spotlessCheck detekt :androidApp:lintDebug :core:testDebugUnitTest :androidApp:testDebugUnitTest :composeApp:verifyRoborazziDebug :androidApp:assembleDebug   # assemble also runs :architecture-tests
.\gradlew.bat spotlessApply                  # fix formatting
.\gradlew.bat :composeApp:recordRoborazziDebug   # re-record screenshot goldens after an intended UI change
.\gradlew.bat :androidApp:installDebug        # then check on the emulator (demo mode) or the phone
gitleaks git --staged                         # before every commit
```

## Enforcement (the build checks these rules: ADR 0007)
- **`:architecture-tests`** (Konsist) runs on every `assembleDebug`. It checks:
  - layering: bindings only in `core/ffi`, no platform APIs in commonMain, no fakes in production
  - ViewModel + UiState pairs, DTO shape, a fake for every `:core` interface, `actual` file naming, no `expect class`
  - logging through `core/log`
  - ring command tiers in Rust, store-first pairing, key redaction, no Oura score names, no real keys
  - toolchain pins, DTOs documented, ADR index complete
- The **module-graph guard** (root `build.gradle.kts`) fails the build on forbidden module dependencies.
- **Static analysis and UI tests** (ADR 0008): `spotlessCheck` (ktlint), `detekt`, Android Lint (`:androidApp:lintDebug`), and Compose UI and Roborazzi screenshot tests (`:composeApp:verifyRoborazziDebug`). CI runs them before building.
- The **pre-commit hook** (`.githooks/pre-commit`; enable it per clone with `git config core.hooksPath .githooks`) runs gitleaks and blocks data and key files.
- When a rule fails, **fix the code**. A new rule may be added when it encodes an existing guideline. **Relaxing or deleting a rule, or changing a pin in `ToolchainAndDocsTest`, needs the owner's OK** (hard stop).
- Rule sources: `architecture-tests/src/test/kotlin/.../architecture/`. Run them alone with `.\gradlew.bat :architecture-tests:test`.

## Definition of done
- [ ] The standard check passes
- [ ] Tests added: Rust unit tests; `commonTest` with `:core-testing` fakes; synthetic inline fixtures
- [ ] Layering respected, and no binding types outside `core/…/ffi`
- [ ] Docs updated as the change needs:
  - `data-model.md` for fields used
  - `scores.md` for metrics, trends and scores
  - `ring-safety.md` for ring commands
  - `product.md` for new defaults
  - an ADR for structural decisions
  - the README roadmap
- [ ] Privacy: no key, no real data, gitleaks clean
- [ ] UI checked on the emulator in demo mode. BLE or ring changes checked on the phone, or flagged as untested on hardware
- [ ] Reply lists **Decisions I made**, what was verified and what wasn't, and the KMP notes

## Git workflow
- **Commits:** a precise title line, then a blank line and a few short `- ` bullets of what was added or changed. **No `Co-Authored-By` or other attribution trailers.** The author is `Emir Kuljanin <emirkuljanin@gmail.com>` (set in this repo's local git config). Never use another email.
- **Pre-push QA is mandatory for agents** (`pre-push-qa` skill, `docs/qa.md`, ADR 0008). It runs the checks, then the `qa-reviewer` and `code-analyzer` agents; fixes critical and major findings; and asks the owner about minor findings and suggestions (mode `ask`). A Claude Code hook blocks `git push` until HEAD has a recorded pass. Never bypass it.
- **Commits need the git hooks on.** In Claude Code, any command that mentions commit or push is blocked unless `core.hooksPath` is `.githooks`. Enabling it is a one-time owner step per clone: `git config core.hooksPath .githooks`. If it's off, stop and ask the owner.
- **Pushing to `main` is allowed** once QA has passed. The gitleaks pre-commit hook must pass too. Never use `--no-verify`, force-push or rewrite pushed history.
- **Fixing a failing GitHub build is in scope, with no need to ask.** Read the failed job log (`gh run view <id> --log-failed`), fix the root cause, push, and confirm the next run. Don't relax an architecture rule or a pin to make it pass (hard stop).
- Repo: https://github.com/emirkuljanin/the-one-ring (public). CI: `android.yml` (ubuntu) and `ios.yml` (macOS).

## Glossary
- **Key backup:** showing or copying the ring auth key once, so the owner can store it in a password manager.
- **Data export:** writing `ring.db` to a user-chosen file with `backup_database`. It never includes the key.
- **Auto Backup:** Android's cloud backup. Disabled (`allowBackup=false`).
- **Day:** a wake date (`wake_ymd`).
- **Main sleep:** the longest sleep with 3 h or more in bed for that wake date.
- **Demo mode:** synthetic data instead of the ring.

## Skills (playbooks in `.claude/skills/<name>/SKILL.md`)
| Skill | Use when |
|---|---|
| `add-feature` | **Start here** for any new feature. It runs the end-to-end checklist |
| `pre-push-qa` | **Before every push**: checks, the two review agents, fixes, owner decisions, the gate record |
| `architecture` | Placing code, seams, wiring, `AppContainer`, writing an ADR |
| `kmp-conventions` | Shared Kotlin: source sets, coroutines, serialization, time, errors, iOS interop |
| `rust-ffi-bridge` | Changing `rust/ring-bridge`, ring sessions, regenerating bindings |
| `ble-transport` | Android BluetoothGatt or iOS CoreBluetooth transport, permissions, bonding |
| `ring-safety` | Anything that sends a ring command; pairing; key handling |
| `secrets-and-privacy` | Key storage, logging and redaction, fixtures, screenshots, export |
| `health-data-and-scoring` | Summary JSON, metrics, trends, scores |
| `compose-ui` | Screens, nav shell, charts, demo-mode previews, sync UI |
| `testing` | Fakes, fixtures, commands, CI, the hardware checklist |
| `toolchain-upgrade` | Pinned version bumps, Gobley issues, Plan B |
| `release-and-readme` | Versioning, changelog, README, screenshots |

## Status (update when it changes)
- **Phase 1 is done on Android and iOS.** `core_version()` renders on the Android emulator (2026-12-18) and on the iOS simulator in CI (2026-12-19). Both CI workflows are green.
- **Next: the rest of phase 2.** Background sync (WorkManager), and an `enable_measurements` export (tier 2, needs approval). The pairing flow is built but has never run against the ring: that waits for pairing day (ADR 0004). The session API, `SyncCoordinator`, `KeyVault`, the settings stores and the summary screen exist.
- **Built so far** (check this before building prerequisites):
  - **Exists:**
    - Rust `ring-bridge`: queries, `mint_key_hex`, `RingSession` (`read_serial`, `pair`, `sync`)
    - `RingCore`: `coreVersion`, `summaryJson`, `quickSummaryJson`, `mintKeyHex`, `isValidKeyHex`, and the session members `readSerial`, `pair(ring, existingKeyHex: String)` (non-null: store-first by type), `sync`. `RustRingCore` bridges sessions through `ffi/RingSessionAdapter` (`runRingSession`, `SyncException` → `RingError`)
    - `DemoRingCore` + `SyntheticSummary` (demo mode; debug builds start in it): demo `sync` walks the stages, demo `pair` refuses, `DemoConnectedRing`
    - the data path: `SummaryDto`/`NightDto`/`NightMetricsDto`, `Summary`/`Night` with main-sleep selection, and `SummaryRepository` (`SummaryState`, missing-DB and no-data handling)
    - sync: `SyncCoordinator` / `DefaultSyncCoordinator` (`core/data`: mutex, join, connects through `RingConnector`, `SyncState`, `SyncOutcome`, `SyncStage`, `SyncTrigger`, last sync from `quick_summary_json`), refreshing the summary after a success
    - BLE: `ble/RingTransport` + `ConnectedRing` + `TransportError` (`RingTarget.Remembered(peripheralId)` / `Nearby`; a dropped link maps to `RingError.Interrupted`), `ble/RingConnector` + `RingLinkGate` (one app-wide link; a second caller gets busy; a build rule keeps it the only caller of `connect`), the shared link pieces in commonMain (`OuraGatt` UUIDs and scan rules, `RingLinkState`, and `GattOpQueue`: one GATT op at a time, callbacks matched to their kind, sticky link loss, busy retry), `AndroidRingTransport` (`GattLink`: 0003 required plus the other notify channels when present, subscribe waits 60 s, 133/257 reconnects, `frames` ends on disconnect), `IosRingTransport` (`IosBluetooth`: the one lazily created `CBCentralManager` and its serial queue; `IosGattLink`; `CoreBluetoothErrors` and `BluetoothState` in commonMain), BLE manifest permissions, and the `platform/BlePermissions` seam (`AndroidBlePermissions` in `:androidApp`, attached by `MainActivity`; `IosBlePermissions` in `:core`)
    - Diagnostics → "Test connection" (tier 0): `data/ConnectionTester` over the real core (even in demo mode), `ConnectionTestViewModel` + card
    - seams: `UnavailableRingTransport`, `UnavailableKeyVault`, `UnavailableBlePermissions`, `UnavailableSecureScreen` stubs, `security/KeyVault` (`AndroidKeyVault`: Keystore AES-GCM; `IosKeyVault`: Keychain), `security/Redact.kt`
    - pairing: `data/PairingRepository` (`DefaultPairingRepository`: find → confirm → store-first install, key import, key backup; always the real core, refuses in demo mode), `security/KeyBackupTicket`, the screens `ui/pairing/` and `ui/key/` (backup and import), the `platform/SecureScreen` seam (`AndroidSecureScreen` in `:androidApp`), and shared Bluetooth messages in `ui/bluetooth/`
    - the runtime demo switch: `demo/SwitchingRingCore`, `AppContainer.demoMode` (null until the settings are read: use `awaitKnown()`), and "Demo data" on the Device screen
    - settings: `settings/SettingsStores` (DataStore files under `AppPaths.settingsDir`): `PairedRingStore` (ring, demo override, `keyNeedsBackup`) and `SyncStatusStore` (last run)
    - the nav shell (`ui/shell/AppShell`, 6 tabs, type-safe routes): Today has the "last night" card and pull-to-refresh; Device has the Sync card (button, stage, last sync, last result, pull-to-refresh), Pair ring, Ring key, the Demo data switch, Coming soon cards and Diagnostics; the other tabs are Coming soon
    - `RingError`, `JsonFormat`, `AppPaths`
    - `AppContainer(paths, isDebug, demo, clock, timeZone, realRingCore, ringTransport, keyVault, blePermissions, secureScreen)` with `appScope`, `settings`, `demoMode`, `ringCore`, `keyBackupTicket`, `pairingRepository`, `summaryRepository`, `syncCoordinator`, `ringConnector`, `connectionTester`; owned by `OneRingApplication` (passes `AndroidKeyVault`, `AndroidRingTransport`, `AndroidBlePermissions`, `AndroidSecureScreen`) and `MainViewController` (passes `IosKeyVault`, `IosRingTransport`, `IosBlePermissions`)
    - `App(container)` hosting `AppShell`. The screen templates are `ui/status/`, `ui/today/` and `ui/device/`
    - the `:core-testing` module: `FakeRingCore`, `FakeRingTransport`/`FakeConnectedRing`, `FakeKeyVault`, `FakePairedRingStore`, `FakeSyncStatusStore`, `FakeSyncCoordinator`, `FakeBlePermissions`, `FakeConnectionTester`, `FakeSummaryRepository`, `FakePairingRepository`, `FakeSecureScreen`, `syntheticSummaryJson`, `FIXTURE_TODAY`
    - catalog entries for navigation-compose, kotlinx-datetime, kotlinx-io and DataStore (all in use)
    - `:architecture-tests` (Konsist, 21 rules) wired into `preBuild`, the module-graph guard and the gitleaks pre-commit hook (ADR 0007)
    - the QA process (ADR 0008): `pre-push-qa` skill, `.claude/agents/qa-reviewer.md` and `code-analyzer.md`, the gate hook (`scripts/qa-gate.sh`), Spotless/ktlint, detekt, Android Lint, and Robolectric + Roborazzi UI and screenshot tests (`composeApp/src/androidUnitTest`)
    - the serialization plugin on `:composeApp`
  - **Not yet:**
    - `hourlyHrJson`, `Log` (unknown sync progress tags are dropped until it exists)
    - real tab icons (text glyphs for now)
    - the `FileExporter` seam and its `Unavailable*` stub, and the iOS `SecureScreen` (iOS uses the `Unavailable` stub: no screen protection, and Copy says it can't)
    - background sync (WorkManager)
    - the iOS transport on a real iPhone: CI compiles it and tests the shared parts, but the simulator has no Bluetooth
    - the Android transport past the bond. "Test connection" on the Pixel (2026-12-22) proved scan, connect, MTU, discovery and the bond request on the real ring. Notify channels, `read_serial` and frames stay untested on hardware until pairing day
  - The first feature that needs a missing piece builds it to spec (`docs/product.md` → Building ahead).
- **Hardware state:**
  - The ring is **still paired with the official Oura app**: not reset, no self-pairing key.
  - The Pixel 7 Pro (API 36.1) is the test phone, plugged in over USB when the owner is testing; check `adb devices` first. The app is installed on it. Running "Test connection" (tier 0) on it is allowed.
  - Check the Pixel's date before any sync, because a sync sets the ring's clock from the phone (on 2026-12-22 it was months behind).
  - The Pixel is not bonded to the ring: the owner cancelled the pairing dialog during "Test connection".
  - On-device sync tests are impossible until pairing day. Never suggest resetting the ring before then.
- **Pairing day is deferred** (ADR 0004, decision d). The ring stays on the official Oura app until both the Android and the iOS pairing flows exist. Build and verify everything against demo mode and fakes. On pairing day the owner resets the ring, both phones bond, one pairs, and the other imports the key.
