# The One Ring

A personal **Kotlin Multiplatform** app (Android + iOS) for the Oura Ring 5. It is built to sync **directly from the ring over Bluetooth LE**, with no Oura cloud and no subscription. All data stays on the phone, and the scores are our own, with every formula written down.

[![android](https://github.com/emirkuljanin/the-one-ring/actions/workflows/android.yml/badge.svg)](https://github.com/emirkuljanin/the-one-ring/actions/workflows/android.yml) [![ios](https://github.com/emirkuljanin/the-one-ring/actions/workflows/ios.yml/badge.svg)](https://github.com/emirkuljanin/the-one-ring/actions/workflows/ios.yml)

<p align="center">
  <img src="docs/images/today.png" width="19%" alt="Today: last night's sleep and the Rest and Recharge scores">
  <img src="docs/images/sleep.png" width="19%" alt="Sleep in dark mode: the night's stages as a chart, with totals">
  <img src="docs/images/heart.png" width="19%" alt="Heart: resting heart rate and HRV over 30 nights, against your usual range">
  <img src="docs/images/spo2.png" width="19%" alt="Blood oxygen: last night and over 30 nights">
  <img src="docs/images/activity.png" width="19%" alt="Activity: steps, calories and movement by the hour, and the Motion score">
</p>
<p align="center"><em>All pictures show the app's built-in demo mode. The data is made up.</em></p>

> **Status:** every tab is built, and the app runs on my Pixel and my iPhone. My ring is paired with it on both phones, and they sync. The ring sent no sleep stages for the first real night, so the app estimates them, and the result roughly fits that night. For iOS, CI also runs the shared tests and checks that the app starts on a simulator. See the [roadmap](#roadmap).

> Not affiliated with, endorsed by or connected to Oura Health Oy. "Oura" is their trademark and is used here only to describe compatible hardware. This is a personal project, not a medical device, and nothing it shows is medical advice.

## What it does
- **Today:** last night, today's movement and the scores at a glance. Tapping a card opens its tab.
- **Sleep:** the night's stages as a hypnogram (estimated from heart rate, movement and the ring's asleep signal when it sends none), totals per stage, the last 14 nights, and how your skin temperature differs from *your own* usual.
- **Heart:** resting heart rate and HRV over 30 nights against *your own* usual range, and today's heart rate by the hour. Live heart rate shows your pulse beat by beat (tested with a simulated ring only so far).
- **Blood oxygen (SpO2):** the overnight curve and the 30-night trend.
- **Activity:** steps, distance, calories for your own weight, age and sex, and movement by the hour.
- **Three scores (beta):** Rest (sleep), Recharge (recovery) and Motion (activity). Each one says what moved it and by how many points. The formulas are in [docs/scores.md](docs/scores.md).
- **Device:** the ring's battery level and its last two weeks, pairing, key backup and import, sync, data export, reminders to sync, and a demo mode that needs no ring.

## How it works
```mermaid
flowchart TB
    subgraph shared["Shared Kotlin (commonMain)"]
        UI["Compose screens + ViewModels"] --> Data["Repositories, SyncCoordinator, scores"]
        Data --> Core["RingCore facade"]
    end
    Core -->|"UniFFI bindings by Gobley<br>JNA on Android, cinterop on iOS"| Rust["Rust core<br>ring protocol, decoding, SQLite"]
    Core <-->|"bytes, through an interface"| BLE["BluetoothGatt / CoreBluetooth"]
    BLE <-->|"Bluetooth LE"| Ring(("Ring"))
```

- **A sync, step by step:** the platform code connects and only moves bytes. Rust authenticates, reads the ring's history and saves it to SQLite batch by batch, so a dropped connection resumes where it stopped. Kotlin then reads a JSON summary, maps it to its own models and works out trends and scores.
- **Rust core:** [`rust/ring-bridge`](rust/ring-bridge) wraps the reverse-engineered ring protocol from [open_oura](https://github.com/Th0rgal/open_oura) and the summaries from [open_health](https://github.com/Th0rgal/open_health).

There's more in [docs/architecture.md](docs/architecture.md), and the decision records are in [docs/adr](docs/adr/README.md).

## What I learned about KMP
- **Most of it really is shared.** About 84 % of the app's Kotlin is in `commonMain`: every screen, ViewModel, repository and score. The Swift side is one small file.
- **Interfaces beat `expect`/`actual` for behaviour.** Bluetooth, key storage, permissions, notifications and file export are interfaces that each platform implements and tests replace with fakes. The app has only two `expect` functions: the platform's name, and the date an iPhone install stops opening.
- **Keep generated bindings behind one door.** Only one package may import the UniFFI bindings. The rest of the app sees plain Kotlin types, so replacing the binding generator would touch one module.
- **Plain calls into Rust block,** so the facade runs them on an injected background dispatcher. Pairing and sync are `async` in Rust and arrive in Kotlin as `suspend` functions. Cancelling the coroutine doesn't stop the Rust side, so the app cancels the ring session explicitly.
- **Shared tests can't load the native library** on a desktop JVM. The Rust core has its own tests, and the Kotlin tests use fakes with made-up data. The same `commonTest` code runs on the JVM and on the iOS simulator.
- **The toolchain is a chain.** Gobley's supported versions decide those of UniFFI, Rust, the Android Gradle Plugin and Compose, so all are pinned together ([ADR 0002](docs/adr/0002-gobley-and-pinned-toolchain.md)).
- **iOS without a Mac works.** I develop on Windows. GitHub's macOS runners compile the iOS app, run its tests and launch it on a simulator ([docs/ios.md](docs/ios.md)).

## Privacy and safety
- No account, no cloud and no analytics. Health data stays in a database on the phone, unless you export it yourself.
- The ring's key is stored encrypted with the Android Keystore, or in the iOS Keychain. It is never logged.
- The app keeps its data out of the phones' cloud backups.
- The app never exposes or calls a command that could reset or damage the ring, and a build rule checks that ([docs/ring-safety.md](docs/ring-safety.md)).

## Setting it up with your ring
The [setup guide](docs/setup.md) goes from installing the app to the first night, with one phone or two. **Read its first section before you reset anything:** once the ring has this app's key, the official app can't use or reset it.

To look around without a ring, build the app and use its demo data.

## Building (Android)
Prerequisites:
- Android Studio, Android SDK 36 and NDK 28.2.13676358
- rustup. [`rust/rust-toolchain.toml`](rust/rust-toolchain.toml) installs Rust 1.99.1 and the targets.
- On Windows, the Visual Studio 2022 C++ Build Tools

Gradle downloads the JDK 21 it runs on by itself.

```sh
./gradlew :androidApp:installDebug   # build + install on a connected device/emulator
cd rust && cargo test                # Rust unit tests
./gradlew spotlessCheck detekt :androidApp:lintDebug   # formatting and static analysis
./gradlew :core:testDebugUnitTest :androidApp:testDebugUnitTest :composeApp:verifyRoborazziDebug   # unit, UI and screenshot tests
```

iOS builds need macOS and Xcode. CI builds the iOS app on every push that can change it.

**Quality gates** (ADR [0007](docs/adr/0007-architecture-enforcement.md) and [0008](docs/adr/0008-qa-process-and-static-analysis.md)):
- The build itself checks the architecture: a forbidden import or module dependency fails it.
- CI runs static analysis, unit tests and UI + screenshot tests first, and builds only if they all pass.
- Before an AI agent pushes, two review agents (QA and code analysis) check the change. Critical and major findings must be fixed first ([docs/qa.md](docs/qa.md)).

## Roadmap
1. ✅ **Foundation:** Kotlin calls the Rust core on Android and iOS.
2. ✅ **Ring connection:** Bluetooth, pairing, sync by hand, when the app is opened and in the background, and switching the heart rate and SpO2 measurements on and off. A real Ring 5 is paired with an iPhone and a Pixel at the same time, and both have synced with it. Not yet seen: a night with the ring's own sleep stages, the sync on opening the app, and a background sync on the iPhone. The Pixel has done one.
3. ✅ **Screens:** Today, Sleep, Heart, Blood oxygen, Activity and Device are built, plus data export, in light and dark.
4. ✅ **iOS:** CI builds the whole app, runs the shared tests and checks that it starts on a simulator. It also runs on a real iPhone, which is paired and syncs. Data export and the protection of the ring's key are checked there too.
5. **Scores and polish:** all three scores are in beta until they have seen a month of real data.
6. **Easier for new users** ([details](docs/product.md#later-easier-for-new-users)):
   - ✅ Translations: English (default) and Norwegian (bokmål), with every text in translation files ([ADR 0010](docs/adr/0010-translations.md)).
   - ✅ A name for SpO2 that needs no explaining: "Blood oxygen".
   - ✅ Reminders: a notification when no sync has worked for about two days, and on an iPhone before the app has to be renewed.
   - ✅ A [setup guide](docs/setup.md) for people with one phone, Android or iPhone.
7. **Later, maybe:** a step count from the ring's own step data (that data is switched on on the real ring since 2026-12-25; what it records hasn't been checked, and the formula isn't built yet), and other ring features the app could switch on and off: workout heart rate and the raw optical signal ([details](docs/product.md#later-other-ring-features)).

## Credits and licence
Built on [open_oura](https://github.com/Th0rgal/open_oura) and [open_health](https://github.com/Th0rgal/open_health) by Thomas Marchand (both MIT). The Kotlin bindings are generated by [Gobley](https://gobley.dev) and [UniFFI](https://github.com/mozilla/uniffi-rs).

MIT, © 2026 Emir Kuljanin. Third-party notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
