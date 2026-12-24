---
name: ble-transport
description: Implementing or debugging the platform BLE byte transport between the phone and the Oura Ring 5, covering the RingTransport/ConnectedRing contract, Android BluetoothGatt and iOS CoreBluetooth, GATT UUIDs, ring vs charging-case detection, notify subscriptions, write-with-response, MTU, Android permissions (modern on 31+, legacy location-based on 26–30) through the BlePermissions seam, OS bonding, reconnects, background constraints and redacted logging. Use for anything in core/src/{androidMain,iosMain}/.../ble, or for connection problems.
---

# BLE transport

The transport **only moves bytes**. Auth, sync and storage all live in Rust (`RingSession`), and the bridging lives in `core/…/ffi/RingSessionAdapter` (`architecture` skill → Ring sessions).

References (MIT-licensed; port them with a credit header):
- Android: open_health `apps/android/app/src/main/java/md/thomas/openoura/ble/BleTransport.kt`, `BlePermissions.kt`, `RingSyncWorker.kt`
- iOS: open_health `apps/ios/OuraApp/BLETransport.swift`
- Protocol notes: open_oura `docs/ring-5-observations.md`, `docs/factory-reset.md`

Clone them read-only into the session scratchpad when needed (`git clone --depth 1 https://github.com/Th0rgal/open_health`). Don't vendor them into the repo.

