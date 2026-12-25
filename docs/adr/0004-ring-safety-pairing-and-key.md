# 0004. Ring safety, pairing and the auth key

- Status: Accepted. Updated 2026-12-19: the bonding question is decided, and pairing is store-first (see "Updates")
- Date: 2026-12-18

## Context
- The ring holds exactly one 16-byte app-auth key. `pair()` mints it on the phone and returns it, and that is the **only copy**: the ring never reveals it again, and it is not in the database.
- Losing the key means a factory reset, which also wipes any events not yet synced.
- A factory-reset ring accepts BLE bonds from any host. Once provisioned, it drops a host that is not bonded.
- After you pair the ring yourself, its measurement features (daytime HR, SpO2) are **off** until something enables them.
- `sync` is not read-only. It authenticates, sets the ring clock, triggers sleep post-processing and ACKs the history cursor. None of this is destructive.

## Decision
1. **Only the official Oura app factory-resets the ring.** `ring-bridge` exports no `factory_reset`, DFU, firmware, flight-mode or soft-reset call. Adding one needs the user's explicit approval and a new ADR.
2. **Command tiers** (details in [`docs/ring-safety.md`](../ring-safety.md)):
   - Tier 0, read-only queries: free.
   - Tier 1, benign state such as auth, time sync, ACK and sleep analysis: part of normal sync.
   - Tier 2, configuration such as features and profile: only after the user confirms, once, with logging.
   - Tier 3, destructive: never in this codebase without a new ADR and explicit approval.
3. **Key lifecycle:**
   - Pairing persists the key to `KeyVault` **before** anything else happens: Android Keystore-wrapped storage, or iOS Keychain with `AfterFirstUnlockThisDeviceOnly`.
   - The app then forces a one-time "back up your key" step, so the user can copy it to a password manager.
   - An import-key flow restores it after a reinstall.
   - The key never appears in logs, crash reports, analytics, git or the database.
4. **Pairing order:** ~~pair a freshly reset ring with `pair(None)`~~. Replaced by store-first pairing, see Updates. Re-pairing a reset ring with a key we already hold uses `pair(existing_key)`, so the history stays attributable.

## Bonding the iPhone (was open; decided 2026-12-19, see Updates)
The iPhone is the user's main phone, but the iOS app is built later on a Mac. After the first self-pairing, the official app can no longer talk to the ring, so it cannot reset it again. Adding the iPhone later then needs one of these:
- **(a)** Bond the iPhone in the same post-reset window, using a generic BLE tool, before the iOS app exists. This is not verified to work.
- **(b)** Later, reset with the dock procedure. This is documented only for Ring 4 docks.
- **(c)** Later, run a one-off reset through our own code, which needs a Tier 3 approval.
- **(d)** Delay the first self-pairing until the iOS transport exists.

Decided: **(d)**. See Updates.

## Updates (2026-12-19)
- **Bonding: option (d).** The ring stays on the official Oura app until **both** the Android and the iOS pairing flows are built. Until then, phases 2–4 are built and verified against demo mode and fakes. The only on-device tests are tier 0 ones, such as "Test connection", and they are expected to be refused while the ring is provisioned to Oura.
  - **Why:** the iPhone is the owner's main phone. Waiting avoids an unverified iPhone bond (a) and a second reset (b, c). The work is expected to move fast.
  - **Pairing day** (owner present; the iOS build is sideloaded from the CI `.ipa`, see docs/ios.md):
    1. Optionally sync in the Oura app. Then factory-reset the ring there, and uninstall the Oura app on **both** phones.
    2. On both phones, forget any old Oura Bluetooth entry. With the ring on its charger, **bond both phones while the ring is still freshly reset.** Each app's pairing flow reaches the OS bond step (`BondRequired`) before any key is installed.
    3. Pair from one phone with store-first pairing, then back up the key to a password manager.
    4. On the other phone, use the key-import flow (no new key, no second reset).
    5. Sync both, then enable measurements (tier 2, approved on the day).
- **Store-first pairing replaces decision 4:** `readSerial` → `mintKeyHex` → `KeyVault.store` → `pair(existingKey = key)`. Never `pair(None)`: a verification failure after `set_auth_key` would otherwise lose the only copy of the key. `:architecture-tests` enforces this (ADR 0007).

## Updates (2026-12-23)
- **No history ACK.** The Context and decision 2 say that a sync acknowledges the history. The pinned upstream revision no longer sends that request: it reads from a position each phone keeps for itself. The tiers don't change. That two phones can both read everything follows from this, but hasn't been tried.
- **A gate before the key.** Reaching the install question doesn't prove that a phone is bonded, so the [pairing day checklist](../pairing-day.md) checks both bonds first.

## Updates (2026-12-24)
- **Uninstalling on the iPhone.** The Consequences say that uninstalling wipes Keychain data. In fact entries often survive it, and [Apple guarantees neither](https://developer.apple.com/forums/thread/36442). The decision doesn't change: count on the key being gone, so the backup step stays mandatory.
- **One phone.** The app's checklist no longer asks for two phones. The [setup guide](../setup.md) keeps the rule that every phone bonds before the ring gets its key.

## Updates (2026-12-25)
- **The tier 2 commands so far.** `ring-bridge` exports three: `set_measurements`, `measure_live` and `set_step_data`. [`docs/ring-safety.md`](../ring-safety.md) says what each one sends and what the owner approved. Decision 2 doesn't change. It says "once", and in practice that means that the user confirms every run, and that each kind of run on the real ring needs the owner's approval first.

## Consequences
- Normal sync and display never require a dangerous command.
- Tier 2 and 3 actions are always visible and confirmed by the user.
- Uninstalling the app wipes Keystore and Keychain data, so the key backup step is not optional.
