---
paths:
  - "**/src/{iosMain,iosTest}/**/*.kt"
  - "iosApp/**/*.{swift,yml}"
---
# iOS code

Windows can't compile this: only `ios.yml` on GitHub can. See `docs/ios.md` and the `kmp-conventions` skill.
- Keep it thin, and move what can be shared (and tested here) to commonMain.
- Before pushing, check signatures against the interface in commonMain by reading them.
- Kotlin/Native has no Java API, and a lambda doesn't convert to `AutoCloseable` as it does on the JVM.
- "0 steps run" in CI means that GitHub had no free Mac. It says nothing about the code.
