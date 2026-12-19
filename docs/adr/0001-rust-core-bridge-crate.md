# 0001. Rust core through our own `ring-bridge` crate

- Status: Accepted
- Date: 2026-12-18

## Context
The ring protocol already works in Rust:
- [open_oura](https://github.com/Th0rgal/open_oura) (MIT) provides the transport-agnostic client (`oura-link`), the decoders (`oura-protocol`), the SQLite store (`oura-store`) and the metric algorithms (`oura-analysis`).
- [open_health](https://github.com/Th0rgal/open_health) (MIT) adds the dashboard summary (`oura-summary`) and a UniFFI surface called `oura-core`. Its iOS and Android apps link against `oura-core`.

`oura-core` is pinned to UniFFI 0.28. Gobley 0.3.x needs UniFFI 0.29.4 (see [0002](0002-gobley-and-pinned-toolchain.md)). Gobley also generates bindings for only one UniFFI crate per Gradle project, so a wrapper crate that depends on `oura-core` would not get bindings for `oura-core`'s exports.

## Decision
Our own crate `rust/ring-bridge` is the only UniFFI crate in the app.
- It ports `oura-core`'s glue code: the `RingSession` object, the `FfiTransport` that bridges to platform BLE, the sync drain and cursor recovery, and the JSON query functions. Every ported file carries the MIT credit header.
- It depends on open_oura and open_health crates as **git dependencies pinned to exact revisions**, which are listed in [`docs/upstream.md`](../upstream.md). `oura-summary` and the open_oura crates must stay on the revision pair that open_health itself uses, so their types unify.
- It does **not** export `factory_reset`, DFU, firmware or flight-mode calls (see [0004](0004-ring-safety-pairing-and-key.md)).

## Consequences
- We control the UniFFI version and the FFI surface.
- We can add exports we need, such as enabling measurements, reading feature status and reading the battery.
- There is no fork to maintain. Taking upstream fixes means bumping the pinned revs and re-porting any changes to the glue code, using the procedure in `docs/upstream.md`.
- About 900 lines of ported code are ours to maintain.

## Alternatives considered
- **Git dependency on `oura-core`:** UniFFI 0.28 vs 0.29 mismatch, and Gobley's one-crate limit.
- **Fork open_health and bump UniFFI:** we would maintain a fork of a whole workspace (CLI, desktop, DNA tools) just for one crate.
