---
name: testing
description: Test strategy for The One Ring, covering the test pyramid (Rust unit tests, commonTest with :core-testing fakes, demo-mode emulator checks, instrumented tests, the manual hardware checklist), how to write fakes and inline synthetic fixtures, the standard Gradle and cargo commands, the CI workflows, and the Pixel 7 Pro hardware and background-sync checklists. Use when adding tests, debugging CI, or verifying a change on the emulator or the ring.
---

# Testing

## Pyramid
| Level | Where | Runs on | Covers |
|---|---|---|---|
| Rust unit | `rust/ring-bridge/src/*.rs` `#[cfg(test)]` | `cargo test` | Protocol handling with a scripted `BleWriter`, DB queries, keys |
| Shared logic | `core`, `composeApp` `src/commonTest` | Host JVM (`testDebugUnitTest`), plus the iOS simulator in CI | Repositories, mappers, trends, scores and ViewModels, **with `:core-testing` fakes** |
| iOS-only | `core/src/iosTest` | iOS simulator in CI only (`:core:iosSimulatorArm64Test`) | What works without Bluetooth: byte conversion, the permission checks |
| Demo-mode UI | Emulator `Pixel_7_Pro_34` | Manual / Claude via adb | Screens render each state with synthetic data |
| Instrumented | `androidApp/src/androidTest` (add when needed) | Emulator or phone | Real bindings load (`coreVersion()`), Keystore |
| Hardware | Checklist below | Pixel 7 Pro + ring | BLE, pairing, sync |

## Fakes and fixtures
- **Shared fakes live in `:core-testing`** (`core-testing/src/commonMain/.../core/testing/`). Every module's `commonTest` depends on it (`implementation(projects.coreTesting)`).
- One fake per `:core` interface: `FakeRingCore`, `FakeRingTransport` (scripted frames), `FakeKeyVault`, `FakePairedRingStore`, `FakeSummaryRepository`, `FakeBlePermissions`, `FakeFileExporter`, `FakePhoneNotifications`, … Add or extend the fake whenever you add or extend an interface.
- **Fixtures are inline and synthetic.** Use builder functions in `:core-testing` (for example `syntheticSummaryJson(nights = 30, seed = 1, today = LocalDate(2026, 12, 18))`, which shares a generator with demo mode) or inline JSON strings. **No resource files**, because they don't load on Kotlin/Native.
- Why host tests use fakes:
  - Gobley does build a host copy of the Rust library for Android unit tests (`cargoBuildWindowsX64Debug`).
  - But calling async or callback FFI on a desktop JVM risks gobley#259.
  - commonTest also runs on iOS.
  
  So `commonTest` never calls `RustRingCore`. Real FFI is covered by `cargo test` and on-device runs.

