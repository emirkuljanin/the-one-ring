# 0005. Rust owns the database; Kotlin reads JSON

- Status: Accepted
- Date: 2026-12-18

## Context
`oura-store` already defines the SQLite schema, deduplicates on insert and checkpoints the sync cursor. `oura-summary` turns the raw events into nights, vitals and trends. The query functions (`summary_json`, `hourly_hr_json`, `events_json`) return JSON strings, the same contract open_health's web and iOS clients render.

## Decision
- **Rust owns the database file.** It lives in the app's private files directory as `ring.db`. Kotlin never opens it directly.
- Kotlin decodes the JSON into `@Serializable` DTOs in `:core` (`data/dto`) and maps them to domain models (`domain/model`). The field map lives in [`docs/data-model.md`](../data-model.md).
- **There is no Kotlin-side database at first.** Small settings (the paired ring's serial and peripheral ID, toggles) go in KMP **DataStore Preferences** (`PairedRingStore`, in the catalog). Add SQLDelight or Room only for app-owned tables, such as our own score history, and write an ADR when we do.
- **Our own scores are computed in Kotlin** (`domain/scoring`) from the domain models. They are pure functions with fixture tests, and every formula is documented in [`docs/scores.md`](../scores.md).
- Where a typed record is worth it, we may move a JSON query to a UniFFI `Record` in `ring-bridge` later.

## Consequences
- There is a single source of truth, and upstream's tested queries are reused.
- JSON decoding needs `ignoreUnknownKeys` and nullable fields, because upstream may add fields.
- Time zone offsets are passed as fractional hours (`Double`), so half-hour zones work.
