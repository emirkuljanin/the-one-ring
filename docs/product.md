# Product spec and default decisions

This is the owner's standing answer to "what should it do?". If a request is ambiguous, **pick the default here, build it, and list it under "Decisions I made" in your reply.** The owner prefers that to being asked (they review and redirect afterwards).

To change a default, the owner edits this file. An agent may add new defaults here when it decides something the owner is likely to ask about again.

## When to ask, and when to decide

**Ask the owner first (hard stops), and only for these:**
1. Sending a **tier 2 or tier 3** command to the ring, or exporting a new one (`docs/ring-safety.md`).
2. Any **real `pair()`** on the ring. The first one was on 2026-12-23, with the owner present (ADR 0004).
3. Deleting or overwriting the owner's data on a device (DB restore or wipe, key deletion).
4. Changing a **non-negotiable** in `AGENTS.md`, or superseding an accepted ADR. That includes relaxing or deleting an architecture rule in `:architecture-tests` (ADR 0007).
5. Installing a new tool on the machine, or bumping a pinned toolchain version.
6. Tagging, creating releases, or publishing anywhere other than this GitHub repo. Commits and pushes to `main` are allowed (AGENTS.md → Git workflow).

**Decide yourself for everything else**, including:
- what a vague request means (use the screen specs below)
- the UI layout and the metrics shown
- whether to build ahead of the current phase (see "Building ahead")
- new pure-Kotlin code, and catalog libraries under the "Libraries" policy
- score formulas, which ship as **Proposed** (see Scores)

State each such decision in one line in the reply.

## Building ahead of the current phase
Features often depend on work that isn't built yet. [`status.md`](status.md) lists what exists.

**Pure-code prerequisites: build them as part of the request, to their spec.**
- facade methods, DTOs, repositories
- `SyncCoordinator`
- `KeyVault` implementations (Keystore/Keychain code)
- `PairedRingStore`, `SyncStatusStore` (DataStore)
- the nav shell, demo mode, `Log`/`Redact`

**Hardware prerequisites: build only when the request is about them.** That means the real BLE transport implementation, running pairing against a ring, and enabling measurements.
- Otherwise, code against the interface.
- In **production wiring**, use the `Unavailable*` stub from `:core` (for example `UnavailableRingTransport`). It throws `RingError.NotBuiltYet`, and the UI says that this part of the app isn't built yet (`error_not_built`).
- `:core-testing` fakes are only for tests.

**Minimum slice:** build what the request names, fully: data → domain → UI → tests → demo data. Then build only the frame it needs: the screen it lives on and the nav shell. Other sections of that screen's spec don't get built. "Show battery" builds the Device screen's battery card, not the whole Device screen.

**Verify** on the emulator in demo mode (below). Say plainly what wasn't verified on the ring.

## Demo mode (synthetic data)
- `AppContainer.ringCore` is a `SwitchingRingCore`: it uses `DemoRingCore` while `demoMode` is on (`core/src/commonMain/.../core/demo/`).
  - **Queries** return the JSON from `SyntheticSummary`. It's deterministic and seeded, covers **60 nights ending at `today`** from the injected `Clock` and `TimeZone` (so calendar windows are always full), and includes naps, gaps and a measurement-off stretch.
  - **`sync`** ignores the transport. It emits the stages `auth → setup → time → sync` with short delays, then returns a fake `SyncResult`.
  - **`pair`** isn't available.
- **When demo is on:** `isDebug && no ring paired`. The "Demo data" switch on the Device screen overrides it (either way, disabled while a sync runs), and is stored in `PairedRingStore`.
- **Runtime switching:** `AppContainer.demoMode: StateFlow<Boolean?>` comes from `PairedRingStore`. It's **null until the store has been read**, and everything that loads, syncs or pairs waits for it (`awaitKnown()`), background work included. `SwitchingRingCore(real, demo, isDemo)` delegates per call, so the switch applies without a restart. A switch reloads the summary and clears the last sync result. A load or sync that outlives the switch is thrown away, so made-up nights never pass for real ones. `DemoRingCore.coreVersion()` delegates to the real `RustRingCore`, so Diagnostics still proves the FFI works. `SyntheticSummary` fills `nights[].stages_full`, `series_t.spo2`, `device.battery_*`, `measuring` (everything on), `activity_daily` and `activity_profile` (today ends now), with one 5-night stretch without SpO2 values.
- **In demo mode:**
  - Diagnostics → "Test connection" is the exception: it always tests the real Bluetooth link and Rust core (tier 0 `read_serial`), so it works the same in demo mode
  - background sync is skipped (outcome `Skipped(demo)`)
  - data export is disabled, with the note "Not available with demo data"
  - pairing shows "Turn off demo data to pair" with a button that does it. `PairingRepository` refuses as well
  - key import on a phone that isn't linked to a ring asks to turn demo data off, because it has to read the serial
