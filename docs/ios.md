# iOS without a Mac

The iOS app is built on GitHub's macOS runners (`.github/workflows/ios.yml`, ADR 0006). Development happens on Windows. A Mac is optional: it's only useful for the Xcode debugger and live device logs.

## What CI produces (every push to `main`)
- **Shared tests** on the iOS simulator (`:core:iosSimulatorArm64Test`, which includes `core/src/iosTest`, and `:composeApp:iosSimulatorArm64Test`).
- **A simulator build** of the host app. CI generates the project from `iosApp/project.yml` with XcodeGen, then launches the app on a simulator and saves a screenshot. The job fails if the app crashes on launch.
- **`TheOneRing-unsigned.ipa`**, an unsigned device build.

Download it from the workflow run → **Artifacts** → `ios-build` (kept for 14 days). The artifact also contains the simulator screenshot.

## Installing on the iPhone from Windows
Free route (a free Apple ID):
1. Download `ios-build` from the latest green `ios` run, and unzip it to get `TheOneRing-unsigned.ipa`.
2. Use a sideloading tool on Windows, such as Sideloadly or AltStore. It signs the `.ipa` with **your** Apple ID and installs it over USB. You sign in to that tool yourself: agents never handle Apple ID credentials.
3. On the iPhone: Settings → General → VPN & Device Management → trust your developer profile.
4. With a free Apple ID, the app **expires after 7 days**. Re-install the newest `.ipa` to renew it.

Paid route (Apple Developer Program, $99/year; switch to it if the 7-day expiry gets annoying):
- CI signs the app with a distribution certificate and provisioning profile stored in GitHub Secrets, then uploads it to TestFlight.
- You install it from the TestFlight app on the iPhone, and builds last 90 days.
- This needs an ADR, plus the secrets the owner adds. It isn't set up yet.

## Reading a red run
Look at the first job that didn't succeed. `build` needs `test`, so it's skipped with 0 steps when `test` didn't succeed. After a green `test`, `build` waits for a Mac of its own.
- **It ran steps and failed:** a real failure. Read the log and fix it.
- **It has 0 steps and the annotation "not acquired by Runner":** GitHub had no free Mac. That says nothing about the code: rerun it (`gh run rerun <id> --failed`).
- **It was cancelled without that annotation:** probably a newer push (`cancel-in-progress`). Look at the newest run instead.

## Working on iOS code
- `iosMain` and Swift can't be compiled on Windows. **Push and let `ios.yml` compile them**, then read the failure log with `gh run view <id> --log-failed`.
- Keep Swift to the thin host in `iosApp/iosApp/` (`iOSApp.swift`). Features go in Kotlin.
- The Xcode project is generated, never committed. To change build settings, Info.plist keys (for example the Bluetooth usage text) or linker flags, edit `iosApp/project.yml`.
- The simulator has **no Bluetooth**. CoreBluetooth only runs on the real iPhone, so test it with a sideloaded build:
  1. Put the ring on its charger next to the iPhone. A ring that's connected to the official Oura app doesn't show up in a scan: close that app if it's on this iPhone, or turn Bluetooth off on the other phone that runs it.
  2. Device → Diagnostics → "Test connection". Allow Bluetooth when iOS asks (it asks only once; later it's Settings → The One Ring).
  3. If iOS asks to **pair** with the ring, tap Cancel. "The link dropped" or "paired elsewhere" is the expected answer until pairing day.
  4. "Connected to ring …" is also a normal answer if the official app paired the ring on **this** iPhone: iOS keeps the bond for the whole phone, so our app may be able to reuse it. The test only reads the serial, so nothing changes on the ring.
- On a Mac (optional):
  ```
  brew install xcodegen
  xcodegen generate --spec iosApp/project.yml
  open iosApp/iosApp.xcodeproj
  ```
