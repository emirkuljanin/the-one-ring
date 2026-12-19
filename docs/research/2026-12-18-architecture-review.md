# Architecture review (2026-12-18)

> **Historical note (2026-12-18):** this is the pre-scaffold research snapshot. Where it disagrees with CLAUDE.md, `docs/` or the ADRs, those win. For example, minSdk is now 26, not 31.

This is an independent review of the original plan, made before scaffolding. The sources were read-only clones of:
- open_health @ `febcdf3` (2026-12-09)
- open_oura @ `ef5d6c3` (2026-12-08). open_health pins this rev.
- gobley main @ `8f9108f` (2026-10-02)

Claims marked ✔ were re-checked against the source.

## Corrections to the original plan

1. **The API shape is different.** ✔
   - `pair`, `sync` and `factory_reset` are `async` methods on a `RingSession(writer: BleWriter)` object. They are not free functions.
     - `sync(db_path, key_hex, progress)`
     - `pair(existing_key_hex: Option<String>) -> PairReport{serial, key_hex, minted}`
     - `factory_reset(key_hex, confirm_serial)`
     - `push_frame(Vec<u8>)` and `cancel(reason)`
   - `BleWriter.write(Vec<u8>)` is synchronous, fire-and-forget, and called from tokio threads.
   - The free functions are synchronous and blocking: `core_version`, `summary_json(db_path, tz_offset_hours: i64)`, `hourly_hr_json`, `events_json`, `quick_summary_json`, `backup_database`, `export_database`, `database_integrity`, `rmssd` and others.
   - The time zone offset is in whole hours.