## The contract (`core/src/commonMain/.../core/ble/`)
```kotlin
interface RingTransport {
    /** Scan (or connect directly to the remembered ring), connect, MTU, discover, subscribe. */
    suspend fun connect(target: RingTarget): ConnectedRing
}
sealed interface RingTarget { data class Remembered(val peripheralId: String, val bondedOnly: Boolean = false) : RingTarget; data object Nearby : RingTarget }
interface ConnectedRing : AutoCloseable {
    val peripheralId: String                        // Android MAC / iOS UUID. Sensitive: log redacted only
    val frames: Flow<ByteArray>                     // every notification from 0003..0006, in arrival order
                                                    // completes on disconnect, or fails with a TransportError
    suspend fun write(frame: ByteArray)             // write-with-response to 0002, serialized
}
sealed class TransportError : Exception() // PermissionMissing, BluetoothOff, BluetoothNotReady, LocationOff, NotFound, BondRequired, Timeout(op), Gatt(op, status)
```
- **Timeouts:** scan 20 s (gives `NotFound`), connect 15 s, each GATT operation 10 s, except a CCCD write 60 s (Android may show its pairing dialog meanwhile); both give `Timeout`. Reconnects use the 133/257 rule below.
- Only `:core` sees `TransportError`; the UI sees `RingError`.
- **Error mapping:** `TransportError.toRingError()` turns every `TransportError` into `RingError.Transport(kind, message)`, which has the same kind names. One exception: a dropped link (`Gatt` with operation `TransportError.LINK`) becomes `RingError.Interrupted`, retryable for sync and the expected answer from a ring that belongs to another app.
- **One link at a time:** everything connects through `RingConnector.withRing(target) { … }` (the transport behind the app-wide `RingLinkGate`). A second caller gets "busy" instead of a second GATT client. With `isPatient` (Android's background sync) it tries again after a timeout or GATT error while connecting, holding the gate meanwhile. A build rule (`:architecture-tests`) rejects any other class, object, extension or top-level declaration that holds or takes a `RingTransport` (only `RingConnector`, `AppContainer` and `OneRingApplication` may), and any `connect(` call or `::connect` reference outside `RingConnector` and the platform transport files.
- `RingTarget.Remembered(peripheralId)` connects directly to the peripheral stored in `PairedRingStore` (`core/settings`, DataStore). With `bondedOnly` (background sync, and opening the app), Android gives `BondRequired` before connecting to an unbonded ring; iOS ignores it, because it doesn't tell apps about bonds. The caller (`SyncCoordinator`) passes the ID, so the transport needs no store.
- `Nearby` scans for the nearest ring: pairing, and Diagnostics' tier-0 "Test connection" on an unpaired phone. The transport can't tell whether the ring was reset.
- The transport **never** builds a `BleWriter` or talks to `RingSession`. `RingSessionAdapter` in `ffi/` does that.

## GATT layout (Ring 5)
| What | UUID |
|---|---|
| Oura service | `98ED0001-A541-11E4-B6A0-0002A5D5C51B` |
| Write (requests) | `98ED0002-…`, written with **response** (`WRITE_TYPE_DEFAULT`) |
| Notify | `98ED0003-…`, `98ED0004-…`, `98ED0005-…`, `98ED0006-…`. **0003 is required** (the main channel: without it the link fails at once); subscribe to whichever of the others the ring has |
| CCCD | `00002902-0000-1000-8000-00805f9b34fb` (a characteristic without a CCCD needs only `setCharacteristicNotification`) |
| Charging case service (**skip**) | `8BC5888F-C577-4F5D-857F-377354093F13` |

One notification can carry several events. Pass it through untouched. MTU: request 517 and expect about 247.

## Recognising the ring while scanning
Accept a device that advertises the Oura **service UUID**, **or** whose name contains "Oura". The name lives in the scan response, and a reset ring may advertise no name. **Reject** anything that advertises the charging-case service or has "charging case" in its name: it can win the scan race and reject the auth key. Log the first few non-matching devices (redacted) for diagnostics.

## Permissions (minSdk 26; two models, one seam)
- **Manifest:**
  - API 31+: `BLUETOOTH_SCAN` with `android:usesPermissionFlags="neverForLocation"`, and `BLUETOOTH_CONNECT`.
  - API 26–30 (legacy): `BLUETOOTH` and `BLUETOOTH_ADMIN` with `android:maxSdkVersion="30"`, plus `ACCESS_FINE_LOCATION` with `android:maxSdkVersion="30"`.
  - Always: `<uses-feature android:name="android.hardware.bluetooth_le" android:required="true"/>`.

  This mirrors open_health's manifest.
- **Runtime:** through the **`BlePermissions` seam** (`suspend fun ensureGranted(): PermissionResult`, where `PermissionResult` is `Granted | Denied(permanently: Boolean) | LocationOff | BluetoothOff | BluetoothNotReady`), implemented in `:androidApp` with an `ActivityResultLauncher` registered in `MainActivity`. The API-level branch lives **only here**.
  - On 31+, request SCAN and CONNECT.
  - On 26–30, request FINE_LOCATION, and also check that Location services are on: on those versions scans return nothing when Location is off. In that case, return `PermissionResult.LocationOff`.
- Shared UI shows the rationale text, and the ViewModel calls the seam. Without permission, the transport throws `TransportError.PermissionMissing`.
- The owner's phone is API 36.1, so the legacy path can only be checked on an API 26–30 emulator. That needs a system image that isn't installed, so installing it is a hard stop: ask first, or flag the path as untested.

## Shared by both platforms, in `core/src/commonMain/.../ble/`
- `OuraGatt`: UUIDs (as strings, compared in any case), the scan rules and the 0003 check.
- `GattOpQueue`: one operation at a time, on both platforms.
- `RingLinkState`: connected, running operation, frames, and what a drop or a close does to them. The platform callbacks only report events to it.
- `CoreBluetoothErrors`: iOS error codes → `TransportError`. It's in commonMain so Windows can test it.
- `BluetoothState`: what iOS's Bluetooth states mean for the user (permission result, transport error). Same reason.

Put new link logic here when it isn't tied to a platform API: it's then tested on the JVM and on Kotlin/Native.

## Android (BluetoothGatt), in `core/src/androidMain/.../ble/AndroidRingTransport.kt`
- `connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)`.
- **One GATT operation at a time.** `GattOpQueue` (each callback completes only an operation of its own kind, so a late MTU answer can't finish discovery) (Mutex plus `CompletableDeferred` per operation) runs MTU → discover → each CCCD write → each characteristic write. Retry `ERROR_GATT_WRITE_REQUEST_BUSY` up to 3 times with 50, 100 and 200 ms backoff. On API 33+, use the `writeCharacteristic(c, value, type)` and `writeDescriptor(d, value)` overloads. On API 26–32, use the deprecated `c.value = …` / `writeCharacteristic(c)` and `d.value = …` / `writeDescriptor(d)`. Put both behind one `if (Build.VERSION.SDK_INT >= 33)` helper.
- **Bonding is OS-level, not a ring command.** Don't call `createBond()` proactively. The ring demands encryption, and Android shows its pairing dialog.
  - If a CCCD write fails with `GATT_INSUFFICIENT_AUTHENTICATION` or `GATT_INSUFFICIENT_ENCRYPTION`, throw `TransportError.BondRequired`. The UI then asks the user to accept the pairing prompt, and retries once.
  - Bonding a new phone only works while the ring is factory-reset (ADR 0004), so it's part of the approved first-pairing flow.
- Status 133 (`GATT_ERROR`) or 257 (`GATT_FAILURE`) while connecting: close the GATT, wait about 1 s, reconnect (at most 3 tries). Any other status surfaces at once as a GATT error: `TransportError.CONNECT` if the link never came up (`RingLinkState.onLost`), `LINK` if it dropped. Only `CONNECT` is tried again by a background run. Always call `gatt.close()` on disconnect or close.
- `frames`: a `callbackFlow`/`Channel` fed from `onCharacteristicChanged`. **Close the channel on `STATE_DISCONNECTED` and on `close()`**, or fail it with the `TransportError`: `RingSessionAdapter` stops the Rust session as soon as `frames` ends. A `callbackFlow` that only `awaitClose`s never ends, so a dropped link would wait for Rust's reply timeouts. Override both the API 33+ `(gatt, c, value)` overload and the deprecated `(gatt, c)` one, which reads `c.value`, for 26–32. Buffer is unlimited, because frames must not drop.

## iOS (CoreBluetooth), in `core/src/iosMain/.../ble/`
- `IosBluetooth` owns the app's one `CBCentralManager`, shared by `IosRingTransport` and `IosBlePermissions`. **It's created on first use, never at launch**, because creating it shows iOS's permission dialog. Info.plist needs `NSBluetoothAlwaysUsageDescription` (`iosApp/project.yml`).
- **Every call on CoreBluetooth's objects runs on its serial queue**, reads included (`send`, `onQueue`), and callbacks arrive there too. CoreBluetooth holds delegates weakly, so keep a strong reference.
- Delegate callbacks that differ only in their Objective-C selector need `@ObjCSignatureOverride`.
- `IosGattLink`: connect → discover the service → discover characteristics → `setNotifyValue(true)` on each notify characteristic found (0003 required) → ready. Writes use `.withResponse`. No MTU step: iOS negotiates it.
- **Permission:** iOS asks once, so any "no" is `Denied(permanently = true)`. The transport never triggers the dialog; it throws `PermissionMissing`.
- **Errors:** `CBATTErrorDomain` and `CBErrorDomain` reuse the same numbers. ATT 5 and 15, and CB 14 and 15, mean `BondRequired`. CB 3, 6 and 7 mean the link dropped, even when a running operation reports them. A notification with an error ends the link. Turning Bluetooth off ends links without a disconnect callback, so the state callback ends them. Check `problem()` on the queue right before scanning or connecting: CoreBluetooth ignores the call while Bluetooth is off.
- **Connecting never times out by itself**, so a failed attempt must cancel the connection. `Remembered` gets 35 s (scan + connect time), because iOS waits for the ring's next advertisement inside the connect.
- Scan with duplicates on: the ring's name can arrive in a later report.
- CoreBluetooth hides MACs. `peripheralId` is `CBPeripheral.identifier`, which is different on every iPhone.
- An iPhone that also runs the official Oura app may already hold the ring's connection, and then the ring isn't found by a scan.

## Background (Android)
- Background sync (WorkManager, `docs/product.md`) connects with `RingTarget.Remembered` directly. **It doesn't scan in the background.** Connecting to a bonded device with the screen off is allowed.
- One run keeps trying for about 2 minutes (`RingSyncSchedule.CONNECT_PATIENCE`), because Doze gives only short breaks. Seen on the Pixel on 2026-12-24: one 15 s try in a break got no answer, and Android held the retry back until the phone was unlocked, 43 minutes later. Then it connected in 3 s.
- It passes `bondedOnly = true`: an unbonded phone ends in `BondRequired` before connecting, because the first subscribe would bring up the pairing dialog. Still to check on the Pixel: that the stored address still reads as bonded after a phone restart.
- Keep a link well under WorkManager's 10-minute limit. Sync is resumable, so it doesn't need a foreground service. If one is ever needed, it's type `connectedDevice` and needs an ADR.

## Background (iOS)
- Background sync (`BackgroundRefresh`, `IosBackgroundSync.kt`) connects with `RingTarget.Remembered`, without a scan. `bluetooth-central` in `iosApp/project.yml` keeps CoreBluetooth working when the app isn't on screen.
- iOS gives a run about 30 s, less than the 35 s connect timeout, so iOS ends a run that can't find the ring. That cancels the sync, which closes the link.
- No state restoration, so iOS doesn't start the app for Bluetooth events. That would need an ADR.

## Logging
Use tag `ble`. Log the operation names and statuses. **Never** log frame payloads in release builds (`isDebug` from `AppContainer`). Always redact the peripheral ID with `redactId()` (`security/Redact.kt`), which keeps the last 2 bytes.

## Reliability
- The ring sleeps off the charger, and BLE is much more reliable when it's on the charger. Say so in the pairing and first-sync UI.
- Only one central at a time: after the reset, the official app must be uninstalled.
- A dropped link means reconnecting and calling `sync` again, because the cursor is checkpointed per batch.

## Seen on hardware
Pixel 7 Pro (API 36.1), Ring 5 still paired with the official app, "Test connection" on 2026-12-22:
- Connected in about 2 s with status 0. MTU: 517 requested, 247 granted. Services were discovered, 0003 included.
- **Android's pairing dialog appeared at the first subscribe (0003).** The run got no further, so the other notify channels, `read_serial` and frames are still unproven.
- The owner tapped Cancel. The link ended with **status 147** (`GATT_CONNECTION_TIMEOUT`) about 8 s after the subscribe started, as a disconnect and not a failed CCCD write. So a refused bond can surface as `RingError.Interrupted`, not only as `BondRequired`: the pairing flow must handle both.
- No crash, no reconnect loop, and no bond left on the phone.

The owner's iPhone (sideloaded release build of `addac60`), same ring, still set up with the official app, "Test connection" on 2026-12-23:
- **"Connected to ring …"**: scan, connect, subscribe, the write and the reply with the serial all worked through CoreBluetooth and the Rust core. The test always uses the real core, also in demo mode.
- Not noted: whether iOS asked to pair, and whether the official app had already bonded the ring on this iPhone.
- Still unproven on iOS: auth, sync, long transfers and reconnects.

## Testing
- `commonTest` covers the shared link pieces; `iosTest` covers what the simulator can (byte conversion, no permission prompt).
- Host tests use `FakeRingTransport` (`:core-testing`), which replays scripted frames.
- Real BLE is checked only on the Pixel 7 Pro (the emulator has no BLE), using the `testing` skill's hardware checklist, and only when AGENTS.md "Hardware state" allows.
