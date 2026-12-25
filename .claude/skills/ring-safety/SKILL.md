---
name: ring-safety
description: Rules for anything that sends a command to the Oura ring or handles pairing, bonding or the 16-byte auth key, covering command tiers, what each RingCore/RingSession call sends, unattended sync, the approval wording to use with the owner, the key lifecycle (store-first, one-time backup display, import), and the factory-reset policy. Use before adding or calling any ring command, changing pair or sync, or touching key storage or display.
---

# Ring safety

The full table is in `docs/ring-safety.md`, and the decisions are in ADR 0004. This skill covers how to act on them.

## Hard stops: ask the owner in chat first, every time
- Any **tier 3** action: factory reset (`1a 00`), DFU, firmware, flight mode, soft reset, `rdata_clear`. These are not exported. Exporting one needs a new ADR **and** the owner's go-ahead.
- Any **tier 2** action: features (`set_feature_mode` and others), capture modes, profile writes, exercise start/stop, rdata configure. Ask before exporting it, and again before running it on the real ring. Three are exported. `measure_live` (live heart rate; building it was approved on 2026-12-25 for a simulated ring only) has never run on the real ring: **running it there needs a yes**. `set_step_data` (the ring's step data, on or off; building it was approved on 2026-12-25 for a simulated ring only): the owner ran it once, on, on 2026-12-25, and off has never run there. **Each run needs a yes**. The third is `set_measurements` (heart rate and SpO2, on or off; adding both was approved on 2026-12-23): **running either on the ring still needs a yes**, also when the owner taps "Enable" or "Turn off" at your suggestion.
- Any **real `pair()`**. The first one was on 2026-12-23 (AGENTS.md → Hardware state). The ring now holds our key and refuses another, so never suggest pairing it again or resetting it.

Approval wording (one action, its target and its effect, in plain words):
> I'd like to run **enable HR + SpO2 measurement** on your ring (serial …1234). It changes what the ring measures and uses more of its battery (tier 2). Device → "Turn off" can undo it, but that has never been tried on a real ring either. OK to run it once now?

An approval covers that one action on that one occasion.

## Not hard stops (go ahead)
- **Tier 0/1 inside a session:**
  - `sync`: auth, time sync, sleep-analysis trigger, history drain
  - reads such as `battery`, `firmware` and `feature_status`
  
  These need auth, so they run only inside a `RingSession` call that authenticates first. Manual, pull-to-refresh, app-opened and **unattended background** sync are all fine.
- **OS bonding** during the approved pairing flow, and reconnecting to an already bonded ring.
- Reading the database (no ring I/O at all).

## Factory-reset policy
Only the official Oura app resets the ring (the owner's decision). After the first self-pairing, the official app can't reach the ring. The plan is to bond both phones in the single reset window (ADR 0004 → Updates), so no later reset is planned. Never improvise one.

## Key lifecycle
1. **Store first, then pair.**
   1. `serial = RingCore.readSerial(ring)` (tier 0).
   2. `key = RingCore.mintKeyHex()`.
   3. **`keyVault.store(serial, key)`**, then `pairedRingStore.save(ring, keyNeedsBackup = true)`. An existing stored key is reused instead of minting. One that can't be read is replaced by a new key only with `replaceUnreadable = true`, after the user confirmed the warning. `KeyVault.load` throws `Failed` only when the entry is certainly unreadable, and `Interrupted` for every other problem. `DefaultPairingRepository.install` is the only code that does this.
   4. **Only then** `RingCore.pair(ring, existingKeyHex = key)`. Never `pair(ring, null)`.

   This way a verification failure after the ring accepted the key can never lose the only copy. The result is our `PairResult(serial, keyHex, minted)`, whose `toString()` redacts the key. The generated `PairReport` never leaves `ffi/`.
2. If pairing fails *after* storing, keep the stored key. The ring may hold it, and retrying with the same key is safe.
3. **One-time key backup display:**
   - **`RingSettings.keyNeedsBackup`** (in `PairedRingStore`) is the reminder. It's stored before the key is sent and ends only with "I've saved it", so it survives failed pairings and restarts. An imported key doesn't need it.
   - Only a stored reminder lets "Pair ring" show the key: `offerBackup(onlyIfDue = true)` decides from one `PairedRingStore.read()`. Never assume a reminder when that read fails.
   - The pairing repository (`offerBackup`) puts the key in the app-scoped **`KeyBackupTicket`** (`core/security`). It's an in-memory holder owned by `AppContainer`, so it survives Activity recreation and rotation, but **not** process death. It's never persisted, never in a `StateFlow`, never in `SavedStateHandle`.
   - ViewModels never see the key. The **composable** `KeyBackupCard` is the only place that draws it: it reads `ticket.peek()` while drawing, and has a Copy button (marked sensitive on Android; on iOS it stays on this phone and expires after 10 minutes). While it's visible it holds `SecureScreen.protect()` (FLAG_SECURE). Calls are counted, because two protected screens overlap during a transition. **iOS can't block screenshots:** `IosSecureScreen` covers the app in the app switcher and while the screen is recorded or mirrored, and the backup card and the import screen warn about screenshots (`blocksScreenshots`).
   - "I've saved it" calls `confirmBackup()`, which clears the ticket and the reminder, and `SecureScreen.clearCopiedSecret()`, which empties the clipboard if our key is still on it. It's off while no key is shown.
   - **"Back up ring key"** withdraws the key from the ticket (`withdraw(offer)`) whenever it leaves the screen, also on a tab switch. **"Pair ring"** does so when it's closed. A tab switch keeps its ViewModel, so there the key stays in memory (never on screen) until the user comes back or closes it.
   - Process death before confirming is harmless: the key is in `KeyVault`, the reminder is stored, and "Pair ring" opens on the backup step.
   - If `keyVault.store` fails, or the key doesn't read back the same, **stop**: `pair` never runs, so the ring never had that key and there is nothing to back up.
4. Re-show it later only through Device → "Back up ring key", which loads it from `KeyVault` behind a confirm step, with the same display rules.
5. **Import:** validate with `RingCore.isValidKeyHex()`, then `keyVault.store`. A different stored key is replaced only after a second yes. The typed key lives in the composable's `remember`, never `rememberSaveable`. Used after a reinstall, or on the second phone.
6. Every `sync` loads the key from `KeyVault` in the `SyncCoordinator` call and passes it straight to `RingCore.sync`. Keep it only in a local variable.

Never: log it, put it in exceptions, `toString`, analytics, the DB, files, persistent clipboard history, screenshots or git. Any class holding a key overrides `toString()`.

## Tests and tools never touch the real ring
Unit tests use the scripted `BleWriter` (Rust) and `FakeRingTransport`/`FakeRingCore` (Kotlin). Debug tools that touch hardware are manual and opt-in, tier 0/1 only.

## If the ring misbehaves
Charger on → toggle Bluetooth → force-stop the app → retry sync. Never suggest a reset as a fix. Escalate to the owner with redacted logs.
