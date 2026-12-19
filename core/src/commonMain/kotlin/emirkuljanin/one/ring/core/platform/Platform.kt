package emirkuljanin.one.ring.core.platform

/**
 * A small `expect`/`actual` example: common code declares what it needs, and each
 * platform source set (androidMain, iosMain) provides it.
 *
 * Use `expect`/`actual` only for tiny platform facts like this. Anything with
 * behaviour, such as BLE or key storage, goes behind an interface instead, so tests
 * can fake it (docs/adr/0003).
 */
expect fun platformName(): String
