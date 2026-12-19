# 0007. Enforce the architecture and safety rules in the build

- Status: Accepted
- Date: 2026-12-19

## Context
AGENTS.md, the skills and the ADRs describe rules that AI agents and humans must follow: layering, seams, DTO shape, fakes, ring safety, key handling, branding and toolchain pins. Written rules drift unless something checks them. The owner used Konsist on Android projects and wants a build to fail when the structure is broken.

## Decision
Three layers of enforcement, all running locally and in CI:

1. **`:architecture-tests`** (JVM module, [Konsist](https://docs.konsist.lemonappdev.com) 0.18.1 + JUnit 6).
   - Konsist parses source files rather than compiled targets, so it covers every KMP source set (`commonMain`, `androidMain`, `iosMain`) in one JVM test run.
   - It also text-checks the Rust bridge (ring command tiers), the toolchain pins, the docs (DTOs documented, ADR index complete) and the hex-key hygiene.
   - `:androidApp`'s `preBuild` depends on it, so **any `assembleDebug`/`installDebug` fails** on a violation. Its inputs are declared, so it is up to date (skipped) when nothing changed.
2. **Module-graph guard** in the root `build.gradle.kts`. Forbidden project dependencies (for example `:core` → UI, or `:core-testing` in a production configuration) fail at configuration time.
3. **Pre-commit hook** (`.githooks/pre-commit`, enabled with `git config core.hooksPath .githooks`): gitleaks on staged changes, plus a block on DB, key and capture files. CI runs gitleaks as well.

Rules only get stricter by default. **Relaxing or deleting a rule needs the owner's OK** (a hard stop), and so does changing a toolchain pin in `ToolchainAndDocsTest`, which is how the pins in ADR 0002 are locked.

## Consequences
- Agents get immediate, actionable failures: each message names the rule, the violations, and the doc to read.
- About 5 s is added to a build when Kotlin sources changed; nothing is added when they didn't.
- Konsist bundles its own Kotlin parser (Kotlin 2.0.x). Brand-new syntax may need a Konsist update; check this in the `toolchain-upgrade` skill when bumping Kotlin.

## Alternatives considered
- **ArchUnit:** works on JVM bytecode only, so it can't see `iosMain` or `commonMain` as such.
- **detekt custom rules:** heavier to write and maintain, and better for style than architecture. It could be added later for lint.
- **Only documentation:** drifts, as the dry runs showed.
