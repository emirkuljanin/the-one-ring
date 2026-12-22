---
name: toolchain-upgrade
description: Safely changing any pinned version in The One Ring (Kotlin, AGP, Gradle, Compose Multiplatform, Gobley, UniFFI, Rust, NDK, SDK levels, JDK), covering the compatibility matrix, the Gobley issues that drive the pins, the spike procedure, and when to switch to Plan B (plain UniFFI bindings without Gobley). Use for any dependency or toolchain bump, or build errors that look version-related.
---

# Toolchain upgrades

Most of the stack is pinned by **Gobley 0.3.7**'s limits (ADR 0002). Never bump one item in isolation.

## The chain of constraints
```
Gobley 0.3.7 ──► UniFFI =0.29.4  (rust/ring-bridge/Cargo.toml)
            ├──► AGP ≤ 8.13.2   (no AGP 9: gobley#153, fix PR #282 → 0.4.0)
            │       └──► CMP ≤ 1.11.x (1.12+ needs AGP 9) ──► Material3 1.11.0-alpha07
            ├──► Rust ≤ 1.99.x  (1.100 Cargo build-dir layout breaks K/N tasks: gobley#298)
            └──► No JVM desktop target (JNA direct-mapping crash with async+callbacks: gobley#259)
Kotlin 2.4.21: supports AGP 8.5–9.3, Xcode 26.4. Kotlin 2.5 deprecates androidTarget everywhere.
Gradle 8.14.9 runs on JDK ≤ 24 → JDK 21 through gradle/gradle-daemon-jvm.properties.
```

## Pins are locked by a test
`architecture-tests/.../ToolchainAndDocsTest.kt` asserts every pinned version. A bump updates that test in the same change, with the owner's OK. When bumping Kotlin, check that Konsist (it bundles its own Kotlin parser) still parses the sources.

## Before any bump
1. Check Gobley's releases and the issues above (`gh issue view 298 -R gobley/gobley`, etc.) and Gobley's `docs/docs/docs/3-bindgen.md` (its UniFFI mapping table).
2. Check the official compatibility tables: Kotlin ↔ AGP ↔ Xcode in the KMP compatibility guide; CMP release notes for its minimum AGP, compileSdk and Kotlin; the AGP release notes for the maximum API and minimum Gradle.
3. Write down the intended new versions, then check them against the chain above.

## Spike procedure
1. Work on a branch. Change `gradle/libs.versions.toml` and `rust/rust-toolchain.toml` / `Cargo.toml` together.
2. Run `cargo test` in `rust/`, the standard check from AGENTS.md (including `:composeApp:verifyRoborazziDebug`; re-record goldens only if rendering intentionally changed), and install on the emulator. Check `coreVersion()` and a sync on the phone if BLE-related libraries moved.
3. Push the branch, then start the iOS run by hand (`gh workflow run ios.yml --ref <branch>`). A branch push doesn't start one, and this run covers the tests, the simulator app and the iPhone release `.ipa`.
4. Write an ADR (superseding 0002 if the pins change meaningfully). Update `AGENTS.md` → Toolchain.

## Likely upgrade waves
- **Gobley 0.4 (AGP 9 support):** this unlocks AGP 9.x, CMP 1.13+, Kotlin 2.5 and maybe a newer UniFFI. Move the KMP modules to `com.android.kotlin.multiplatform.library`. `:androidApp` is already separate.
- **gobley#298 fixed:** move Rust to current stable.
- **UniFFI bump:** read the UniFFI changelog for proc-macro and callback changes. Regenerate the bindings and fix the `ffi/` mappers only.

## Plan B (drop Gobley) triggers
- Gobley can't build a needed target for more than 2 months.
- It blocks a security-relevant AGP or Kotlin update.
- A runtime crash with no workaround.

Plan B: generate UniFFI's official Kotlin bindings into `core/src/androidMain` (JNA), and Swift bindings into `iosApp`. Implement `RingCore` per platform (Android: the Kotlin bindings; iOS: a Swift-implemented interface passed in from the host, so the Kotlin interface uses callbacks instead of `suspend`). Everything above `RingCore` stays unchanged. That's why binding types never leave `core/ffi`.

## Libraries vs toolchain
Adding an ordinary library to the catalog is not a toolchain upgrade: follow `docs/product.md` → Libraries. This skill covers the **pinned** items (Kotlin, AGP, Gradle, CMP and its Material3, Gobley, UniFFI, Rust, NDK, SDK levels, JDK), which need the owner's OK.

## Never
- Don't upgrade during a feature change. Make it its own change.
- Don't add `strip = true` to Cargo profiles (it erases UniFFI metadata).
- Don't let Android Studio's "update available" prompts bump catalog versions unreviewed.