- **Where the generator lives:** `core/demo/SyntheticSummary` is the canonical generator. `:core-testing` re-exports it as `syntheticSummaryJson(nights, seed, today)` for fixtures.
- Demo mode is used for emulator checks, previews and README screenshots.

## App shell
- Bottom navigation (JetBrains `navigation-compose`, in the catalog) with the destinations **Today · Sleep · Heart · Oxygen · Activity · Device**.
- The first feature that adds a second screen creates this shell.
- On iPhones with iOS 26 or newer the bar is Apple's own, made of glass, and the pages scroll under it ([ADR 0011](adr/0011-glass-tab-bar.md)). Android and older iPhones have Material's bar, and the pages end above it. The tabs are the same.
- The app turns with the phone, on Android and iPhone (not upside down). Pages and bar stay clear of the notch. There is no separate landscape layout: a page is wider and scrolls more. A dialog's text scrolls where the screen is too low for it (`DialogText`).
- The phase 1 `CoreStatusScreen` moves to Device → "Diagnostics". The Device tab has a Diagnostics row at the bottom.
- Pull-to-refresh (which runs a sync) is on **Today** and **Device**. Other screens refresh from the same shared sync state.

## Screen specs (the default meaning of a request)

| Screen | Shows by default | "X graph" / "X trend" means |
|---|---|---|
| **Today** | Last night's sleep summary card, a resting-HR and HRV vs baseline card, last night's SpO2, today's steps and active kcal, our scores (once they exist), last sync time | — |
| **Sleep** | Last night's **hypnogram** (stages over time), totals (asleep, in bed, efficiency, deep/REM/light %), bedtime and wake time. Then our Rest score for that night. Below that, a **14-night** bar chart of asleep time, stacked by stage, and the 30-night skin temperature trend. A night picker covers the previous nights | "sleep graph" = the hypnogram, plus the 14-night chart below it. "temperature trend" = the skin temperature card |
| **Heart** | Resting HR (lowest overnight HR) and HRV (overnight RMSSD): 30-night line, 14-night median baseline band, last value vs baseline. Today's hourly HR bars from `hourly_hr_json`. At the top, "Live heart rate" ("Feature defaults" below) | "HR trend" = 30-night resting-HR line with the baseline band |
| **Blood oxygen** (tab "Oxygen") | Last night's average SpO2 and overnight curve, plus a 30-night trend with a baseline band. If SpO2 measurement is off, an explainer instead of an empty chart: it goes by the ring's own answer when there is one | "SpO2 graph" = the overnight curve. The app says "Blood oxygen" (nb: "Oksygen i blodet"), and "Oxygen" ("Oksygen") on the tab, where space is tight. This screen says once that it's also called SpO2. Code and docs keep SpO2 |
| **Activity** | Today's steps, active and total kcal, distance; a 14-day steps bar chart; the activity profile as movement by the hour. Then our Motion score for that day. Any of the 14 days can be picked. The screen says that everything is estimated, and for whom the calories are. Movement in bed counts as calories, not as steps | "steps graph" = the 14-day bars |
| **Device** | Ring serial (redacted to its last 4), firmware, **battery** (last value recorded at sync, its age and the history chart), last sync, event counts, sync button and progress, the Demo data toggle, data export, key backup/import, your details, Diagnostics | "battery" = the last synced reading |

Every window is in **nights** keyed by **wake date** (one main sleep per wake date, see `docs/data-model.md`).
- **Except activity:** its windows are calendar days, local midnight to midnight.
- Windows end at **today's** wake date, and missing nights are gaps.
- "Last night" means the newest main sleep. If that night isn't yesterday's, label it with its date ("Sun 14 Dec").
- Tapping a card on **Today** opens its tab: "last night" and Rest open Sleep, the heart card opens Heart, blood oxygen opens Oxygen, and Activity and Motion open Activity. Recharge has no tab of its own, so it opens Heart, which has the trends of resting HR and HRV.
  - The tab starts on what the card shows: the newest night, today, or the day Motion is about. A night or day picked there earlier is forgotten. The bottom bar still opens a tab as it was left, also after Android ended the app in the background: the picked night or day is still there.
  - A small gold arrow at the end of the title marks a card that can be tapped, here and on Device.
  - A screen reader calls each card a button, reads its score or values with it and says which tab it opens. Only the lines of "What moved it" are read one by one.
