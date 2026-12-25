# Architecture Decision Records

An ADR records one decision: the context, what we chose, and what it costs. Write a new ADR when a change:
- adds or removes a module, a layer or a major dependency
- changes a pinned toolchain version
- changes how the app talks to the ring
- changes where data or secrets live

Copy [`0000-template.md`](0000-template.md) and use the next free number.

Before the first commit, ADRs may still be amended in place, with a note in their Status line. Factual corrections (a wrong package name, a typo) are always fine. After that, don't rewrite an accepted decision: write a new ADR that supersedes the old one, and mark the old one `Superseded by NNNN`.

| ADR | Title | Status |
|---|---|---|
| [0001](0001-rust-core-bridge-crate.md) | Rust core through our own `ring-bridge` crate | Accepted |
| [0002](0002-gobley-and-pinned-toolchain.md) | Gobley for bindings, with a pinned toolchain | Accepted |
| [0003](0003-module-structure-and-layering.md) | Module structure and layering | Accepted |
| [0004](0004-ring-safety-pairing-and-key.md) | Ring safety, pairing and the auth key | Accepted (updated 2026-12-19: wait for iOS before pairing; store-first) |
| [0005](0005-data-ownership.md) | Rust owns the database; Kotlin reads JSON | Accepted |
| [0006](0006-platform-order-and-ios-ci.md) | Android first, then iOS, built on CI (no Mac needed) | Accepted (updated 2026-12-19) |
| [0007](0007-architecture-enforcement.md) | Enforce the architecture and safety rules in the build | Accepted |
| [0008](0008-qa-process-and-static-analysis.md) | Pre-push QA, static analysis, and UI and screenshot tests | Accepted |
| [0009](0009-personal-details.md) | The user's details stay in settings and go to Rust with each query | Accepted |
| [0010](0010-translations.md) | Every text comes from translation files | Accepted |
| [0011](0011-glass-tab-bar.md) | The iPhone's own glass tab bar over the shared UI | Accepted |
