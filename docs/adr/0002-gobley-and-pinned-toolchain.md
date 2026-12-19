# 0002. Gobley for bindings, with a pinned toolchain

- Status: Accepted
- Date: 2026-12-18

## Context
[Gobley](https://gobley.dev) generates Kotlin Multiplatform bindings from a UniFFI crate. It also builds the Rust library for each target from Gradle:
- the cdylib with JNA on Android and the JVM
- the staticlib with cinterop on iOS

As of December 2026 (Gobley 0.3.7, released 2025-10-08) it has these limits:

| Constraint | Effect |
|---|---|
| Gobley 0.3.1–0.3.7 bindgen targets UniFFI **0.29.4** | `ring-bridge` pins `uniffi = "=0.29.4"` |
| No AGP 9 support yet ([#153](https://github.com/gobley/gobley/issues/153), fix in [#282](https://github.com/gobley/gobley/pull/282)) | AGP **8.13.2**, the last 8.x release |
| Compose Multiplatform 1.12+ needs AGP 9 | CMP **1.11.1** |
| Cargo's new build-dir layout in Rust 1.100+ breaks Kotlin/Native tasks ([#298](https://github.com/gobley/gobley/issues/298)) | Rust **1.99.1**, pinned in `rust/rust-toolchain.toml` |
| JNA direct mapping can crash HotSpot with async plus callbacks ([#259](https://github.com/gobley/gobley/issues/259)) | No desktop JVM target. If Android shows the crash, fall back to Gobley 0.3.5 |
| Windows needs an NDK env workaround ([#207](https://github.com/gobley/gobley/issues/207)) | Workaround in `core/build.gradle.kts` |
| Apple targets build only on macOS | iOS targets are declared only when the host is macOS |

## Decision
Use Gobley 0.3.7 and pin everything in `gradle/libs.versions.toml` and `rust/rust-toolchain.toml`:
- Kotlin 2.4.21
- AGP 8.13.2
- Gradle 8.14.9
- CMP 1.11.1
- Rust 1.99.1
- UniFFI 0.29.4

Gradle runs on JDK 21, which Gradle downloads itself through daemon toolchain provisioning (`gradle/gradle-daemon-jvm.properties`). The JDK bundled with Android Studio is version 25, which Gradle 8.14 cannot run on.

All generated binding types stay inside `:core` behind the `RingCore` facade (see [0003](0003-module-structure-and-layering.md)).

## Consequences
- We are one Compose and AGP generation behind the latest. That is acceptable for a personal app.
- Upgrades follow the `toolchain-upgrade` skill. Re-check Gobley 0.4 (AGP 9 support) and #298 every quarter.
- **Plan B**, if Gobley blocks us: generate plain UniFFI Kotlin bindings for `androidMain` and Swift bindings for `iosApp`, and keep the same `RingCore` interface in `commonMain`. Only `:core` would change.

## Alternatives considered
- **Plain UniFFI per platform now (Plan B):** this would allow the latest stack, but Swift glue would duplicate the Kotlin glue. It would also skip the KMP-native Rust integration, which is a learning goal.
- **Hand-written JNI or cinterop:** too much boilerplate, and it is error-prone.