## UI and screenshot tests (Robolectric + Roborazzi, ADR 0008)
- They live in `composeApp/src/androidUnitTest/`. Annotate them with `@RunWith(RobolectricTestRunner::class)`, `@GraphicsMode(NATIVE)` and `@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = <Pixel 7 Pro>)` (copy `ui/today/TodayScreenTest`).
- Use `createComposeRule()`, and set content with `TestPage { <Feature>Content(<PreviewData>) }` (`dark = true` and `fontScale` for the other goldens): it has the real page background. Assert behaviour (`onNodeWithText`, `performClick`), then `onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)`.
- Whole-app tests use `App(UiTestSupport.demoContainer())`: demo mode pinned to `FIXTURE_TODAY`. Use `waitUntilAtLeastOneExists`, because the repository loads off the main thread.
- Every new screen gets screenshots of its Content, Empty and Error states. Goldens are committed in `composeApp/src/androidUnitTest/screenshots/`:
  - record with `:composeApp:recordRoborazziDebug`, also after **every text change**: the 0.5 % tolerance can miss a reworded sentence, so a green verify doesn't prove the goldens show the current texts
  - verify with `:composeApp:verifyRoborazziDebug` (that's what CI runs)
  - look at every changed PNG before committing it
- Only synthetic preview or demo data goes into goldens.

## Writing tests
- Coroutines: `runTest(StandardTestDispatcher())`, with `Dispatchers.setMain(dispatcher)` for ViewModels (see `CoreStatusViewModelTest`). Inject dispatchers, `Clock` and `TimeZone`.
- Name tests after behaviour: `startsLoadingThenShowsCoreVersion`.
- Repositories: test the error object, missing fields, unknown keys, empty `nights`, and main-sleep selection with naps.
- Trends and scores: typical, gaps, cold start (< 5 nights), clamping, monotonicity.

## Architecture tests (`:architecture-tests`, ADR 0007)
- Konsist rules plus text checks. They run on every `assembleDebug` (through `preBuild`), and alone with `.\gradlew.bat :architecture-tests:test`.
- When you add a new `:core` interface, add `Fake<Name>` to `:core-testing`, or the build fails.
- When you add a DTO, mention it in `docs/data-model.md`.
- A rule may be **added** to encode an existing guideline (put it in the matching `*Test.kt`, with a message naming the rule and its doc). **Relaxing or deleting** one needs the owner's OK.
- To prove a new rule works, plant a violation, check that it fails, then revert.

## Commands (the standard check)
```powershell
cd rust; cargo fmt --check; cargo clippy --all-targets -- -D warnings; cargo test; cd ..
.\gradlew.bat spotlessCheck detekt :androidApp:lintDebug :core:testDebugUnitTest :androidApp:testDebugUnitTest :composeApp:verifyRoborazziDebug :androidApp:assembleDebug
```
Emulator (demo mode):
```powershell
Start-Process "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -ArgumentList "-avd","Pixel_7_Pro_34","-no-snapshot-save"
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" wait-for-device
.\gradlew.bat :androidApp:installDebug
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell am start -n emirkuljanin.one.ring/emirkuljanin.one.ring.android.MainActivity
```
Take screenshots with the Bash tool: `adb exec-out screencap -p > <scratchpad>/shot.png`. PowerShell redirection corrupts binary output.

## CI (`.github/workflows`)
- `android.yml` (ubuntu): `static` (fmt, clippy, cargo test, spotless, detekt, lint, architecture rules, gitleaks), `unit` (core tests) and `ui` (composeApp tests + screenshot verify) in parallel, then `build` (APK artifact) only if all three pass.
- `ios.yml` (macos-latest): one job. Core + composeApp commonTest, plus core's iosTest, on the iOS simulator, then the Xcode app and a simulator screenshot. The unsigned `.ipa` only in runs started by hand. Skipped when only docs, skills or scripts changed.
- CI never needs secrets or real data.

## Hardware checklist (Pixel 7 Pro + ring)
Run it only when AGENTS.md "Hardware state" allows. Report each step as pass, fail or skipped.
1. Ring on the charger, the official Oura app uninstalled, phone Bluetooth on. The phone's date and time are right and set automatically: every sync, background ones included, sets the ring's clock from them.
2. Install the new version **over** the old one (`installDebug`). **Never uninstall the app or clear its data:** the phone holds the ring's key and real data. The BLE permission is still granted.
3. Connect: services discovered, all four notify characteristics subscribed. The app doesn't log this: Diagnostics → "Test connection" shows whether the ring answers.
4. (Done on 2026-12-23. **Don't repeat it:** the ring has its key.) `pair()`: key stored in `KeyVault`, the backup screen shown with FLAG_SECURE, the ring remembered in `PairedRingStore`.
5. Sync: stages auth → setup → time → sync, event count rises, the second sync is incremental.
6. Kill the app mid-sync, then sync again: it resumes, with no duplicate events.
7. Summary screens render. Empty panels are explained (measurement off, not enough nights).
8. After the first sync, Device says "Measurements off". "Enable" (tier 2) needs the owner's yes on that day (`ring-safety` skill). Afterwards it says "Measurements on", and still does after the next sync. "Turn off" needs its own yes, and is worth trying once: no one is known to have done it on a Ring 5.
9. Step data (tier 2) needs the owner's yes on that day, for "Enable" and for "Turn off". Device says "Step data on" afterwards, and still does after the next sync. No screen shows the new events: the owner exports the data to a folder outside the repo and counts them there (`SELECT tag, COUNT(*) FROM events WHERE tag IN (126, 127) GROUP BY tag`), and tells only whether there are any and about how many a minute. The measurements say the same as before. Note the ring's battery and how long a sync takes, the day before and the day after.
10. Live heart rate (tier 2) needs the owner's yes on that day. With the ring on a finger: beats arrive, "Stop" ends it, and after a sync Device still says "Measurements on" with no word about a live measurement. Then once more, leaving the app halfway.
11. `adb logcat -s OneRing.sync` (debug build) shows no key, no peripheral ID, no numbers and no payload dumps. A real sync writes one line about the clock ("clock sent: …"): note which one. A demo sync writes none. A release build logs nothing.

## iPhone key protection checklist
(The owner checked the covers, pasting, filling and the expiring copy on 2026-12-24. Repeat it when the key screens change.) No ring needed for 1 to 4: "Import ring key" is protected too. Never do this with a real key on screen while recording.
1. Open "Import ring key": it warns about screenshots. Tap the field and type a few made-up characters, so the keyboard is open. Go to the app switcher: the card is black with the "Hidden to protect your ring's key" text, and shows nothing you typed. Back in the app, the cover is gone.
2. With the keyboard open again, start a screen recording: the cover appears at once, the keyboard closes, and both the phone and the recording show only the cover. Stop it: the screen is back. Other screens record normally.
   Repeat it with AirPlay mirroring.
3. Start a recording first, then open the screen, and step through the video: no frame may show the field. Then, with the keyboard open and no recording, go to another app, start one there and come back: no frame may show the field or the keyboard.
4. Copy a made-up text in another app and paste it into the field, then fill it from the password manager: the text arrives, and no cover stays behind. Open and close Control Center while typing: the keyboard is still there.
5. (Pairing day) The key card shows the same warning and is covered in the app switcher. Don't record it: the key is real. Copy the key: it pastes on this phone, not on a nearby Mac or iPad. After "I've saved it" there is nothing to paste. Something copied in between stays.
6. (Pairing day) Copy the key and wait more than 10 minutes: there is nothing to paste.

## Background sync checklist (Android)
1. `adb shell dumpsys jobscheduler | findstr emirkuljanin`: the periodic job is scheduled. WorkManager's jobs are in the namespace `androidx.work.systemjobscheduler`.
2. Force-run it: `adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler emirkuljanin.one.ring <jobId>`. Check Device → Diagnostics → "Last background sync".
   - Forcing the job isn't enough before the run is due: WorkManager checks its own schedule and puts it off (first run: 3 h after the install). On the **emulator**, move the clock forward first (`cmd alarm set-time <epoch ms>` with `auto_time` off), then force the job. Never do that on the phone: a sync sets the ring's clock from it.
   - To test a cold start, end the process with `run-as emirkuljanin.one.ring kill -9 <pid>`. After `am kill`, WorkManager sees a force stop and starts the worker twice.
3. Doze: `adb shell dumpsys deviceidle force-idle`, then `unforce`. The job runs in the next maintenance window.
4. With no ring in range, the job records "Failed: …" (ring not found, a timeout or a GATT error) and retries after about 10, 20 and 40 min, without crashing. Each run tries for about 2 minutes first.
5. When a run seems to be missing, read the phone's record before installing anything, because an install changes the schedule: `dumpsys deviceidle` (Doze breaks), `dumpsys usagestats emirkuljanin.one.ring`, `logcat -b events` (`am_proc_start`, `am_freeze`) and `dumpsys bluetooth_manager` (each connection of the app; it shows addresses, so keep it out of the repo and the chat).

## Background sync checklist (iPhone)
iOS picks the time, and without a Mac nothing can force a run. So this takes a day or two:
1. Settings → General → Background App Refresh is on, also for The One Ring. Demo data is off, and the phone is linked with the ring.
2. Open the app, let it sync, and go to the Home Screen. Don't swipe the app away. Keep the ring near the phone.
3. After several hours, open the app: Diagnostics → "Last background sync" says when one ran and how it ended. If iOS ended the app in the middle of a sync, that sync isn't listed, but the card "Background sync on this iPhone" still says when it started. If none ran, that card says why (`docs/ios.md` → Background sync).
4. Start a sync and lock the phone: it should end as a success, not as "stopped" or "Failed".
