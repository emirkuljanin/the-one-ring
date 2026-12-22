---
name: add-feature
description: End-to-end workflow for implementing any new feature in The One Ring (a screen, graph, metric, score, sync capability, setting or export). Use it first whenever the owner asks to add, build, show, make or implement something, before writing code. It resolves vague requests from docs/product.md without asking, builds missing prerequisites, picks the other skills to load, and defines when to stop and ask.
---

# Add a feature end to end

The owner should be able to say "build me a sleep graph" and get a finished, verified change **without being asked anything**, except at the hard stops.

## 0. Orient (read, don't ask)
1. `AGENTS.md`: the non-negotiables, **Status** (the phase and the hardware state) and the layer rule.
2. [`docs/product.md`](../../../docs/product.md): **what the request means**. Find the screen spec or feature default that matches. If none fits, choose the closest reasonable reading, and add it to `product.md` when the owner is likely to ask for it again.
3. `docs/data-model.md`: which JSON fields carry the data. If a field isn't listed, read the upstream source (path given there) and **add the field to the table**.
4. Skim `docs/adr/README.md` for constraints.

## 1. Decide or ask
- **Hard stop?** (`product.md` → "When to ask": tier 2/3 ring command, first real pairing or ADR 0004, deleting device data, changing a non-negotiable or ADR, new tool or toolchain bump, commit or push.)
  - If yes, do everything up to that point, then ask **one** clear question with your recommendation.
  - If the hard stop is only a small part of the request, build the rest and ask about that part in your reply.
- **Not a hard stop:** decide. Record each choice for the "Decisions I made" list in your reply, with the doc that justified it.

## 2. Prerequisites (building ahead)
Check `docs/status.md`. When a prerequisite is missing:
- **Pure code:** **build it now**, to its spec in `product.md`, ADR 0003 and the skills. That covers:
  - facade methods, DTOs, repositories
  - `SyncCoordinator`
  - `KeyVault` implementations, `PairedRingStore`, `SyncStatusStore`
  - nav shell, demo mode, `Log`/`Redact`
- **Hardware:** build it only if the request is about it. That covers the real BLE transport implementation, running pairing against a ring, and measurement enabling.
  - Otherwise code against the interface. Wire the `Unavailable*` stub in production, use the `:core-testing` fake in tests, and say so.
- The list in `docs/product.md` → "Building ahead" is the authority.

## 3. Plan the slice (bottom-up; skip unchanged layers)

| Layer | Where | Skill |
|---|---|---|
| Rust export | `rust/ring-bridge/src/*.rs` (only if the JSON lacks the data) | `rust-ffi-bridge` |
| Facade | `core/.../core/RingCore.kt` + `ffi/RustRingCore.kt` (+ `ffi/` mappers) | `kmp-conventions` |
| Platform seam | interface in `core` commonMain; implementation in `core/androidMain` (Context) or `:androidApp` (Activity) | `architecture`, `ble-transport` |
| DTO + mapper | `core/.../data/dto/`, `data/…Mapper.kt`, update `docs/data-model.md` | `health-data-and-scoring` |
| Repository | `core/.../data/<X>Repository.kt` (interface + impl) | `kmp-conventions` |
| Domain / trends / scores | `core/.../domain/{model,trends,scoring}/`, update `docs/scores.md` | `health-data-and-scoring` |
| Demo data | extend `SyntheticSummary` so demo mode shows the feature | `testing` |
| ViewModel + UiState | `composeApp/.../ui/<feature>/` | `compose-ui` |
| Screen + chart | `composeApp/.../ui/<feature>/<Feature>Screen.kt`, `ui/charts/` | `compose-ui` (+ `dataviz` for colours) |
| Wiring | `AppContainer.kt`, the nav shell destination | `architecture` |
| Fakes | `core-testing/.../testing/` (one fake per interface you add or extend) | `testing` |

Write an ADR first only when the `architecture` skill's ADR triggers apply.

## 4. Implement, with tests alongside
- Rust: unit tests in the same file (a scripted `BleWriter` for protocol paths).
- Kotlin: `commonTest` with `:core-testing` fakes and inline synthetic JSON. Never load the native library in host tests.
- Every UI state is reachable in previews: Loading, Empty, Error and Content.

## 5. Verify (the standard check from AGENTS.md)
```powershell
cd rust; cargo fmt --check; cargo clippy --all-targets -- -D warnings; cargo test; cd ..
.\gradlew.bat spotlessCheck detekt :androidApp:lintDebug :core:testDebugUnitTest :androidApp:testDebugUnitTest :composeApp:verifyRoborazziDebug :androidApp:assembleDebug
gitleaks git --staged
```
- UI: install on the emulator `Pixel_7_Pro_34` in **demo mode** and take a screenshot of the feature (`adb exec-out screencap -p`), saved to the session scratchpad. Demo screenshots may go in the PR, but never real data.
- **Data-gated paths** (export, features that need a real `ring.db` or a paired ring) can't be reached on the emulator yet. For those, the definition of done is: commonTest covers the happy path with fakes; the emulator shows the gated (disabled or empty) state; and the reply says the happy path is untested on device.
- BLE or ring: test on the Pixel 7 Pro with the `testing` skill's hardware checklist. Only possible when AGENTS.md "Hardware state" allows; otherwise say it's untested on hardware.
- iOS: CI (`ios.yml`) compiles it. Keep `iosMain` changes minimal.

## 6. Finish
- **Before pushing, run the `pre-push-qa` skill.** The gate blocks the push without it.
- Update docs: `data-model.md`, `scores.md`, `product.md` (new defaults), `ring-safety.md`, any ADR, the README roadmap, `docs/status.md` (what exists), and AGENTS.md **Status** when the phase changes.
- Reply with these sections:
  - **What changed**
  - **Decisions I made** (one line each, with source)
  - **Verified** / **Not verified**
  - **KMP notes** (1–3 sentences)
  - any hard-stop question, last
- Commit and push following AGENTS.md → Git workflow: run the standard check first, then check that CI goes green.
