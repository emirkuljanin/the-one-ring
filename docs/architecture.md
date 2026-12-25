# Architecture

The One Ring syncs an Oura Ring 5 directly over Bluetooth LE, with no Oura cloud. It stores everything on the phone and shows sleep, heart rate, HRV, SpO2, activity and trends, with our own scores.

## The big picture

```
┌───────────────────────── composeApp (commonMain) ─────────────────────────┐
│  Compose screens  →  ViewModels (StateFlow<UiState>)                       │
└───────────────────────────────────┬───────────────────────────────────────┘
                                    │ depends on interfaces only
┌───────────────────────────── core (commonMain) ───────────────────────────┐
│  Repositories  →  RingCore facade  →  Gobley bindings (…ffi.bindings)      │
│  domain/model, domain/scoring           │                                  │
│  RingTransport (interface)   KeyVault (interface)                          │
└──────────┬──────────────────────────────┼─────────────────────────────────┘
           │ androidMain / iosMain        │ JNA (Android) / cinterop (iOS)
┌──────────▼──────────┐        ┌──────────▼───────────────────────────────────┐
│ BluetoothGatt /     │ bytes  │ rust/ring-bridge (UniFFI 0.29.4)               │
│ CoreBluetooth       │◀──────▶│  RingSession: pair / sync over BleWriter       │
│ Keystore / Keychain │        │  queries: summary_json, hourly_hr_json, …      │
└─────────────────────┘        │        ↓ open_oura + open_health crates        │
                               │  oura-link · oura-protocol · oura-store (SQLite)│
                               │  oura-analysis · oura-summary                   │
                               └────────────────────────────────────────────────┘
```

## Sync data flow (phase 2+)
1. `SyncCoordinator` asks the platform transport to connect to the bonded ring. The transport subscribes to the notify characteristics `98ED0003`–`0006` and returns a `ConnectedRing`. The transport only moves bytes.
2. `RingCore.sync(ring, …)` is implemented in `core/ffi/RingSessionAdapter`. The adapter creates the binding `RingSession(writer)`, forwards every notification to `session.pushFrame(bytes)`, and sends every `writer.write(bytes)` to `ring.write`, which writes characteristic `98ED0002` with response.
3. `session.sync(dbPath, key, progress)` authenticates, aligns the clock and drains history into SQLite, checkpointing after each batch.
4. The repository reads `summary_json(dbPath, tzHours)`, decodes it into DTOs and maps those to domain models. The ViewModels then expose UI state.

## Where things live

| Concern | Location |
|---|---|
| Protocol, decoding, storage, metrics | Upstream Rust crates ([upstream.md](upstream.md)) |
| FFI surface | `rust/ring-bridge` |
| Kotlin ↔ Rust boundary | `core/.../core/ffi` (the only place that imports bindings) |
| BLE byte transport | `core/src/androidMain/.../ble`, `core/src/iosMain/.../ble` |
| Key storage | `KeyVault` implementations in androidMain and iosMain |
| Paired ring identity, settings | `core/.../settings/PairedRingStore` (DataStore) |
| Your details (weight, birth year, sex) | `core/.../settings/UserDetailsStore` (DataStore) |
| Sync orchestration | `core/.../data/SyncCoordinator` (app-scoped) |
| Reminders | `core/.../data/ReminderPlanner` (when), the `PhoneNotifications` seam (`:androidApp`, `core/src/iosMain`) |
| Activity-bound seams (permissions, file export, FLAG_SECURE) | `:androidApp` |
| Test fakes and synthetic data | `:core-testing` |
| Product defaults and screen specs | [product.md](product.md) |
| JSON → models | `core/.../data` |
| Our scores | `core/.../domain/scoring` ([scores.md](scores.md)) |
| Screens | `composeApp/.../ui/<feature>` |
| Tab bar | `composeApp/.../ui/shell/AppShell.kt`; the iPhone's glass one in `composeApp/src/iosMain/.../ui/shell` ([ADR 0011](adr/0011-glass-tab-bar.md)) |
| App wiring | `composeApp/.../ui/AppContainer.kt` |

## Decisions
See [adr/](adr/README.md).
