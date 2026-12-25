# The One Ring: guide for AI coding agents

A personal Kotlin Multiplatform app (Android + iOS) for an Oura Ring 5. It syncs **directly over BLE** with no Oura cloud, stores data locally, and shows sleep, HR, HRV, SpO2, activity and trends with **our own scores**. It is a portfolio piece in a **public** repo, and personal use only (no app stores).

This file is the single source of truth for every AI coding agent (Claude Code, Codex, Gemini CLI, Cursor, Copilot…), following the [AGENTS.md](https://agents.md) convention. `CLAUDE.md` only imports it.

**The owner is learning KMP.** When you make a KMP-specific choice (source sets, interfaces vs `expect`/`actual`, Gradle setup, Kotlin/Native interop, coroutines across FFI), explain it in a sentence or two in your reply.

## How to work here
- For any "add/build/show/make X" request, start with the **`add-feature` skill**. Skills are plain Markdown playbooks in `.claude/skills/<name>/SKILL.md`. Claude Code loads them as skills; other agents open and follow the file directly.
- **Don't ask the owner what a request means.** Resolve it with [`docs/product.md`](docs/product.md): screen specs, feature defaults and building ahead. Build it, then list your choices under "Decisions I made" in the reply.
- **Keep the checkpoint current** (`.claude/checkpoint.md`, local, gitignored): the task, its state, the next step, blockers and open questions, under 25 lines. **Overwrite it, never append**, when a task starts, at each milestone and before you stop. Claude Code loads it at every start and after every summary; other agents read it first. Check it against `git log` and `git status`, which win. Never put a key, a serial, a device ID or health data in it.
- **Keep the owner's Trello board current** ("The One Ring", through the Trello connector; without it, say in your reply which cards to move). The owner allowed this on 2026-12-24, for this board only.
  - Cards in To-Do can be picked up in any order, one at a time. The hard stops below still apply to them.
  - Move a card to In progress when its work starts, and to **Testing** when it's finished and pushed, with a comment that says how to check it. Only the owner moves a card from Testing to Done, after checking it by hand.
  - One card per feature: never add a separate card for verifying it. Add a card for new work or a follow-up, and look for an existing one first.
  - A card in Backlog isn't approved: don't build it. No card, in any list, is a yes to send a ring command. The label "Needs you" marks what only the owner can do.
  - Never put a key, a serial, a device ID or health data on a card.
- **Ask only at the hard stops** listed in `docs/product.md` → "When to ask":
  - tier 2 or 3 ring commands
  - any real pairing (the first one was on 2026-12-23: ADR 0004)
  - deleting or overwriting device data
  - changing a non-negotiable or an accepted ADR
  - new tools or pinned version bumps
  - tags, releases, or publishing anywhere other than this repo (commits and pushes to `main` are allowed: see "Git workflow")

## Non-negotiables
1. **Ring safety.** Never call, add or export a factory reset, DFU, firmware, flight-mode, soft-reset or `rdata_clear` command. Tier 2 commands (features, profile, capture modes) need the owner's approval. See `docs/ring-safety.md` and the `ring-safety` skill.
2. **The auth key** (16 bytes, 32 hex) is the only copy. It lives only in `KeyVault` (Keystore/Keychain).
   - Never commit, log, print, toast or put it in errors or analytics.
   - Never keep it in ViewModel state. The key-backup display rule is in the `ring-safety` skill.
3. **No real health data in git.** No `*.db`, captures, logs or real screenshots. Fixtures and demo data are synthetic. Run `gitleaks git --staged` before committing (`secrets-and-privacy` skill).
4. **No Oura proprietary assets or names.** No models, firmware, decompiled code or brand assets, and none of Oura's score names. Credit open_oura/open_health and keep their MIT notices.
5. **Pinned toolchain.** Don't bump Kotlin, AGP, CMP, Gobley, UniFFI, Rust or Gradle except through the `toolchain-upgrade` skill and with the owner's OK. Adding catalog libraries follows `docs/product.md` → Libraries.

## Repo map
```
rust/ring-bridge/   The only UniFFI crate (Rust). Ports open_health's oura-core glue. Pinned upstream revs.
core/               KMP library + Gobley.
                    RingCore facade; ffi/ is the only place that imports bindings.
                    ble/, security/, data/ (DTOs, repos, SyncCoordinator),
                    domain/ (models, trends, scoring), demo/, platform/
core-testing/       Fakes and synthetic data for tests. Test-only dependency.
architecture-tests/ Konsist + text rules that enforce this file. They run on every Android build (ADR 0007)
composeApp/         Compose UI, ViewModels, theme, navigation, AppContainer, translations (composeResources/). iOS framework "ComposeApp"
androidApp/         Application (owns AppContainer), MainActivity, manifest, Activity-bound seams, workers
iosApp/             SwiftUI host + XcodeGen spec (project.yml). Built on GitHub Actions; see docs/ios.md
docs/               product.md (what to build), status.md (what exists), architecture.md, adr/, data-model.md (JSON field map),
                    scores.md (metrics, trends, scores), ring-safety.md, upstream.md, research/
.github/workflows/  android.yml: static, unit, ui, then build. ios.yml: tests, then the app, in one job (ADR 0008)
config/detekt/     detekt rules. scripts/: qa-gate.sh (QA gate), checkpoint.sh (session checkpoint). .claude/agents/: the review agents
                    .claude/rules/: reminders Claude Code loads when it opens a matching file
```
Packages:
- `emirkuljanin.one.ring.core.*` (`:core`)
- `….core.testing` (`:core-testing`)
- `emirkuljanin.one.ring.ui.*` (`:composeApp`)
- `emirkuljanin.one.ring.android` (`:androidApp`)

Generated bindings live in `emirkuljanin.one.ring.core.ffi.bindings`. The app ID is `emirkuljanin.one.ring`.

## Layering (ADR 0003)
`Composable → ViewModel → Repository / SyncCoordinator → RingCore facade → bindings → Rust`
- Binding types (`RingSession`, `BleWriter`, `PairReport`, `SyncException`, …) never leave `core/…/ffi`. Map them to our own types there.
- Platform behaviour goes behind interfaces declared in `core` commonMain:
  - Context-only implementations go in `core/src/androidMain`.
  - Activity-bound ones (permissions, file pickers, FLAG_SECURE) go in `:androidApp`.
  - `expect`/`actual` is only for tiny pure facts.
- Paths come in as `AppPaths`, injected by the platform entry point.
- Blocking FFI runs on an injected dispatcher (default `Dispatchers.Default`), never on Main.
- `commonTest` can't load the native library (host JVM), so tests use fakes from `:core-testing`.

## Toolchain (pinned, see ADR 0002)
- Kotlin 2.4.21 · AGP 8.13.2 · Gradle 8.14.9 · CMP 1.11.1 (Material3 1.11.0-alpha07)
- Gobley 0.3.7 · UniFFI =0.29.4 · Rust 1.99.1 (`rust/rust-toolchain.toml`) · NDK 28.2.13676358
- compile/target SDK 36, minSdk 26 (API 26–30 use the legacy BLE permission path; see the ble-transport skill)
- JDK 21 for Gradle, downloaded through `gradle/gradle-daemon-jvm.properties`
- Libraries available in the catalog: coroutines, serialization, kotlinx-datetime, navigation-compose, Compose resources, DataStore Preferences, lifecycle, kotlinx-io, WorkManager (Android only)
- Test and analysis tools in the catalog (ADR 0008): junit4, Robolectric, Roborazzi, compose ui-test, androidx ui-test-manifest; plugins detekt, Spotless (ktlint), Roborazzi

## Environment
- Development happens on **Windows 10**, with a **Pixel 7 Pro (Android 16, API 36.1)** and the emulator AVD `Pixel_7_Pro_34` (API 34, for demo mode).
- **iOS is built only by CI** (`ios.yml` on a macOS runner): tests, a simulator launch with a screenshot, and (only in runs started by hand) an unsigned `.ipa` the owner sideloads from Windows (`docs/ios.md`). Windows can't compile `iosMain`, Swift or Apple Rust targets, so push and read the CI log. Keep iOS code thin. A Mac is optional.
- `local.properties` (gitignored) holds `sdk.dir`. Cargo lives in `%USERPROFILE%\.cargo\bin`. Use PowerShell for Windows commands.
- The emulator has no BLE, so use **demo mode** there (`docs/product.md`). Real ring work needs the phone.
- Ask before installing any tool.

## Commands (the standard check, run all of them)
```powershell
cd rust; cargo fmt --check; cargo clippy --all-targets -- -D warnings; cargo test; cd ..
.\gradlew.bat spotlessCheck detekt :androidApp:lintDebug :core:testDebugUnitTest :androidApp:testDebugUnitTest :composeApp:verifyRoborazziDebug :androidApp:assembleDebug   # assemble also runs :architecture-tests
.\gradlew.bat spotlessApply                  # fix formatting
.\gradlew.bat :composeApp:recordRoborazziDebug   # re-record screenshot goldens after an intended UI change
.\gradlew.bat :androidApp:installDebug        # then check on the emulator (demo mode) or the phone
gitleaks git --staged                         # before every commit
```

## Enforcement (the build checks these rules: ADR 0007)
- **`:architecture-tests`** (Konsist) runs on every `assembleDebug`. It checks:
  - layering: bindings only in `core/ffi`, no platform APIs in commonMain, no fakes in production
  - ViewModel + UiState pairs, DTO shape, a fake for every `:core` interface, `actual` file naming, no `expect class`
  - logging through `core/log`
  - ring command tiers in Rust, store-first pairing, key redaction, no Oura score names, no real keys
  - no texts in shared UI code, and every language complete (ADR 0010)
  - colours only in `ui/theme`, and the Android launch window in the theme's background
  - one app icon drawing for Android and iOS, in the theme's colours
  - toolchain pins, DTOs documented, ADR index complete
- The **module-graph guard** (root `build.gradle.kts`) fails the build on forbidden module dependencies.
- **Static analysis and UI tests** (ADR 0008): `spotlessCheck` (ktlint), `detekt`, Android Lint (`:androidApp:lintDebug`), and Compose UI and Roborazzi screenshot tests (`:composeApp:verifyRoborazziDebug`). CI runs them before building.
- The **pre-commit hook** (`.githooks/pre-commit`; enable it per clone with `git config core.hooksPath .githooks`) runs gitleaks and blocks data and key files.
- When a rule fails, **fix the code**. A new rule may be added when it encodes an existing guideline. **Relaxing or deleting a rule, or changing a pin in `ToolchainAndDocsTest`, needs the owner's OK** (hard stop).
- Rule sources: `architecture-tests/src/test/kotlin/.../architecture/`. Run them alone with `.\gradlew.bat :architecture-tests:test`.

## Definition of done
- [ ] The standard check passes
- [ ] Tests added: Rust unit tests; `commonTest` with `:core-testing` fakes; synthetic inline fixtures
- [ ] Layering respected, and no binding types outside `core/…/ffi`
- [ ] Docs updated as the change needs:
  - `data-model.md` for fields used
  - `scores.md` for metrics, trends and scores
  - `ring-safety.md` for ring commands
  - `product.md` for new defaults
  - `status.md` for what now exists
  - both translation files for every new text (ADR 0010)
  - an ADR for structural decisions
  - the README roadmap
- [ ] Privacy: no key, no real data, gitleaks clean
- [ ] UI checked on the emulator in demo mode. BLE or ring changes checked on the phone, or flagged as untested on hardware
- [ ] Reply lists **Decisions I made**, what was verified and what wasn't, and the KMP notes

## Git workflow
- **Commits:** a precise title line, then a blank line and a few short `- ` bullets of what was added or changed. **No `Co-Authored-By` or other attribution trailers.** The author is `Emir Kuljanin <emirkuljanin@gmail.com>` (set in this repo's local git config). Never use another email.
- **Pre-push QA is mandatory for agents** (`pre-push-qa` skill, `docs/qa.md`, ADR 0008). It compares the README and docs with the change, runs the checks, then the `qa-reviewer` and `code-analyzer` agents; fixes critical and major findings; and asks the owner about minor findings and suggestions (mode `ask`). A Claude Code hook blocks `git push` until HEAD has a recorded pass. Never bypass it.
- **Commits need the git hooks on.** In Claude Code, any command that mentions commit or push is blocked unless `core.hooksPath` is `.githooks` (in a linked worktree, the main checkout's `.githooks` by full path is fine too). Enabling it is a one-time owner step per clone: `git config core.hooksPath .githooks`. If it's off, stop and ask the owner.
- **Pushing to `main` is allowed** once QA has passed. The gitleaks pre-commit hook must pass too. Never use `--no-verify`, force-push or rewrite pushed history.
- **Fixing a failing GitHub build is in scope, with no need to ask.** Read the failed job log (`gh run view <id> --log-failed`), fix the root cause, push, and confirm the next run. Don't relax an architecture rule or a pin to make it pass (hard stop).
- Repo: https://github.com/emirkuljanin/the-one-ring (public). CI: `android.yml` (ubuntu) and `ios.yml` (macOS).

## Glossary
- **Key backup:** showing or copying the ring auth key once, so the owner can store it in a password manager.
- **Data export:** writing `ring.db` to a user-chosen file with `backup_database`. It never includes the key.
- **Auto Backup:** Android's cloud backup. Disabled (`allowBackup=false`).
- **Day:** a wake date (`wake_ymd`), except for activity, which uses calendar days.
- **Main sleep:** the longest sleep with 3 h or more in bed for that wake date.
- **Demo mode:** synthetic data instead of the ring.

## Skills (playbooks in `.claude/skills/<name>/SKILL.md`)
| Skill | Use when |
|---|---|
| `add-feature` | **Start here** for any new feature. It runs the end-to-end checklist |
| `pre-push-qa` | **Before every push**: checks, the two review agents, fixes, owner decisions, the gate record |
| `architecture` | Placing code, seams, wiring, `AppContainer`, writing an ADR |
| `kmp-conventions` | Shared Kotlin: source sets, coroutines, serialization, time, errors, iOS interop |
| `rust-ffi-bridge` | Changing `rust/ring-bridge`, ring sessions, regenerating bindings |
| `ble-transport` | Android BluetoothGatt or iOS CoreBluetooth transport, permissions, bonding |
| `ring-safety` | Anything that sends a ring command; pairing; key handling |
| `secrets-and-privacy` | Key storage, logging and redaction, fixtures, screenshots, export |
| `health-data-and-scoring` | Summary JSON, metrics, trends, scores |
| `compose-ui` | Screens, nav shell, charts, demo-mode previews, sync UI |
| `testing` | Fakes, fixtures, commands, CI, the hardware checklist |
| `toolchain-upgrade` | Pinned version bumps, Gobley issues, Plan B |
| `release-and-readme` | Versioning, changelog, README, screenshots |

## Status (update when it changes)
- **Phase 1 is done on Android and iOS.** `core_version()` renders on the Android emulator (2026-12-18) and on the iOS simulator in CI (2026-12-19). Both CI workflows are green.
- **The ring is paired with both of the owner's phones** (2026-12-23, ADR 0004), and syncing works on both. The owner tested `79985a2` on both on 2026-12-24 and said it all looks good, the first real night included. **Next:** the cards in To-Do on the Trello board.
- **Built so far:** [`docs/status.md`](docs/status.md) lists what exists and what doesn't. Read it before building a prerequisite, and update it with every feature.
- **Hardware state** (as the owner reported it on 2026-12-23):
  - The ring holds **our own key**, and the official app can't reach it any more. **Never suggest a reset or another pairing as a fix**: we have no way to reset it (`docs/pairing-day.md` → "If something goes wrong").
  - The iPhone (sideloaded) and the Pixel 7 Pro (API 36.1) both hold the key. **Never uninstall the app or clear its data on either phone.** A free Apple ID's install stops opening after 7 days: install the new version over it (`docs/ios.md`).
  - The owner switched the measurements on with "Enable". Device says "Measurements on" (2026-12-24). Running "Enable" again or "Turn off" needs its own approval (tier 2). The same goes for the step data, which the owner switched on with "Enable" on 2026-12-25.
  - The Pixel is plugged in over USB when the owner is testing; check `adb devices` first. Running "Test connection" (tier 0) and installing a new version over the old one are allowed.
  - Every sync sets the ring's clock from the phone, so automatic date and time must stay on, on both phones. Both apps also try to sync by themselves every few hours (seen with the real ring on the Pixel on 2026-12-24, and the owner closed that check on 2026-12-25; the phone decides when). On the iPhone it hasn't worked so far (2026-12-25): Diagnostics → "Background sync on this iPhone" is there to find out why.
  - What the phones hold is now **real health data**: never pull the database, screenshots or logs with readings into the repo.
