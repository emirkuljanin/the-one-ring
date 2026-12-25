# Third-party notices

The One Ring builds on these open-source projects. Their licence notices are reproduced below, as their licences require.

## open_oura
- <https://github.com/Th0rgal/open_oura>, used as git dependencies pinned to `ef5d6c3` (`oura-link`, `oura-protocol`, `oura-store`, `oura-analysis`)
- Our BLE transport follows its protocol documentation (GATT layout, bonding, reset behaviour).

## open_health
- <https://github.com/Th0rgal/open_health>, used as a git dependency pinned to `febcdf3` (`oura-summary`)
- `rust/ring-bridge` is derived from its `crates/oura-core` UniFFI surface, and `staging.rs` and `activity.rs` in it from `crates/oura-summary`.
- Its Android and iOS BLE transports are the reference for ours.

Both projects carry the same licence text:

```
MIT License

Copyright (c) 2026 Thomas Marchand

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Build tooling
- [Gobley](https://github.com/gobley/gobley): Gradle plugins and Kotlin Multiplatform bindgen, Apache-2.0. Used at build time; the generated bindings are produced by its bindgen.
- [UniFFI](https://github.com/mozilla/uniffi-rs): MPL-2.0. A Rust dependency of `ring-bridge`.
- JNA is bundled on Android through the generated bindings: Apache-2.0 / LGPL-2.1 dual licence.