- The night picker covers the 60 nights the summary holds. Arrows step through the nights that exist, the title opens the list, and tapping a bar of the 14-night chart picks that night. A sync moves the screen on to the new night, unless an older one is picked.
- **Skin temperature** is only ever shown as the difference from the usual ("+0.2 °C"), never as a temperature: 34 °C would read like a fever thermometer. The headline is for the picked night, like the Rest score, and the chart marks that night. The chart shows the 30 nights up to today around 0, always covers at least ±0.5 °C so that ordinary nights look ordinary, and starts with the 6th night that has a value, because a night needs 5 before it.
- A night that is only partly staged says so, and its time asleep and efficiency are "—": the total would be too low. In the 14-night chart its bar is an outline ("Parts missing").
- When the ring sent no sleep stages, they are estimated from heart rate, movement and the ring's own asleep signal (data-model.md → Estimated stages), and the Sleep screen says so under the hypnogram. Today's "last night" card has a short "Estimated". The totals and the Rest score use them like any other night.
- "vs usual" compares the newest night with the nights before it, as a signed difference ("+2 bpm vs usual"), never as good or bad. With fewer than 5 earlier nights it says "Not enough nights yet (3/5)".
- **Time zone:** read once, when the app starts. After travelling, restart the app (the owner's decision, 2026-12-23: following it live isn't worth the complexity).
- Units: bpm, ms, %, °C deviation, min/h, steps, kcal, km, MET above rest.

## Pairing flow (Device → "Pair ring")
The screen can be built at any time. **An agent never runs it against the real ring without the owner's approval** (hard stop 2). The button stays enabled in the app, behind its own checklist and confirm step.
1. **Checklist (must tick all):**
   - "Ring was factory-reset in the official Oura app"
   - "Official app uninstalled"
   - "Ring is on its charger"
   - "A password manager is ready for the ring's key"

   Under it, a note for people with two phones: both must be paired, and checked in their Bluetooth settings, before either gets a key. Reaching the install question doesn't prove it (ADR 0004; [setup guide](setup.md#optional-a-second-phone)).
2. **Permissions:** the `BlePermissions` seam, with a rationale.
3. **Scan:** `RingTarget.Nearby`, 20 s timeout. Then **Bond:** the OS dialog ("accept the pairing request").
4. **Confirm:** `RingCore.readSerial`, then "Install a new key on ring …1234?". Then follow the store-first order (`ring-safety` skill): mint → `KeyVault.store` → `pair(existingKey = key)`.
5. **Key backup:** the `ring-safety` display rule. After that, **Done** offers "Sync now".

Errors (not reset, bond refused, not found) map to specific messages with a Retry. If a key is already stored, step 4 offers "re-install the existing key" (`pair(existingKey)`).

Defaults:
- **Two connections:** find the ring and read its serial, then disconnect, so the link isn't held while the owner decides. Installing reconnects to that ring and checks the serial again: another ring is left alone.
- **A stored key that can be read is never replaced by pairing.** One that can't be read gets its own step: "Import a key" comes first, and "Replace the key" leads to a confirm step that says the old key is gone for good (the owner's decision, 2026-12-23). The new key follows the same store-first order.
- **"Unreadable" has to be certain:** the entry is damaged, or was encrypted with a key the phone no longer has. Any other storage problem says "try again" and replaces nothing.
- **When replacing works:** only on a ring that was factory-reset. The official app can't reset a ring that uses our key (ADR 0004), so the texts point to a saved copy or the other phone first. They also say to keep any older copy until a sync has worked, because a ring that wasn't reset refuses the new key.
- **Known limit (Android):** if the phone's Keystore breaks for good, every try says "try again", and a new key can't be stored either. Nothing is sent to the ring. The way out is reinstalling the app and importing a saved key. Export the data first, because reinstalling deletes it and the app can't load an export again.
- **A failure after the key was sent** offers "Try again" (same key, asks for confirmation again) and "Try a sync", because the ring may already have accepted it.
- **A refused pairing request** shows up as `BondRequired` or as a dropped link. Both give the same advice.
- **Leaving the screen** doesn't stop an install: opening "Pair ring" again shows its progress or how it ended.
- **The backup reminder is stored** (`RingSettings.keyNeedsBackup`) just before the key is sent, so a failed pairing or a restart can't lose it. Until "I've saved it", "Pair ring" opens on the backup step and the Device screen says so.
- **A key that can't be shown** for its backup is either tried again (the storage didn't respond) or said to be lost, with "Import a key" and "Pair a ring" as the ways on.
- **"I've saved it" clears the copied key** from the clipboard, but nothing else that was copied since.
- **On iPhone** the key screens are covered in the app switcher and while the screen is recorded or mirrored. iOS can't block screenshots, so those screens warn about them. A copied key stays on that phone and expires after 10 minutes.
- **Settings that can't be read or saved** never crash the app: they are read again, demo data stays off meanwhile, no key is shown unasked, and Today and every action say what failed.
- **Installing and importing exclude each other**, so the key can't change while the ring is getting it.
- **Only pairing mentions a factory reset.** A failed import never does: that ring already has the right key.
- Error texts are fixed: messages from the core can contain the full serial.
- **The second phone** doesn't install a key: the confirm step links to "Import a key".

