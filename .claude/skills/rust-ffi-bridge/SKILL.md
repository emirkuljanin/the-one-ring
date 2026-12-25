---
name: rust-ffi-bridge
description: How to change the Rust crate rust/ring-bridge (UniFFI 0.29.4 exported through Gobley), covering when a Rust change is needed at all, new exports, Records/Errors/Objects, async with tokio, callback interfaces, mapping generated types in core/ffi, regenerating Kotlin bindings, cargo tests with a scripted BLE writer, MIT headers for ported code and bumping the upstream revs. Use for any Rust change, or when the Kotlin side needs data or a ring capability the core doesn't expose yet.
---

# Changing `rust/ring-bridge`

## First: is a Rust change needed?
Usually not. `summary_json` already carries nights, stages, vitals, SpO2, activity, battery and device data (`docs/data-model.md`). Change Rust only when:
- the data isn't in any existing query (check data-model.md **and** the upstream source it points to), or
- a new ring interaction is needed. That needs a tier from `docs/ring-safety.md`, and tier 2 or above needs the owner's approval first.

## Ground rules
- This is the **only** UniFFI crate. Gobley generates bindings for one crate per Gradle project (gobley#284).
- `uniffi = "=0.29.4"` matches Gobley 0.3.7. Rust 1.99.1 comes from `rust/rust-toolchain.toml`. Don't bump either (`toolchain-upgrade` skill).
- **No tier 3 commands, ever.** Tier 2 only after approval.
- Anything that talks to the ring after auth (including tier-0 reads like `battery`, which need auth) goes **inside a `RingSession` method that authenticates first**.
- Ported upstream code keeps the header `Derived from open_health crates/oura-core @ <rev>, MIT, (c) 2026 Thomas Marchand`.
- Field names: don't call a Record or Error field `message`, because it clashes with Kotlin `Throwable.message`. Use `detail`.

## Module map
- `lib.rs`: `setup_scaffolding!()`, `core_version`
- `error.rs`: `SyncError` (becomes Kotlin `SyncException`), and `auth_failure`, which tells a rejected key from a ring that didn't answer
- `key.rs`: key mint, parse and hex, plus the exports `mint_key_hex` and `is_valid_key_hex`
- `queries.rs`: synchronous read-only DB queries. JSON strings take `tz_offset_hours: f64`.
- `staging.rs`, `activity.rs`: what `summary_json` adds to or corrects in upstream's summary (docs/data-model.md). `staging.rs` also holds the count behind `asleep_signal_json`
- `session.rs`: `RingSession` (Object: `read_serial`, `pair`, `sync`, `cancel`, `push_frame`), `BleWriter` and `SyncProgressListener` (callback interfaces), `SyncReport`/`PairReport` (Records)
- `measurements.rs`: `RingSession.set_measurements` and `set_step_data` (tier 2, on or off), the tier 0 reads that `sync` uses, and the `Measurements`, `SwitchReport` and `StepDataReport` Records
- `live.rs`: `RingSession.measure_live` (tier 2: up to a minute of beats, then it puts the ring's mode back) and `finish_live`, `LiveHeartRateListener` (callback interface), `LiveReport` (Record)

## Patterns
```rust
// Blocking query. Kotlin wraps it in withContext(dispatcher). Never throws:
// failures come back as {"error": …}.
#[uniffi::export]
pub fn foo_json(db_path: String, tz_offset_hours: f64) -> String { /* … */ }

// Small typed result: prefer a Record over JSON for new, stable shapes
#[derive(Debug, uniffi::Record)]
pub struct RingInfo { pub serial: String, pub firmware: Option<String> }

// Session method: becomes a Kotlin suspend fun. Authenticate first, and honour cancel().
#[uniffi::export(async_runtime = "tokio")]
impl RingSession {
    pub async fn ring_info(&self, key_hex: String) -> Result<RingInfo, SyncError> {
        // let client = self.client(); client.authenticate(&key)…; tokio::select! on self.stop
    }
}
```
- Session methods reuse `self.client()` and the `tokio::select!` stop pattern from `sync`/`pair`.
- Callback interfaces are called from tokio threads.
- Never put the key in an error string, a `Debug` output (see `PairReport`'s manual `Debug`) or a progress message.

## The Kotlin side of a change
Generated code lands in `core/build/generated/uniffi/{commonMain,androidMain,nativeMain,…}/kotlin/emirkuljanin/one/ring/core/ffi/bindings/`. Nothing is checked in. Names become camelCase (`summary_json` becomes `summaryJson`, `tz_offset_hours: f64` becomes `tzOffsetHours: Double`).
- Map every generated type to our own type **inside `core/…/ffi/`** (`RustRingCore`, `RingSessionAdapter`, mappers).
- **The generated `PairReport` is a Kotlin `data class` whose `toString()` prints `keyHex`.** Convert it straight into our `PairResult` (with a redacting `toString()`), and never log, store or serialize the generated object.
- `SyncException` becomes `RingError` (`kmp-conventions` → Errors).
- Add the new member to `RingCore`, `RustRingCore`, `DemoRingCore` and `FakeRingCore` (in `:core-testing`).

Regenerate and compile:
```powershell
.\gradlew.bat :core:compileDebugKotlinAndroid
```

Gotcha: never set `strip = true` in a Cargo profile. It erases the `UNIFFI_META_*` symbols, and bindgen then silently generates nothing.

## Testing
- Run `cd rust; cargo test`. Every export gets a unit test in its file.
- Protocol paths: a scripted `BleWriter` (`ScriptedWriter`, `event_frame`, `summary_frame` in `session.rs` tests) plus `OuraClient::with_quiet(20ms)`.
- DB paths: `Store::open_in_memory()` or a temp-dir DB. Never a real ring DB.
- Run `cargo clippy --all-targets -- -D warnings` and `cargo fmt --check`.

## Upstream revs
open_oura and open_health revs are a **pair** (`docs/upstream.md`). Follow the update procedure there.