2. **The caller owns the key.** ✔ `pair()` mints the key and returns `key_hex`. It is the ONLY copy: it is not in the DB, and the ring never reveals it. Losing it means another factory reset.
3. **Notify characteristics 0003 to 0006.** ✔ All four must be subscribed. 0003 is the main response channel, not only Ring 5's extra 0004/0005/0006.
4. **open_health already has a native Android app** (`apps/android`). ✔ It is built with Compose, UniFFI Kotlin bindings over JNA, a BluetoothGatt transport and WorkManager sync. It is a strong reference.
5. **Measurement features are OFF after self-pairing.** ✔ The official app normally turns on daytime HR and SpO2. oura-core exposes no call for this. open_oura's `OuraClient` has `set_feature_mode`, `feature_status` and `battery`, so we need to add an export.
6. **`sync` is not read-only.** It sets the ring time, triggers sleep post-processing and ACKs the history cursor. These change ring state but are not destructive.
7. **Bonding window.** A freshly reset ring accepts bonds from anyone. Once it is provisioned, it drops centrals that are not bonded. Every host (Android phone, iPhone, PC) should bond during the reset window. Otherwise you need another reset plus `pair(existing_key_hex)`.
8. **Gobley and UniFFI 0.28.** ✔ Only Gobley 0.1.0/0.2.0 use UniFFI 0.28.3, and 0.2.0 has an open bindgen bug (#246). Gobley 0.3.1 to 0.3.7 use **0.29.4**, so a UniFFI bump is required. 0.28 → 0.29 is trivial for a proc-macro crate.
9. **Ring scores.** open_oura says Oura's scores are computed in the phone app (ecore), not on the ring. oura-summary ships a `sleep_score.rs` port. "Design my own" is a choice.

## Gobley constraints (as of Dec 2026)

- **Releases:** the latest is 0.3.7 (2025-10-08), on UniFFI 0.29.4. 0.3.8 is not released.
- **No AGP 9 support** (#153, #288). The fix, PR #282, is targeted at 0.4.0. Gobley works on AGP 8.12/8.13 with Kotlin 2.3.
- **Rust 1.100+ breaks it:** the Cargo build-dir layout breaks Kotlin/Native cargo tasks (#298). 1.98/1.99.1 work.
- **One Gradle project per UniFFI crate** (#284). Bindings are not generated for UniFFI crates you depend on.
- **Possible JVM crash:** JNA direct mapping (0.3.6+) can crash HotSpot with async plus callbacks (#259). This matters for JVM tests. Android/ART was not reported. The fallback is 0.3.5.
- **Build hosts:** Android builds on Windows. iOS needs macOS; guard the Apple tasks on Windows (#272).
- **How it builds:** Gobley drives cargo with the NDK from `android { ndkVersion }`, so cargo-ndk is not needed. Android uses the cdylib plus JNA; iOS uses the staticlib plus cinterop.
- **What this pins downstream:**
  - AGP 8.13.2 is the newest 8.x (max API 36).
  - Compose Multiplatform 1.12+ needs AGP 9, so we are pinned to **CMP 1.11.x**.

## Recommended toolchain

| Item | Version | Reason |
|---|---|---|
| Gobley | 0.3.7 (fallback 0.3.5) | Latest release |
| UniFFI | `=0.29.4` | Must match Gobley |
| Rust | 1.99.1 via `rust-toolchain.toml` | Avoids #298 |
| Kotlin | 2.4.21 (fallback 2.3.21) | Supports AGP 8.13 |
| AGP | 8.13.2 | Gobley has no AGP 9 support |
| Gradle | 8.14.x | |
| Compose Multiplatform | 1.11.1 | 1.12+ needs AGP 9 |
| compile/target/minSdk | 36 / 36 / 31 | |
| NDK | 28.2.13676358 | |
| JDK for Gradle | 21 (Android Studio JBR) | |

Libraries: coroutines 1.11, serialization 1.13, kotlinx-datetime, Koin 4.2 (optional).

There is no Kotlin-side database at first, because Rust owns SQLite. Settings go in DataStore.

**Release-profile gotcha:** don't use `strip = true` on the library bindgen reads. It removes the `UNIFFI_META_*` symbols, and bindgen then silently generates nothing.

**Plan B, if Gobley blocks us:** use upstream UniFFI Kotlin bindings in androidMain and Swift bindings in iosApp, behind a `RingCore` interface in commonMain. This frees us to use AGP 9 / CMP 1.13 / Kotlin 2.5, at the cost of Swift glue.

## Integration approach: our own bridge crate

`rust/ring-bridge` uses UniFFI 0.29.4 and ports oura-core's glue: `RingSession`, `FfiTransport`, the drain logic and the queries. That is about 900 non-test lines, with an MIT header crediting open_health.

It depends on git crates at pinned revs:
- open_health's `oura-summary` (it has no UniFFI)
- open_oura's `oura-link` (`default-features = false`), `oura-store`, `oura-protocol` and `oura-analysis`, at the same rev oura-summary pins

Why:
- There is a single UniFFI crate (#284).
- We control the UniFFI version.
- We can add `enable_measurements`, `battery` and `feature_status`.
- There is no fork to maintain.

Proposed layout:
```
rust/ring-bridge     Rust FFI crate (the only UniFFI crate)
core/                KMP library: Gobley, RingCore facade, RingTransport interface, repos, scoring, KeyVault
  androidMain        BluetoothGatt transport, Keystore
  iosMain            CoreBluetooth transport, Keychain
composeApp/          KMP library: UI, ViewModels, navigation, DI; exported as the iOS framework
androidApp/          Android application module (separate, so AGP 9 / Kotlin 2.5 migration is mechanical)
iosApp/              Xcode host
docs/                architecture, ADRs, ring-safety, data-model, scores, upstream revs
.github/workflows    android.yml (ubuntu), ios.yml (macOS: link framework + simulator tests)
```

## Risks (ranked)

1. **Gobley stalls or breaks.** Pin everything, make phase 1 a spike, and keep the bindings behind a facade.
2. **Ring lockout** (lost key, accidental reset). Back up the key at pairing, provide an import flow, and give `factory_reset` no UI path. Keystore/Keychain data dies on uninstall.
3. **iOS is only verified late.** Use macOS CI from phase 1.
4. **Bonding window when adding the iPhone later.**
5. **Measurement features off,** which means empty charts.
6. **Privacy leaks in a public repo:**
   - Use a gitignore for keys, DBs and captures.
   - Use gitleaks or a hook.
   - Use synthetic fixtures only.
   - Exclude data from Android Auto Backup.
   - Redact the key and MAC in logs.
7. **IP and trademark.**
   - oura-analysis ports algorithms from Oura's app.
   - Never ship Oura models, firmware or decompiled code.
   - Use a neutral app name and a "not affiliated" disclaimer.
8. **Blocking FFI calls on the main thread.** Run them on a background dispatcher.
9. **BLE flakiness.** The ring sleeps off the charger and holds a single link.
10. **Windows toolchain friction.** You need the MSVC linker, the old Java must stay off Gradle's path, and the repo path should be short.
11. **Firmware frozen** without the Oura app.
12. **Score validity.** Document the formulas, add fixture tests, and make no medical claims.

## Proposed AI guidelines

**Root `CLAUDE.md`** (about 120 lines):
- Purpose, plus "explain KMP choices briefly"
- Non-negotiables: ring safety, secrets and privacy
- Repo map and layer rule
- Pinned toolchain with the reasons
- Build and test commands
- Definition of done
- Skill index

**Skills:**
- `architecture`
- `kmp-conventions`
- `rust-ffi-bridge`
- `ble-transport`
- `ring-safety`
- `secrets-and-privacy`
- `health-data-and-scoring`
- `compose-ui`
- `testing`
- `add-feature`
- `toolchain-upgrade`
- `release-and-readme`

## Tools for the Windows machine

**Required:**
- **rustup:** `winget install Rustlang.Rustup`
- **VS 2022 Build Tools with the C++ workload** (MSVC linker, about 5–7 GB)
- **Android SDK packages:** NDK 28.2.13676358, platform 36 and build-tools 36, through the SDK Manager
- **JDK 21:** use Android Studio's JBR; no install needed

**Optional:** gitleaks, DB Browser for SQLite, scrcpy

**Not needed:** cargo-ndk