## Diagnostics: "Test connection" (Device → Diagnostics)
Connect, subscribe and call `RingSession.read_serial()` (**tier 0, no auth, no pairing**), then disconnect. It's safe on any ring and changes nothing on it. On a phone that isn't paired with the ring, the expected result is the link dropping or `BondRequired`. On a paired phone both are shown as problems. Agents may run it on the owner's phone when AGENTS.md "Hardware state" says the phone is attached.

## Diagnostics: "The ring's asleep signal"
How often the ring sent each value of its asleep signal (0 awake, 1 asleep, 2 unknown) over all the synced data, with the average heart rate and movement at those moments. The estimate's time awake rests on this signal (data-model.md → Estimated stages), and nobody has documented what 2 means. A value that never came says "Never sent". When the data can't be read, the card says that instead of "No readings yet". The counts have their own local query, which runs only while Diagnostics is open: when it opens, and again after a sync. In demo mode they are made up. No ring is needed.

## Your details (Device → "Your details")
Weight (kg, 30–250, "72.5" or "72,5"), birth year (ages 10–110) and sex, for the calories (ADR 0009). All three are needed to save.
- "Prefer not to say" uses the average of upstream's two formulas.
- The age is the one reached this year. Height isn't asked: nothing we show uses it.
- Saving or removing loads the summary again, so Activity and Today change at once. They say "for a man of 75 kg" until details are saved, and always that everything is estimated.
- Removing doesn't ask again: typing them in takes a few seconds.
- In demo mode the made-up calories follow the weight only.

## Feature defaults
- **Battery:** read the value the ring logged, which `summary_json.device.battery_*` returns after a sync. Don't send a live battery command: that would be a new ring interaction.
  - **Recorded at** = the timestamp of the newest `battery_history` point (exact). Fall back to `generated_at − battery_fresh_hours × 3600` when the history is empty. **Age** = `clock.now() − recordedAt`. Show it as "14:05 · 3 h ago".
  - Show a stale badge ("May be out of date") when the age is over 12 h or unknown. A reading more than 5 minutes ahead of the phone's clock counts as unknown ("Time unknown"): one of the two clocks is wrong.
  - The history chart shows `battery_history` as given: upstream keeps 14 days before the newest reading. Draw it as a single line, with a gap where two readings are more than 2 h apart, and a fixed axis from 0 to 100 %. A history shorter than 4 h isn't drawn: it could end up without a single time label.
  - "Event counts" is one number, all the events stored so far. Counts per kind belong in Diagnostics.
- **Sync (foreground):** a single app-scoped `SyncCoordinator` with a mutex, so only one sync runs at a time.
  - **One link to the ring at a time**, app-wide: sync, Diagnostics → "Test connection" and pairing all connect through `RingConnector`. A sync that finds the link held by another task ends `Skipped(Busy)`, manual included, and keeps the previous result on screen; a manual tap shows "The ring is busy with another task: try again in a moment" for a few seconds. A background run that can't reach the ring keeps the link for its 2 minutes, so "Test connection", the measurement switches and pairing can be told "busy" for that long. Android's background sync doesn't retry a busy link: it waits for the next period. The iPhone's waits for it, as long as iOS lets it run.
  - The UI shows the stage and progress. Known stages map to labels (`auth` "Connecting", `setup` "Preparing", `time` "Setting clock", `sync` "Downloading", `rebase` "Recovering history"). Other progress strings go only to the phone's log, in debug builds, with hex groups and every word that has a digit in it hidden.
  - "Last sync" comes from `quick_summary_json.device.last_sync_unix`, which persists across restarts.
  - Sync is resumable after the link drops.
  - **Retry classification** (`SyncOutcome.Failed.retryable`, used by background retries):
    - Retryable: link hiccups (not found, timeout, GATT error, Bluetooth still starting up), busy or locked storage, an interrupted session, and a failed session (`RingError.Failed` from the core).
    - Not retryable: no key or an unreadable key (the fix is importing it, or replacing it in "Pair ring"), Bluetooth or Location off, bonding required, a feature not built yet, and internal errors: a panic inside the Rust core or any unexpected error (`RingError.Internal`).
    - A missing permission is its own outcome, `PermissionMissing`.
  - Every run ends in a `SyncOutcome`, never a crash. An unexpected error shows only its type, never its message, which might hold a path.
