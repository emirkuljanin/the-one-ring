# Ring safety

This page covers what this app may send to the ring, and when. The decision behind it is [ADR 0004](adr/0004-ring-safety-pairing-and-key.md).

## Command tiers

| Tier | Meaning | Examples (oura-link `OuraClient`) | Rule |
|---|---|---|---|
| **0, read-only** | Reads state; the ring is unchanged | `serial` (no auth needed); `firmware`, `battery`, `hardware_id`, `capabilities`, `feature_status`, `feature_latest`, `rdata_state` (these need auth) | Free to use, but anything that needs auth runs only inside a `RingSession` method that authenticates first |
| **1, benign state** | Normal sync housekeeping | `authenticate`, `setup_app_stream`, `sync_time(_app)`, `check_sleep_analysis`, `drain_events` (asks the ring to make its newest events readable, then reads the history from our own position; it sends no acknowledgement) | Only inside `RingSession` methods. Manual, pull-to-refresh, app-opened and unattended background syncs are all allowed |
| **2, configuration** | Changes what or how the ring measures | `set_feature_mode`, `set_feature_subscription`, `live_heart_rate`, `set_feature_parameters`, `set_capture_modes`, profile writes, `exercise_start/stop`, `rdata_configure/stop` | Export only with explicit user approval in chat. In the app, only behind a confirm dialog. Run once and log it |
| **3, destructive / irreversible** | Erases data or bricks the link | factory reset (`1a 00`), DFU, firmware update, flight mode, soft reset, `rdata_clear`, `set_auth_key` on a provisioned ring | **Never.** Not exported from `ring-bridge`. Adding one needs a new ADR and the user's explicit go-ahead |

`pair()` installs a key with `set_auth_key`. That is safe **only** on a factory-reset ring: a provisioned ring rejects it without changing anything.

## What each `ring-bridge` call sends
Kotlin reaches the ring only through `RingCore.readSerial`, `RingCore.pair`, `RingCore.sync`, `RingCore.setMeasurements`, `RingCore.setStepData` and `RingCore.measureLive`, which call exactly the `RingSession` methods below (`core/ffi/RingSessionAdapter`). `RingCore.pair` takes a non-null key, so `pair(None)` can't be called from app code. Only `SyncCoordinator` calls `sync`, only `DefaultPairingRepository` calls `pair`, only `DefaultMeasurementSwitcher` calls `setMeasurements`, only `DefaultStepDataSwitcher` calls `setStepData`, and only `DefaultLiveHeartRateMeter` calls `measureLive` (a build rule checks these three, up to their confirm dialogs). Demo mode sends nothing, with one exception: Diagnostics → "Test connection" always uses the real core and link, so it sends `read_serial` (tier 0) even in demo mode. Every link goes through `RingConnector`, one at a time.

