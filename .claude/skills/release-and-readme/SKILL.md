---
name: release-and-readme
description: Portfolio polish and releases for The One Ring, covering semantic versioning across Android, iOS and Rust, the changelog, the README structure (architecture diagram, KMP learnings, credits, disclaimer), screenshots from synthetic data only, sideload and build instructions, and tagging. Use when bumping the app version, writing release notes, or improving README or portfolio material.
---

# Releases and README

## Versioning
- SemVer `MAJOR.MINOR.PATCH`, one version for the whole app:
  - `androidApp` `versionName` (and `versionCode` incremented by 1 on every release)
  - the iOS `CFBundleShortVersionString` (phase 4)
  - `rust/Cargo.toml` `workspace.package.version` (shown by `core_version()`)
- Pre-1.0 while the phases are in progress: phase N complete means `0.N.0`.
- Tag `vX.Y.Z` on `main` after CI is green. No store releases. Android ships as a debug-key-signed APK, attached to a GitHub release only if the owner asks.

## CHANGELOG.md
Keep a Changelog format (`## [0.2.0] - YYYY-MM-DD` with Added/Changed/Fixed). Write it for humans, and note ring-facing changes (new commands, with their tier) explicitly.

## README structure (portfolio)
1. Name, one-line pitch, status badge (CI), and a screenshot strip (**synthetic data**).
2. Disclaimer: not affiliated with Oura, not medical advice, personal project.
3. Features by phase, with ✅ or planned.
4. Architecture diagram (from `docs/architecture.md`) and a short "how bytes flow" paragraph.
5. **KMP learnings:** 5–8 bullets on what was shared vs platform-specific and why, Gobley/UniFFI, interfaces vs expect/actual, testing without native libraries. This is the portfolio value, so keep it concrete.
6. Build instructions (Windows/macOS), and the toolchain pins with a link to ADR 0002.
7. Privacy: data stays on the device, no cloud, how the key is stored.
8. Credits: open_oura and open_health (MIT, Thomas Marchand), Gobley, UniFFI. Link `THIRD_PARTY_NOTICES.md`.
9. Licence: MIT.

## Screenshots
Generate them from previews or a fake-data build. Never use the owner's real data. Store them in `docs/images/` (PNG/WebP, under 300 KB each). Check them for serials, MACs and names before committing.

## Release checklist
- [ ] `CHANGELOG.md` updated, versions bumped in every place listed above
- [ ] CI green (android + ios), and one `ios` run started by hand (`gh workflow run ios.yml`), which also builds the release `.ipa`
- [ ] `gitleaks dir .` clean
- [ ] README status and roadmap updated
- [ ] Tag created only when the owner asks, then pushed