- **Sync on opening the app** (both phones, `OpenSync`; the owner asked for it on 2026-12-23): starting the app, or bringing it back to the front, runs a sync by itself.
  - **When it's due:** the last sync with the ring that ran to the end, whoever asked for it, is 15 minutes old or more (or unknown, or ahead of the phone's clock). It goes by `SyncStatusStore.lastRingSyncAt`, not by the database's `last_sync_unix`, which also moves in a sync that broke off. After its own try it waits at least 1 minute, so turning the phone doesn't start another.
  - **Never** with demo data, without a paired ring, or on the pairing, key backup and key import screens, which need the ring for themselves (a trip to the password manager also counts as coming back). The new sync after one that broke off (below) checks the open screen again.
  - It joins a running sync. If that one breaks off, it starts one new sync: iOS can pause a sync together with the app, and it then fails when the app comes back. It shows like any other: the spinner on Today and Device, and the result on Device. Diagnostics calls it "App opened".
  - On Android it never brings up the phone's pairing dialog, like background sync. iOS doesn't tell apps about bonds, so an iPhone that lost its bond may show one.
- **Background sync (Android):**
  - WorkManager unique periodic work `ring-sync`, roughly every **4 h** with a 1 h flex, battery-not-low, exponential backoff from 10 min (10, 20, 40), so the ring has time to come back into range. The first run is about 3 h after the install.
  - **One run keeps trying to reach the ring for about 2 minutes** (`RingSyncSchedule.CONNECT_PATIENCE`), with 15 s for the ring to answer each try and 3 s in between. A phone that lies still runs jobs only in short breaks from its deep sleep (Doze), which can be hours apart, and a retry 10 min later misses the break. That happened on the Pixel on 2026-12-24. Only a connection that wasn't made is tried again like this: no answer, or a Bluetooth error while connecting.
  - **When the app joins the run**, that run makes at most one more try. If it was opening the app that joined, one sync of its own follows, so a ring that's away takes about 30 s. A run that starts while the app is already open isn't joined: "Connecting" can then stay for the 2 minutes, with "Sync now" off.
  - Up to 3 retries for retryable outcomes, then it waits for the next period. Android can hold a retry back until the phone is picked up.
  - Each run has a timeout of 8 min, under WorkManager's 10-minute limit. When the time is up, or the system stops the worker, the sync stops too: the link closes and the record says "stopped before it finished". A sync that already ended keeps its own record and still refreshes the summary. A timeout counts as retryable. If a manual pull joined that sync, it goes on for the user.
  - It connects to the bonded ring directly and never scans. It shows no notification of its own. It never brings up the phone's pairing dialog: without a bond the run ends in `BondRequired` before connecting (not retried).
  - It's skipped when demo mode is on or no ring is paired. If permission is missing, the outcome is `PermissionMissing` and there's no retry.
  - The outcome and time go to `SyncStatusStore` (DataStore), shown in Device → Diagnostics as "Last sync run" (manual runs too). Below it are "Last background sync" and, if it's another run, "Last failed background sync": opening the app syncs too, and a retry can work minutes later, so one line would hide what happened before.
  - **Scheduling:** enqueue it in `OneRingApplication.onCreate` with `ExistingPeriodicWorkPolicy.UPDATE`. Always schedule; the run itself skips when demo mode is on or nothing is paired.
  - **`SyncOutcome`** (`core/data`): `Success(inserted, eventsSynced)`, `Skipped(reason: Demo | NotPaired | Busy)`, `PermissionMissing`, `Failed(error: RingError, retryable: Boolean)`. Every kind of sync shares it.
  - **`SyncState`** (`core/data`, the `StateFlow` that `SyncCoordinator` exposes): `isSyncing: Boolean`, `stage: SyncStage?` (`Connecting | Preparing | SettingClock | Downloading | Recovering`), `eventsSynced: Int`, `lastOutcome: SyncOutcome?`, `lastSyncAt: Instant?`. On start, `lastSyncAt` comes from `quick_summary_json.device.last_sync_unix`, and a finished sync updates it in memory. A pull while a sync runs **joins** the running sync and doesn't start a second one.
  - **Demo:** in demo mode `SyncCoordinator` skips the transport, KeyVault and the paired check, and calls `DemoRingCore.sync` with a `DemoConnectedRing`.