- `core_version`, `rmssd`, `summary_json`, `hourly_hr_json`, `asleep_signal_json`, `quick_summary_json`, `events_json`, `database_integrity`, `backup_database`: **nothing.** These are local SQLite reads.
- `summary_json` also hands the user's weight, age and sex to upstream in a local `profile.json`, removed after the query (ADR 0009). That isn't a profile write to the ring, which stays tier 2.
- `mint_key_hex()`: **nothing** (a local CSPRNG).
- `RingSession.read_serial()`: `serial` (tier 0, no auth). Safe on any ring.
- `RingSession.pair(existing_key?)`: `serial` (0), `set_auth_key` (reset ring only), `authenticate` (1). App code always passes the key it already stored (`ring-safety` skill → Key lifecycle).
- `RingSession.sync(db, key, progress)`:
  1. `authenticate`
  2. `setup_app_stream`
  3. `sync_time_app`, once. Whether the ring answered (a reply with tag `0x13`) only goes to the phone's log, in debug builds. What the reply says isn't fully decoded (open_oura's notes, from a Ring 3), so it isn't proof that the ring took the time. Without an answer the sync goes on and nothing is sent again
  4. `check_sleep_analysis(false)`
  5. `serial`, `firmware`, and `feature_status` for daytime heart rate, SpO2 and the step data (only to show whether they're on, or whether a live measurement was cut off; at most 3 seconds each, and the sync goes on without an answer). It doesn't look at the live subscription: only the next live measurement ends one that was left on
  6. `drain_events`, plus a cursor-probe drain if needed

  Steps 1–4 and 6 are tier 1; step 5 is tier 0.
- `RingSession.set_measurements(key, on)`: **tier 2**. Adding it was approved on 2026-12-23, first for switching on and then for off, for fakes only. The owner approved and ran "Enable" on the real ring once (2026-12-23), and Device says "Measurements on" since. "Turn off" has never run there. **Each further run needs the owner's approval.** It gives up after 30 seconds.
  1. `authenticate` (1)
  2. `feature_status` for daytime heart rate and SpO2 (0). If either can't be read, it stops here and changes nothing.
  3. `set_feature_mode(…, automatic)` or `(…, off)` (2), only for a measurement that isn't in that mode yet. Automatic is the mode the official app uses. Off was seen working for daytime heart rate on a Ring 3 (open_oura). We know of no record of it for SpO2, or for either on a Ring 5.
  4. `feature_status` again (0): this answer is the result, whatever step 3 said

  In the app it runs only from Device → "Measurements" → "Enable" or "Turn off", each behind a confirm dialog, never by itself. Every run is recorded on the phone before anything is sent (`RingSettings.lastSwitch`: on or off, and when), and a run without a record isn't sent. Importing the ring's key again, or pairing the same ring again, keeps the record; linking another ring starts without one. When the ring says that the run switched something, the record is marked as confirmed.
- `RingSession.set_step_data(key, on)`: **tier 2**. Building it was approved on 2026-12-25, for a simulated ring only. **Each run on the real ring needs the owner's approval.** The owner switched it on there on 2026-12-25, as they reported it. Off has never run there. It works like `set_measurements`, for one feature: `real_steps` (`0x0b`). It gives up after 30 seconds.
  1. `authenticate` (1)
  2. `feature_status` for the step data (0). If it can't be read, it stops here and changes nothing.
  3. `set_feature_mode(real_steps, automatic)` or `(…, off)` (2), only when it isn't in that mode yet. A Ring 5 accepted automatic (open_oura). We know of no record of switching it off again.
  4. `feature_status` again (0): this answer is the result, whatever step 3 said. A ring that was told "off" and is in any other mode afterwards is an error, unless it says automatic, which the app shows as still on

  When it's on, the ring records how the finger moves, as pairs of events (`0x7e`, `0x7f`). open_oura's tools split each pair into three 10-second parts, so we expect one about every 30 seconds, but haven't seen it on our ring. It never sends a step count. Only automatic counts as "on" in the app: what the ring records in its other modes isn't known. A sync stores them in `ring.db` like every other event, and nothing in the app uses them yet. In the app it runs only from Device → "Step data" → "Enable" or "Turn off", each behind a confirm dialog, never by itself, and with the same record on the phone (`RingSettings.lastStepDataSwitch`). The measurements' buttons don't touch it, and it doesn't touch them.
- `RingSession.measure_live(key, listener)`: **tier 2**. Building it was approved on 2026-12-25, for a simulated ring only. **It has never run on the real ring, and running it there needs the owner's approval.**
  1. `authenticate` (1) and `feature_status` for daytime heart rate (0), within 15 seconds. If the mode can't be read, it stops here and changes nothing.
  2. `live_heart_rate` (2) for 60 seconds, or until `finish_live()`: stream setup (1), then daytime heart rate's live mode and its subscription, sent again every 15 seconds.
     When the 60 seconds are over, upstream itself first writes automatic and no subscription (2). So a ring that was off is on automatic for a moment, until step 3.
  3. The mode from step 1 and no subscription (2), then `feature_status` (0) to check it: up to 3 tries, a second apart, 11 seconds at most. A ring that was already in live mode, left there by a run that was cut off, goes to automatic.

  A link that breaks during step 2 leaves the ring as it is: whether it leaves live mode by itself isn't known. The app then asks for a sync, whose step 5 reads the mode. It runs only from Heart → "Live heart rate", behind a confirm dialog, never by itself. Stopped before step 2, it sends nothing more. It changes nothing for good, so the phone keeps no record of a run. But when step 3 couldn't confirm the mode, or the link broke during step 2, the phone forgets what the last sync said about the measurements, so Device asks for a sync instead of saying "Measurements on".

  The question about the feature in steps 1 and 3 ends on its own answer and gets 3 seconds at most. The commands in step 3 don't wait for a reply: the question after them checks the result. That matters because a ring that keeps sending heartbeats never falls silent, and upstream's own questions wait for that. The key check in step 1 is upstream's own, so it has only the limit of 15 seconds for the whole step.

## Auth key rules
- `pair()` returns the only copy. Persist it to `KeyVault` before doing anything else, then show the one-time backup screen.
- Never log, print, toast, send to analytics, write to the database, write to files or commit the key. Redact it in `toString()` and `Debug` output.
- Uninstalling the app deletes the key on Android. On the iPhone it's uncertain: Keychain entries often survive, but [Apple doesn't guarantee either](https://developer.apple.com/forums/thread/36442). So treat the key as gone. The user's backup is the recovery path, through the import-key screen.

## Bonding
- OS-level BLE bonding is not a ring command. It happens through the phone's pairing dialog when the ring demands encryption.
- A sync that nobody asked for (background, or opening the app) never starts one on Android: it connects only to a ring the phone is already bonded with (`RingTarget.Remembered(bondedOnly = true)`). iOS doesn't tell apps about bonds, so an iPhone that lost its bond may show the dialog, also from a background sync when nobody is using the app. That is one more reason never to remove the ring in the Bluetooth settings.
- A freshly reset ring accepts bonds from any host. Once provisioned, it drops hosts that are not bonded. So bond every phone that needs access during the post-reset window, as part of the owner-approved first pairing.
- **Never remove a paired ring in a phone's Bluetooth settings**, and never advise it or pairing again when a paired phone gets `BondRequired`. That deletes the bond, and the ring may not accept a new one. On the iPhone `BondRequired` can also be a passing encryption timeout. Nobody has tried a lost bond on this ring.
- Pairing day (ADR 0004 → Updates): both phones bond in the same post-reset window, one pairs, and the other imports the key.

## Before touching hardware
- Tests never talk to a real ring. Use the scripted `BleWriter` in Rust or a fake `RingTransport` in Kotlin.
- Manual device checks follow [`testing` skill → hardware checklist](../.claude/skills/testing/SKILL.md).
- If a ring stops answering: put it on the charger, restart Bluetooth, then retry. Never "fix" it with a reset.
