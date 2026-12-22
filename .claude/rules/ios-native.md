---
paths:
  - "**/src/{iosMain,iosTest}/**/*.kt"
  - "iosApp/**/*.{swift,yml}"
---
# iOS code

Windows can't compile this: only `ios.yml` on GitHub can. See `docs/ios.md` and the `kmp-conventions` skill.
- Keep it thin, and move what can be shared (and tested here) to commonMain.
- Before pushing, check signatures against the interface in commonMain by reading them.
- Code that only compiles on the JVM passes every check here: see the pitfalls in `kmp-conventions`.
- A red run isn't always a free-Mac problem: `docs/ios.md` → "Reading a red run" says how to tell.
