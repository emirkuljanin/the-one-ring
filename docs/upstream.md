# Upstream dependencies

`rust/ring-bridge` depends on two MIT-licensed repositories by Thomas Marchand. Both are pinned to exact commits.

| Repository | Crates used | Pinned rev | Date |
|---|---|---|---|
| [open_oura](https://github.com/Th0rgal/open_oura) | `oura-link` (`default-features = false`), `oura-protocol`, `oura-store`, `oura-analysis` | `ef5d6c3ac1b22e320a096dcfe4480fc10907ef6f` | 2026-12-08 |
| [open_health](https://github.com/Th0rgal/open_health) | `oura-summary` | `febcdf314a4ddd637ac9791cf35692c5dc9f1a77` | 2026-12-09 |

**The two revs are a pair.** `oura-summary` depends on the open_oura crates at the open_oura rev pinned in open_health's `crates/oura-summary/Cargo.toml`. Our open_oura rev must equal that one, or Cargo builds two copies of the open_oura crates and their types won't unify.

## Ported code
These files in `rust/ring-bridge/src` are derived from open_health `crates/oura-core/src/lib.rs` @ `febcdf3`:
- `error.rs`
- `key.rs`
- `queries.rs`
- `staging.rs`, from `crates/oura-summary/src/lib.rs` instead: how `stage_nights_from_signals` and `asleep_span` read a night. The estimate itself (`stage_night_from_signals`) is called, not copied
- `activity.rs`, from the same file: how `build_summary` adds up `activity_daily`
- `session.rs`

Each keeps an MIT credit header.

What we left out:
- `factory_reset`: ring safety, see ADR 0004.
- `export_database`: `backup_database` covers it.
- `research_export` and `add_research_marker`: not needed yet.

## Updating upstream
1. Pick a new open_health commit and read its `crates/oura-summary/Cargo.toml` to get the open_oura rev it pins.
2. Diff open_health `crates/oura-core/src/lib.rs`, and `stage_nights_from_signals`, `asleep_span` and `activity_daily` in `crates/oura-summary/src/lib.rs`, between the old and new revs. Port any relevant fixes into `ring-bridge`.
3. Read open_oura's changes for anything that affects ring safety, such as new commands sent during sync. Update [`ring-safety.md`](ring-safety.md).
4. Update both revs in `rust/ring-bridge/Cargo.toml` and in this table.
5. Run `cargo test` in `rust/` and the Android build, then sync once on a device.
6. Commit with a message naming both revs.
