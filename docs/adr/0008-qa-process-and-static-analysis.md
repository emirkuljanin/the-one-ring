# 0008. Pre-push QA, static analysis, and UI and screenshot tests

- Status: Accepted
- Date: 2026-12-19

## Context
Code is now being written, mostly by AI agents. The build already enforces the architecture rules (ADR 0007). The owner wants every push reviewed first, with blocking issues fixed automatically and the rest decided by them. They also want CI to run unit, UI and screenshot tests, and to build only when those pass.

## Decision
1. **Pre-push QA for agent pushes** (`docs/qa.md`, `.claude/skills/pre-push-qa/SKILL.md`):
   - The automated checks run first. *(Changed 2026-12-24 at the owner's request: a docs check comes before them. It compares the README, `docs/` and the guidelines with the change.)*
   - Then two read-only review agents run in parallel: `qa-reviewer` for behaviour, tests, specs, safety and docs, and `code-analyzer` for quality, KMP, architecture, performance and security. Their definitions are in `.claude/agents/`.
   - Findings are rated **Critical / Major / Minor / Suggestion** on one shared rubric.
   - Critical and major findings are fixed automatically and re-reviewed (at most 3 rounds).
   - Minor findings and suggestions are put to the owner (mode `ask`). Once the app works, they become GitHub issues (mode `issues`).
   - Docs-only pushes get a light review.
2. **Enforcement:**
   - A Claude Code `PreToolUse` hook (`.claude/settings.json` → `scripts/qa-gate.sh hook`) blocks an agent's `git push` until HEAD has a pass marker. The marker is in `.git/qa-gate/`, so it's never committed. A linked worktree has its own HEAD and markers, in `.git/worktrees/<name>/qa-gate/`.
   - The hook fails closed on every error path. It also blocks the common ways to switch the git hooks off (`--no-verify`, `core.hooksPath`, `CLAUDECODE`). That list is best-effort. The backstop is a real-state check: any command that mentions commit or push is blocked unless `core.hooksPath` is `.githooks` (or, in a linked worktree, the main checkout's `.githooks` by full path) and both hook files exist and are not empty. The regression table for both layers is `scripts/qa-gate-test.sh`.
   - A second layer, the git `.githooks/pre-push` hook, checks the commits actually being pushed. It blocks agent shells (`CLAUDECODE=1`), and only warns the owner on their own pushes. It's active once per clone after `git config core.hooksPath .githooks`.
   - Agents other than Claude Code follow the same rule through AGENTS.md.
3. **Static analysis** (root build):
   - **Spotless with ktlint 1.8** (style `intellij_idea`) for formatting.
   - **detekt 1.23.8** for code smells and complexity. Its config is `config/detekt/detekt.yml`, with every relaxation commented.
   - **Android Lint** across the app and its modules. Errors fail the build. The pinned-version warnings are disabled, because ADR 0002 pins those versions on purpose.
4. **UI and screenshot tests:**
   - Compose UI tests run on **Robolectric** in `composeApp/src/androidUnitTest`.
   - **Roborazzi 1.82** compares screenshots with goldens committed in `composeApp/src/androidUnitTest/screenshots`.
   - The goldens come from synthetic preview data or demo mode only, rendered as a Pixel 7 Pro (`RobolectricDeviceQualifiers.Pixel7Pro`) on SDK 36 with native graphics.
   - The tolerance is 0.5 %, to absorb Windows/Linux anti-aliasing differences.
5. **CI order:**
   - `android.yml` runs `static`, `unit` and `ui` in parallel, and then `build` (`needs` all three).
   - `ios.yml` runs one job: commonTest on the iOS simulator, and then the app and a simulator screenshot. The `.ipa` is built only when a run is started by hand. *(Changed 2026-12-22 with the owner's OK. It was two jobs, `test` and `build`, but free macOS runners are scarce and each job waited for its own. The order is the same: no app without passing tests.)*
   - `ios.yml` skips pushes that only change docs, skills or scripts. `android.yml` runs on every push.
   - Failing jobs upload their reports and screenshot diffs.

## Consequences
- Each code push costs two review-agent runs and a few minutes of checks. Docs-only pushes cost one light pass.
- Pushes are slower but reviewed. The owner sees every non-blocking finding until the mode switches to `issues`.
- detekt 1.23 parses sources without type resolution, so it doesn't catch type-aware issues. The review agents cover that gap. Re-check detekt 2.0 when it's stable.
- Android Lint in AGP 8.13 bundles a Kotlin 2.2 analyzer, so it prints "incompatible version of Kotlin" metadata messages for our Kotlin 2.4 classes. They are noise: they don't fail the task, and Lint still checks the Android resources, manifest and Java/Kotlin APIs it can read. A later AGP fixes this (through `toolchain-upgrade`).
- When a UI change is intended, its screenshot goldens must be re-recorded (`recordRoborazziDebug`) and committed in the same change.

## Alternatives considered
- **Paparazzi:** Android-only layoutlib, with weaker Compose Multiplatform support than Roborazzi.
- **Google's Compose Preview Screenshot Testing:** still experimental, and tied to AGP versions we can't use (ADR 0002).
- **A single review agent:** less independent. Two lenses catch more, and they run in parallel.
- **Blocking the owner's pushes too:** the owner chose a warning instead.
