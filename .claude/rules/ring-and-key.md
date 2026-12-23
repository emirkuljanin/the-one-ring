---
paths:
  - "rust/ring-bridge/**/*.rs"
  - "core/src/**/{ble,security,ffi}/**/*.kt"
  - "core/src/**/core/Ring*.kt"
  - "core/src/**/settings/*.kt"
  - "core/src/**/data/{Pairing,Sync,Connection}*.kt"
  - "composeApp/src/**/ui/{pairing,key}/**/*.kt"
  - "**/*SecureScreen*.kt"
---
# Ring commands and the auth key

You opened code that talks to the ring or handles its key. Follow the `ring-safety` skill (and `ble-transport` for Bluetooth) before changing it:
- Never add or call factory reset, DFU, firmware, flight mode, soft reset or `rdata_clear`. Tier 2 commands need the owner's approval.
- Never run `pair()` against the real ring: it has been paired since 2026-12-23 (AGENTS.md → Hardware state).
- Store first: the key is in `KeyVault` before the ring hears of it. Pairing never replaces a stored key it can read. An unreadable key is replaced only after a second yes, and so is any key on import. Report a key as unreadable only when that's certain.
- The key never goes into logs, errors, a `StateFlow` or `SavedStateHandle`. A key that is already backed up is shown only when the user asks.
- Decide from one `PairedRingStore.read()`, never from two reads.
