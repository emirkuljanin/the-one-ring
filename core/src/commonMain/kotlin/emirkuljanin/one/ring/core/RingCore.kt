package emirkuljanin.one.ring.core

/**
 * The app's only door into the Rust core. Everything above `:core` (repositories,
 * ViewModels, UI) depends on this interface, never on the generated bindings.
 *
 * Why an interface: tests use a fake, so they don't need the native library. And if we
 * ever replace Gobley (docs/adr/0002, "Plan B"), only the implementation changes.
 *
 * Every member is `suspend`: the implementation moves blocking FFI calls off the
 * main thread.
 */
interface RingCore {
    /** Version string of the Rust bridge, e.g. "ring-bridge 0.1.0". */
    suspend fun coreVersion(): String
}
