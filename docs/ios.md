# iOS without a Mac

The iOS app is built on GitHub's macOS runners (`.github/workflows/ios.yml`, ADR 0006). Development happens on Windows. A Mac is optional: it's only useful for the Xcode debugger and live device logs.

## What CI produces
Every push to `main` that can change the app runs one job (docs, skills and scripts alone don't start it):
- **Shared tests** on the iOS simulator (`:core:iosSimulatorArm64Test`, which includes `core/src/iosTest`, and `:composeApp:iosSimulatorArm64Test`).
- **A simulator build** of the host app. CI generates the project from `iosApp/project.yml` with XcodeGen, then launches the app on an iPhone simulator with the newest iOS there (at least 26) and saves five screenshots: English and Norwegian, light and dark, and one in landscape. A script can't turn a simulator, so that one is of a copy of the app that only knows landscape. The job fails if the app has no icon, can't turn, or crashes on launch. The screenshots and the icon as Xcode built it are in the run's **Artifacts** → `ios-build` (kept for 14 days).

Only when you ask for it, because it takes about 25 more minutes of Mac time:
- **`TheOneRing-unsigned.ipa`**, an unsigned release build for the iPhone, in the same artifact. A release build writes nothing to the phone's log. Start it on GitHub: **Actions → ios → Run workflow**, or with `gh workflow run ios.yml`.

Pushes don't compile the release build, so do that once before you rely on it (pairing day, for example).

## Installing on the iPhone from Windows
Free route (a free Apple ID):
1. Start an `ios` run by hand (see above), download its `ios-build` when it's green, and unzip it to get `TheOneRing-unsigned.ipa`.
2. Use a sideloading tool on Windows, such as Sideloadly or AltStore. It signs the `.ipa` with **your** Apple ID and installs it over USB. You sign in to that tool yourself: agents never handle Apple ID credentials.
3. On the iPhone: Settings → General → VPN & Device Management → trust your developer profile. iOS 16 and later also ask for **Developer Mode** (Settings → Privacy & Security → Developer Mode, then a restart). The switch only appears after the app is installed.
4. With a free Apple ID, the app **expires after 7 days**: see below.

Paid route (Apple Developer Program, $99/year; switch to it if the 7-day expiry gets annoying):
- CI signs the app with a distribution certificate and provisioning profile stored in GitHub Secrets, then uploads it to TestFlight.
- You install it from the TestFlight app on the iPhone, and builds last 90 days.
- This needs an ADR, plus the secrets the owner adds. It isn't set up yet.

## When the app expires
**Expired means "won't open", not "removed".** Apple's limit for a free Apple ID is [7 days](https://developer.apple.com/support/compare-memberships/). The app, its data and the ring's key should stay on the iPhone, but we found no Apple page that promises it. So keep the key in a password manager.

- **Renew it:** install the newest `.ipa` **over** the old app, with the same Apple ID and the same app ID (bundle ID). If anything asks you to delete the old app first, stop.
- **Let Sideloadly do it:** turn on its automatic refresh when you install. For a refresh without a cable, also turn on Wi-Fi sync for the iPhone in iTunes. The PC must be on, with the iPhone on the same Wi-Fi and its [screen on](https://sideloadly.io/faq). We haven't seen it work yet, so keep a weekly reminder.
- **The app can remind you:** Device → "Reminders" shows when this install stops opening, and sends a notification about two days before. The date comes from the signing, so an install signed with a paid membership can show one a year away. If the card shows no date, the app couldn't read it, and there is no such reminder. After renewing, open the app once. Until then the old reminder can still come.
- **Turn off "Offload Unused Apps"** in the iPhone's App Store settings. Offloading removes an app but [keeps its data](https://support.apple.com/en-us/108429). We don't know whether iOS does it to sideloaded apps.
- **Changing the Apple ID, or moving to a paid account or TestFlight, is a risk for the key:** iOS may treat the app as another one that can't read the old app's key or data. Check the saved key first, import it in the new app, and keep the old app until the new one has synced.
- **The ring stores [up to three days](https://support.ouraring.com/hc/en-us/articles/360025428394)** by Oura's own account. An expired app that isn't renewed in that time probably leaves a gap, unless another paired phone syncs.

## Background sync
The app asks iOS to wake it every few hours for a sync ([how it works](product.md)). iOS decides if and when. It hasn't worked on the owner's iPhone so far (2026-12-25), and we don't know why yet. To give it a chance:
- Keep **Settings → General → Background App Refresh** on, for the iPhone and for The One Ring. [Low Power Mode](https://support.apple.com/en-us/101604) turns it off.
- **Don't swipe the app away** in the app switcher. iOS then [doesn't run it in the background](https://developer.apple.com/forums/thread/721584) until you open it again. Going to the Home Screen or locking the phone is fine.
- **To see if it worked:** Device → Diagnostics → "Last background sync" says when one last ran and how it ended. "Last failed background sync" appears below it if an earlier one failed. If iOS ended the app in the middle of a sync, that sync isn't listed.
- **If it didn't:** the card below it, "Background sync on this iPhone", says what stands in the way. Leave the app for a few hours, open it, and read the card:

  | The card says | What it means |
  |---|---|
  | Background App Refresh is off, or Low Power Mode is on | Change that in the iPhone's Settings first |
  | iOS refused: this install isn't allowed | iOS doesn't let this install do it, and waiting doesn't help |
  | iOS refused: background syncs aren't available now | Usually the setting was off when the app asked, and this is still that answer. Switch it on, open the app, leave it once more so that it asks again, and read the card again. If it still says so, iOS doesn't offer it to this install |
  | iOS refused, without a reason we know | Note it, and look into it |
  | iOS accepted, but hasn't started one yet | Nothing is wrong in the app's request. iOS hasn't chosen a moment, and it does so less for an app it sees little of |
  | iOS started one, but "Last background sync" is older or empty | It ran, and iOS ended it before the sync was over |

## The app icon
`docs/images/app-icon.svg` is the source. Android repeats its paths as vector drawables. iOS needs a picture: `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/AppIcon.png`, 1024 × 1024 without transparency. Xcode makes the other sizes from it. A build rule (`AppIconTest`) compares Android's shapes with the source, and the picture in one spot of every part. A small shift can slip past that, so always render the picture again.

After changing the drawing, copy the paths to `ic_launcher_foreground.xml` (and to `ic_launcher_monochrome.xml`, where the band and the rim are one path), then render the PNG with a browser (PowerShell, from the repo root):
```powershell
& "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe" --headless --disable-gpu --force-device-scale-factor=1 --window-size="1024,1024" --screenshot="$PWD\iosApp\iosApp\Assets.xcassets\AppIcon.appiconset\AppIcon.png" "$PWD\docs\images\app-icon.svg"
```

## Reading a red run
There is one job, so one wait for a Mac. Tests come first: a failed test means the app wasn't built.
- **It ran steps and failed:** a real failure. Read the log and fix it.
- **It has 0 steps and the annotation "not acquired by Runner":** GitHub had no free Mac. That says nothing about the code: rerun it (`gh run rerun <id> --failed`).
- **It was cancelled without that annotation:** a newer push replaced it while it was waiting, or someone cancelled it. Look at the newest run instead.

A push waits for the run before it, so a Mac that is already working isn't thrown away. If that older run is itself still waiting for a Mac, cancel it (`gh run cancel <id>`) and the newer one takes its place.

## Working on iOS code
- `iosMain` and Swift can't be compiled on Windows. **Push and let `ios.yml` compile them**, then read the failure log with `gh run view <id> --log-failed`.
- Keep Swift to the thin host in `iosApp/iosApp/` (`iOSApp.swift`). Features go in Kotlin.
- The Xcode project is generated, never committed. To change build settings, Info.plist keys (for example the Bluetooth usage text) or linker flags, edit `iosApp/project.yml`.
- The simulator has **no Bluetooth**. CoreBluetooth only runs on the real iPhone, so test it with a sideloaded build:
  1. Put the ring on its charger next to the iPhone. A ring that's connected to the official Oura app doesn't show up in a scan: close that app if it's on this iPhone, or turn Bluetooth off on the other phone that runs it.
  2. Device → Diagnostics → "Test connection". Allow Bluetooth when iOS asks (it asks only once; later it's Settings → The One Ring).
  3. On an iPhone that is paired with the ring, it says "Connected to ring …" without a pairing request. If iOS does ask to **pair**, tap Cancel and look into it first.
  4. "Connected to ring …" is also a normal answer if the official app paired the ring on **this** iPhone: iOS keeps the bond for the whole phone, so our app may be able to reuse it. The test only reads the serial, so nothing changes on the ring.
- On a Mac (optional):
  ```
  brew install xcodegen
  xcodegen generate --spec iosApp/project.yml
  open iosApp/iosApp.xcodeproj
  ```