- **Background sync (iPhone):** the owner asked for it on 2026-12-24. It uses Apple's background refresh (`BGAppRefreshTask`), so **iOS decides if and when it runs**. Reminders stay the safety net.
  - **When it asks:** iOS runs a request once, so every run first asks for the next one, at least **3 h** later. After a retryable failure, or when iOS ended the run, it asks again for 30 min later. When the app leaves the screen it asks at once, for 3 h later, and then moves that to 3 h after the last sync that ran to the end, but never sooner than 30 min (`BackgroundRefresh` in `core/data`).
  - **One run** is an ordinary `SyncTrigger.Background` sync, with the same skips, outcomes and lines in Diagnostics as on Android. It tries to reach the ring once. iOS gives about 30 seconds. When they're over the sync stops, and the next one goes on from the last saved batch. If the ring is busy, for example with a sync that was paused with the app, the run waits for it.
  - **It may show the phone's pairing dialog**, unlike Android's, but only if the iPhone lost its bond with the ring: iOS doesn't tell apps about bonds (`docs/ring-safety.md` → Bonding).
  - **Then it plans the reminders again**, before iOS pauses the app, so a sync that worked moves the "time to sync" reminder.
  - **Two background modes** (`iosApp/project.yml`): `fetch` for the runs, and `bluetooth-central` so that the link to the ring also works in the background. That should also let a sync go on when the phone is locked.
  - **It doesn't run** when Background App Refresh is off for the app, in Low Power Mode (which turns it off), or after the app was swiped away in the app switcher, until it's opened again. Diagnostics shows the first two.
  - **Diagnostics → "Background sync on this iPhone"** (iPhone only) says why none came: whether the iPhone allows it (Background App Refresh, Low Power Mode), when the app last asked and what iOS answered, and when iOS last started a run. The start is saved before the sync, so a run that iOS cuts short still shows (`BackgroundWakeStore`). After a run that failed or was cut short, the app asks once more, and the card doesn't show that request: saving it would take time while iOS is closing the app.
  - **It hasn't worked on the owner's iPhone so far** (2026-12-25). Not known: whether iOS refuses it for this install, never starts it, or ends it too early. That card is there to find out.
- **Data export:** "Export data" on the Device screen.
  - `backup_database` writes `AppPaths.cacheDir/export/one-ring-YYYY-MM-DD.db`, then the `FileExporter` seam lets the user save it (Android SAF `CreateDocument("application/vnd.sqlite3")`; iOS document picker, which takes the suggested name from the file). The copy is deleted in `finally`, and one left by a killed app at the next start.
  - It is a plain, unencrypted `.db`, compatible with open_health tools. It **never** includes the key, and the screen says so.
  - It's disabled when there's no `ring.db` yet or it's still empty ("Sync first"), and in demo mode.
  - **`ExportOutcome`**: `Saved(bytes: Long)` ("Saved (2.3 MB)"), `Cancelled` (silent), `Failed(reason, detail)` (what went wrong, and "Try again"). A copy that failed halfway is deleted, because half a database looks like a real export.
  - The user's own details (weight, birth year, sex) aren't in the file: they're settings.
  - File checks and deletes in commonMain use **kotlinx-io** (`SystemFileSystem`), which is allowed by the Libraries policy.
  - Import and restore are not built by default (that is hard stop 3).
- **Key backup:** shown once, right after pairing. Re-showing it is behind "Back up ring key" on the Device screen, with a confirm step. Import has its own screen ("Import ring key"): it changes nothing on the ring, reads the serial first when the phone isn't linked yet, and asks before replacing a different key.
- **Measurements (enable, turn off):** HR and SpO2 are off after self-pairing. Every sync asks the ring whether they're on (tier 0). The Device screen shows "Measurements on", "off" or "partly on", with "Enable" when something is off and "Turn off" when something is on. Each opens a confirm dialog that names both measurements, because the command sets both, and then sends a tier 2 command (`docs/ring-safety.md`). The card also says when this phone last did either, or only tried. The owner approved adding both (2026-12-23); running either on the real ring needs another yes. The card is hidden with demo data and without a linked ring. Before the first sync it says to sync, and after a sync without an answer it says that the ring didn't say. When the ring says it is still in the mode of a live measurement, the card says that one was cut off, and never calls the measurements off. "Enable" then sets heart rate to automatic, whatever it was before that measurement, and switches blood oxygen on too.
- **Step data (enable, turn off):** the ring can record how the finger moves, in more detail than today. It never counts steps itself, so this is only the first half of a real step count: the app keeps the data, and a formula of our own comes later, checked against walks with a known number of steps. Until then every step count in the app stays the estimate from movement, and the card says so.
  - It has its own card on Device, below "Measurements", so it can be decided on separately. The card works like that one: asked at every sync (tier 0), "Enable" or "Turn off" behind a confirm dialog (tier 2), what this phone last did, hidden with demo data and without a linked ring.
  - The owner approved **building** it, tested with a simulated ring (2026-12-25). **Running it on the real ring needs another yes.**
  - No model or numbers from Oura's app may be used for the formula (AGENTS.md, non-negotiable 4). open_oura's own step counter needs them, so it's not an option.
