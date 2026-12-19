# 0004. Ring safety, pairing and the auth key

- Status: Accepted (one item still open, listed below)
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
4. **Pairing order:** pair a freshly reset ring with `pair(None)`. Re-pairing a reset ring with a key we already hold uses `pair(existing_key)`, so the history stays attributable.

## Open: bonding the iPhone
The iPhone is the user's main phone, but the iOS app is built later on a Mac. After the first self-pairing, the official app can no longer talk to the ring, so it cannot reset it again. Adding the iPhone later then needs one of these:
- **(a)** Bond the iPhone in the same post-reset window, using a generic BLE tool, before the iOS app exists. This is not verified to work.
- **(b)** Later, reset with the dock procedure. This is documented only for Ring 4 docks.
- **(c)** Later, run a one-off reset through our own code, which needs a Tier 3 approval.
- **(d)** Delay the first self-pairing until the iOS transport exists.

Decide before phase 2 pairing.

## Consequences
- Normal sync and display never require a dangerous command.
- Tier 2 and 3 actions are always visible and confirmed by the user.
- Uninstalling the app wipes Keystore and Keychain data, so the key backup step is not optional.
