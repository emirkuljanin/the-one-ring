---
name: secrets-and-privacy
description: Keeping the public repo and the app free of secrets and personal health data, covering KeyVault (Android Keystore, iOS Keychain), PairedRingStore, key display rules, logging and redaction (Redact.kt, isDebug), Auto Backup vs data export vs key backup, gitignore and gitleaks, inline synthetic fixtures, demo data and screenshot policy. Use when storing anything sensitive, adding logs, adding test or demo data or screenshots, exporting data, or before any commit.
---

# Secrets and privacy

The repo is **public**. Treat everything committed as published.

## What is sensitive
| Data | Where it may live | Never |
|---|---|---|
| Ring auth key | `KeyVault` only (display rules: `ring-safety` skill) | git, logs, DB, files, analytics, crash reports, ViewModel state |
| Ring DB (`ring.db`) | App-private files dir (`AppPaths.dbPath`) | git, Auto Backup, shared storage. It leaves the device only through a user-initiated **data export** |
| Serial, peripheral ID (MAC/UUID) | `PairedRingStore` (DataStore), memory | Unredacted logs, screenshots, issues. Show the serial as its last 4 characters only |
| Weight, birth year, sex | `UserDetailsStore` (DataStore), and `profile.json` next to the DB only during a query (ADR 0009) | git, logs (the classes print redacted), the ring, the data export |
| Real metrics or screenshots | The owner's phone | git (`docs/images/` is synthetic or demo only) |

## Storage implementations
```kotlin
interface KeyVault {                       // core commonMain, security/
    suspend fun store(serial: String, keyHex: String)
    suspend fun load(serial: String): String?
    suspend fun delete(serial: String)     // hard stop 3: only with the owner's OK
}
```
- **Android** (`core/src/androidMain`): an AES-256-GCM key in `AndroidKeyStore` (alias `one_ring_key_wrap`, non-exportable) encrypts the hex key. The ciphertext and IV go in a private SharedPreferences file `key_vault`. Don't use `EncryptedSharedPreferences`; it's deprecated.
- **iOS** (`core/src/iosMain`): Keychain generic password, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, service `emirkuljanin.one.ring`, account `<serial>`.
- **PairedRingStore** (`core/settings`): DataStore Preferences (KMP, in the catalog) holding serial, peripheral ID, `pairedAtUnix`, the demo-mode flag and the "key needs a backup" reminder. It holds nothing secret.
- Uninstalling deletes the Keystore entry, and maybe the Keychain one (Apple guarantees neither). That's why key backup and import exist.

## The three kinds of "backup" (don't mix them up)
- **Key backup:** the one-time display or copy of the auth key (`ring-safety` skill).
- **Data export:** the user-initiated `backup_database` → `FileExporter` seam → a file the user picks. Never includes the key, and the UI says so.
- **Auto Backup:** Android's cloud backup. `allowBackup="false"`. On iOS, `excludeFromBackup` keeps Application Support (DB and settings) out of iCloud and computer backups. Turning backups on, on either, needs an ADR and exclusion rules.

## Logging
- Logger: the `core/…/log/Log.kt` interface, and `PhoneLog` for the phone's own log: `AndroidLog` (logcat) and `IosLog` (`NSLog`). Classes take a `Log`, and `AppContainer` passes them the one from `appLog()`, the only code that writes to a `PhoneLog`. It logs nothing in release builds, and puts every message through `redactText()`. Never use the phone's log directly: the build rejects it.
- Read it on Android with `adb logcat -s OneRing.sync` (`OneRing.` plus the tag). The iPhone app is a release build, so it logs nothing: look at the problem on the Pixel.
- `security/Redact.kt` provides `redactKey()` (`<key>`), `redactId()` (keeps the last 2 bytes), `redactSerial()` (keeps the last 4) and `redactText()` (free text: rows of hex groups and every other word with a digit become `#`; a single letters-only byte stays).
- Never log frame payloads or raw JSON: once the ring is paired, they are real health data. `AppContainer.isDebug` comes from `BuildConfig.DEBUG` on Android and `Platform.isDebugBinary` on iOS.
- Rust errors never include the key (enforced in `ring-bridge`).

## Repo hygiene
- `.gitignore` covers keys, DBs, captures, logs, `local.properties` and signing files. Never force-add them.
- `.gitleaks.toml` adds a ring-key rule. Before every commit, run `gitleaks git --staged`. For a whole-tree audit, run `gitleaks dir .`.
- The only keys allowed in code are the test keys `0123456789abcdef0123456789abcdef` (any case) and all zeros, which are allowlisted.

## Fixtures, demo data and screenshots
- Fixtures and demo data are **synthetic**:
  - Use builders in `:core-testing` (and `core/demo/SyntheticSummary`), or inline JSON strings in tests.
  - **Don't** use resource files, because they don't load on Kotlin/Native.
  - Never trim a real DB or summary into a fixture.
- Screenshots come from demo mode on the emulator, never from the owner's real data. Check them for serials and IDs before committing.
- Screenshot-test goldens (`composeApp/src/androidUnitTest/screenshots/`, the only `screenshots/` folder git accepts) are rendered from preview data or `UiTestSupport.demoContainer()` only. Never point a screenshot test at a real `ring.db`.
