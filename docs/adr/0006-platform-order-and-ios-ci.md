# 0006. Android first, iOS on a Mac later, iOS CI from day one

- Status: Accepted
- Date: 2026-12-18

## Context
- Development happens on Windows, with a Pixel 7 Pro (API 36.1) as the test phone. minSdk is 26.
- iOS can only be compiled on macOS. That covers the Kotlin/Native iOS targets, the Rust Apple targets and Xcode. The user will build iOS on a MacBook Air at the end.
- The iPhone is the user's main phone.

## Decision
- **Phase order:**
  1. Scaffold, and prove the Rust ↔ Kotlin round trip (`core_version()`) on Android.
  2. Android BLE transport, pair and sync, and a basic summary screen.
  3. Real UI on Android: Today, Sleep, Heart/HRV, SpO2, Activity, Device/Sync, with pull-to-refresh.
  4. iOS: the CoreBluetooth transport, Keychain and the Xcode host app, built on the Mac.
  5. Our own scores, trends, polish and the portfolio README.
- **iOS CI from phase 1:** a GitHub Actions macOS job compiles the iOS targets and runs `iosSimulatorArm64Test`, so iOS compile errors show up on every push rather than on the Mac at the end. The repo is public, so macOS runners are free.
- iOS targets are declared only when Gradle runs on macOS. Windows builds never configure Apple tasks.

## Update (2026-12-19): no Mac required
The iOS app is built entirely on GitHub Actions macOS runners:
- XcodeGen generates the host project from `iosApp/project.yml`.
- CI builds and launches it on a simulator, takes a screenshot, and produces an unsigned `.ipa`.
- The owner installs that `.ipa` on the iPhone from Windows with a sideloading tool and a free Apple ID (`docs/ios.md`). TestFlight with a paid account is the upgrade path.

The MacBook Air is optional, only for debugging. This replaces "the owner builds on a Mac" in the decision above.

## Consequences
- **Real-ring testing waits for pairing day** (ADR 0004, decision d). Phases 2–4 build pairing and sync for both platforms against demo mode and fakes. Both phones are paired on one day, once the iOS flow exists.- Code in `iosMain` is checked only by CI until phase 4. Keep it thin, and copy patterns from open_health's `BLETransport.swift`.
- The `iosApp` Xcode project is created on the Mac in phase 4, not on Windows.

**Changed 2026-12-22:** pushes that only change docs, skills or scripts skip the iOS run, and the `.ipa` is built only in runs started by hand (ADR 0008, point 5).
