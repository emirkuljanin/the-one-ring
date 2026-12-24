---
name: kmp-conventions
description: Idiomatic Kotlin Multiplatform conventions for this repo, covering source sets, interfaces vs expect/actual, coroutines and dispatchers around blocking FFI, StateFlow, kotlinx.serialization, kotlinx-datetime (time zones, wake dates), error mapping, the version catalog, Gradle module setup and Kotlin/Native (iOS) interop pitfalls. Use when writing or reviewing any shared Kotlin in :core, :core-testing or :composeApp, or editing build.gradle.kts files.
---

# KMP conventions

The owner is learning KMP. When one of these rules drives a decision, say so in a sentence in your reply.

## Source sets
- `commonMain` is the default home for all logic. Platform source sets (`androidMain`, `iosMain`) hold only what needs platform APIs.
- iOS targets are declared **only on a macOS host** (`GobleyHost.Platform.MacOS.isCurrent` in `:core`, `isMacHost` elsewhere). On Windows, `iosMain` is never compiled. Keep it small, and rely on `ios.yml`.
- Tests:
  - `commonTest` runs as Android host unit tests on Windows and Linux.
  - It also runs on the iOS simulator in CI (`iosSimulatorArm64Test`).
  - It uses **fakes from `:core-testing`** and **inline** fixtures (resources don't load portably on Kotlin/Native).

## Interfaces over `expect`/`actual`
- Behaviour goes behind an `interface` in commonMain, with implementations injected through `AppContainer`. That covers BLE, key storage, settings, permissions, file export, clock and time zone, schedulers. Where the implementation lives: `architecture` skill → Platform seams.
- `expect fun`/`expect val` only for tiny pure facts (`platformName()`, `appExpiresAt()`). **Paths are injected** (`AppPaths`), not expected.
- File naming: `Foo.kt` (common), `Foo.android.kt`, `Foo.ios.kt`.

## Coroutines and threading
- All query FFI calls are **blocking**. Wrap them in `withContext(dispatcher)` inside `RustRingCore`. The dispatcher is a constructor parameter named `dispatcher`, defaulting to `Dispatchers.Default`, and tests pass a test dispatcher.
- Rust `async fn` exports become Kotlin `suspend fun`s. Cancelling the coroutine does **not** stop Rust, so the session adapter calls `RingSession.cancel(reason)` in `finally`. Generated objects are `AutoCloseable`/`Disposable`: `close()` them in `finally`.
- Callback interfaces (`BleWriter`, `SyncProgressListener`) are invoked on **Rust worker threads**. Make them thread-safe and non-blocking. Use `trySend` into a `Channel`, or update a `MutableStateFlow`.
- ViewModels use `viewModelScope` and a single `MutableStateFlow<UiState>`, exposed as `StateFlow`. Long-lived work (sync) belongs to app-scoped objects (`SyncCoordinator`), not ViewModels.

## Serialization
- One shared instance in `core/.../data/JsonFormat.kt`:
  ```kotlin
  Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
  ```
- `@Serializable` DTOs live in `core/.../data/dto`. Every field is nullable with `= null`, and snake_case fields use `@SerialName`. Map DTOs to domain models; DTOs never reach the UI.
- Arrays of pairs (`[[unix_s, value], …]`) decode as `List<List<Double>>`, then map to `TimedValue(unixS, value)`.

## Time (kotlinx-datetime, in the catalog)
- Inject `clock: Clock` (`kotlin.time.Clock`) and `timeZone: TimeZone` into repositories. Never read the system clock inside domain code: pass `today: LocalDate` in instead.
- Compute the tz offset passed to Rust like this:
  ```kotlin
  timeZone.offsetAt(clock.now()).totalSeconds / 3600.0
  ```
  It's a `Double`, and fractional zones work.
- Use wake dates (`wake_ymd`) as `LocalDate.parse(...)`. Windows are counted in nights.

## Errors
- The facade maps the binding's `SyncException` (variants `Failed`, `Storage`, `Interrupted`) to our `RingError` sealed class:
  - `RingError.Failed(message)`
  - `Storage(retryable, checkpoint)`
  - `Interrupted(reason)`
  - the binding's `InternalException` (a Rust panic) → `RingError.Internal` with a fixed message. JSON queries return an `{"error": …}` body instead, keeping their "never throws" contract
  - plus app-level variants such as `NotPaired` and `BluetoothOff`
- JSON queries return `{"error": …}`. The repository maps that to `Result.failure(RingError.Query(message))`.
- Repositories return `Result<T>` or a sealed outcome. ViewModels turn failures into the Error UI state with a Retry action. Never put a key or MAC in an error message.

## Gradle
- Every version goes in `gradle/libs.versions.toml`. Plugins are declared `apply false` in the root and applied by alias. Use type-safe project accessors (`projects.core`, `projects.coreTesting`).
- Use explicit Compose coordinates from the catalog, not the deprecated `compose.*` accessors.
- Only `:core` applies the Gobley plugins. Adding libraries follows `docs/product.md` → Libraries.

## Kotlin/Native (iOS) pitfalls
- **Code that only compiles on the JVM passes every check on Windows**, commonMain included. Example: a bare lambda converts to `AutoCloseable` only on the JVM, so write `AutoCloseable { … }`. Java APIs in commonMain are the same trap.
- `ByteArray` ↔ `NSData`: convert in `iosMain` with `usePinned`/`memcpy`.
- CoreBluetooth delegates are Kotlin classes extending `NSObject` that implement `CBCentralManagerDelegateProtocol`. Callbacks arrive on the queue given to the manager.
- No `java.*` in commonMain.

## Style
Official Kotlin style, 120 columns, trailing commas, explicit visibility for `:core` public API, KDoc on every interface.