- **Live heart rate** (Heart, at the top, in every state of the screen): the pulse beat by beat, for up to a minute.
  - "Measure now" opens a confirm dialog, because it sends tier 2 commands: it changes how the ring measures, and then puts it back (`docs/ring-safety.md`). The owner approved **building** it, tested with a simulated ring (2026-12-25). **Running it on the real ring needs another yes.** Nobody has shown yet that a Ring 5 sends its beats this way.
  - The owner chose the picture from three designs: every heartbeat sends a ripple out from the number, and at the end the ripples settle into still rings, one per 5 seconds from the inside out, thicker where the pulse was faster, with an empty place where the ring found too few beats. It never draws an ECG curve: the ring only tells when the beats were.
  - The number is the pulse over the last 5 beats, and the result shows the average, the lowest and the highest ([scores.md](scores.md)). After 5 seconds without a beat the number goes away until the pulse is found again. A minute with fewer than 5 beats ends with a hint about the fit instead of a result; after "Stop" or leaving the screen there is no hint. Nothing is stored.
  - It ends after a minute, with "Stop", or about a second after the screen is left (turning the phone doesn't end it). Stopped while still connecting, it gives up the connection at once. The phone's screen stays on meanwhile.
  - If the app can't confirm that the ring is back to its usual mode, it says so and asks to sync: until then Device → Measurements doesn't say what is on, and afterwards it shows how the ring is set. The app never puts it back by itself later.
  - When the phone asks for less motion (Android: animations off; iPhone: "Reduce Motion"), the number, the countdown and the finished rings are shown without movement.
  - Demo data makes up the beats and connects to nothing. Without a linked ring or demo data the card is hidden.
- **A rejected key:** the ring answers, but holds another key (or none after a reset). The app says so, and asks to try once more and to back up this phone's key before importing another. It doesn't suggest importing or pairing again: on the phone that installed the key, that could replace the only good copy. Background sync doesn't retry it.
- **Reminders** (Device → "Reminders", both phones; the owner asked for them on 2026-12-24): one switch, off by default, and the app's only notifications. They are planned on the phone itself, without a server, and never sync or send anything to the ring.
  - **Time to sync:** 48 h after the last sync that ran to the end (`SyncStatusStore.lastRingSyncAt`), because Oura says a Ring 5 stores up to three days. Every sync that works moves it. Not with demo data, without a paired ring, or before the first sync.
  - **Renew the app** (iPhone): 48 h before this install stops opening. The app reads that date from the profile that signing puts into it (`embedded.mobileprovision`), and shows it on the card, with the year if it isn't this year. That profile also names the Apple ID's team and the phone: never log or show anything else from it. Without a profile there is no date and no reminder.
  - **Only between 9:00 and 21:00.** A time outside that waits for the next 9:00. So a sync reminder is planned 48 to 60 h after the sync, and the other one 36 to 48 h before the app stops opening.
  - **Permission:** switching them on asks the phone. Without its yes the switch stays off, and the card says to allow notifications in the phone's settings. It says the same when the permission is taken away later. Every time the app comes to the front it plans them again, in case they were allowed in the meantime.
  - **Once each.** A reminder isn't repeated, and a new plan takes a notification that is still showing away. Tapping it opens the app, which syncs.
  - **On Android** a WorkManager job shows it, and only if it's still due. Android may hold that job back for hours, most of all for an app that hasn't been opened for a while; one held back into the night waits for 9:00. How late it gets isn't known. **On iPhone** iOS itself delivers it, also when the app is closed, and shows it when the app is open too. Whether one still comes after the app has expired is untested.
- **Colours:** gold is for what can be tapped or is selected, blue is for data, and everything else is a warm neutral. One exception: the circle around the live heart rate is gold, like a ring, and can't be tapped. Light and dark follow the phone. Text has a contrast of at least 4.5:1, controls and chart marks at least 3:1, and the sleep stages stay apart for colour-blind eyes (`PaletteTest` calculates these). Deliberately fainter: gridlines, card borders and the "usual range" band, whose line keeps 3:1 on it. A chart's picked day has a gold frame and label on a pale neutral.
- **App icon:** a gold finger ring seen from above, with its sensors on the inside, on the dark background in light mode too. It must not look like Oura's logo, so never a plain circle seen from the front.
- **Language:** English (default) and Norwegian bokmål, chosen by the phone (ADR 0010). Every text a user can see or hear is in the translation files, in both languages. Norwegian follows Norwegian writing rules: "6,2", "ons. 23. des.", "87 %".
- **Units:** metric, 24-hour clock. Number and date formats follow the language of the texts.

## Scores
- Our scores, with our own names:
  - **Recharge**: recovery, the answer to "how recovered am I?". On Today, below "last night": the score, what it is with enough sleep and everything else at your usual, "What moved it" (signed points, no good or bad), what was left out, and a note while the confidence is low. No score says why
  - **Rest**: sleep quality and quantity, the answer to "how good was my sleep?". The whole card, worded like Recharge, is on Sleep for the picked night. On Today, between "last night" and Recharge, it leaves out what moved it and points to the Sleep tab
  - **Motion**: activity, the answer to "how active was this day?". Only a day that is over has one. The whole card is on Activity for the picked day; one that isn't says that it needs data from a later day, or how many earlier days there are while they are too few. On Today, below the activity card, it is about the last full day ("Yesterday"), leaves out what moved it and points to the Activity tab. Without a full day in the 14 days of that tab, Today doesn't show it
- Never use Oura's terms ("Readiness", "Sleep Score", "Activity Score", "Contributors" as a branded term).
- **Process:** write the formula into `docs/scores.md` with status **Proposed**, implement it with tests, and show it in the UI with a "beta" label. Then list it in the reply for the owner's review. The owner flips the status to **Accepted**. This is not a blocking question.
- **Inputs:** use upstream's per-night metrics (`rhr`, `hrv_ms`, stages, `asleep_min`, `skin_temp`, `breath_rate`, `spo2_mean`) as raw inputs. `sleep_debt.need_h` (personal sleep need) is also allowed, as the asleep-time target. Compute **our own** baselines in Kotlin, which keeps them transparent and testable. Don't present upstream's `sleep_score`, `digest`, `symptoms` or `vitals.*.baseline` as ours. They may appear only in Diagnostics, labelled "upstream reference".

## Libraries
- **Allowed without asking** (add to `gradle/libs.versions.toml` at a version compatible with the pins, and mention it in the reply):
  - kotlinx-* libraries
  - JetBrains KMP AndroidX ports (lifecycle, navigation)
  - AndroidX KMP libraries (DataStore)
  - AndroidX Android-only libraries used in `androidMain` / `:androidApp` (WorkManager, activity, core-ktx)
- **Write an ADR first** for a library that:
  - adds a Gradle plugin
  - adds native code
  - replaces an approach an ADR chose (for example Koin replacing manual DI, or a chart library replacing Canvas)
  - touches ring I/O, crypto or storage of health data
- **Applying a plugin that is already in the catalog** to another module (for example `kotlin-serialization` in `:composeApp`) is not "adding a Gradle plugin". No ADR is needed.
- **Ask the owner** before changing a pinned toolchain version, or installing anything on the machine (an SDK system image or emulator AVD counts) (hard stop 5).

## Later: easier for new users
The owner asked for these on 2026-12-23. All three are built: translations ("Language" above), a clearer name for SpO2 ("Screen specs" above) and the guide:

- **A general setup guide:** for someone with **one** phone, Android or iPhone, from installing the app to the first night: [docs/setup.md](setup.md). A second phone is an optional extra. The app's pairing checklist fits one phone too ("Pairing flow" above). When pairing, key backup or installing changes, update the guide. The [pairing day checklist](pairing-day.md) stays as the record of the first evening with two phones.

## Later: other ring features
The ring can do more that could be switched on and off like the measurements (the owner asked to keep these on the roadmap, 2026-12-23). Live heart rate and the switch for the step data are built ("Feature defaults" above); the rest isn't. Each is tier 2, so adding one and running it both need the owner's yes.

| Feature | What it would give | What is known (open_oura) |
|---|---|---|
| **Steps from the ring's step data** | A step count of our own instead of today's estimate from movement. The switch is built, the formula isn't | A Ring 5 accepted switching it on. It sends movement features, about every 30 seconds, never a count |
| **Workout heart rate** | Denser heart rate and movement during exercise | A Ring 5 accepted switching it on; it needs the ring's step data on first |
| **Raw optical signal** | The unprocessed pulse wave, only useful for our own analysis | A Ring 5 accepted switching it on; the most data by far, so probably hard on the battery |

Not worth planning: the ring's experimental, ambient light and research features. They gave no usable data, aren't supported on a Ring 5, or are locked.

## Out of scope unless asked
Apple Health / Health Connect export, a local LLM, ML sleep models, cloud anything, app-store release, multiple rings, accounts.
