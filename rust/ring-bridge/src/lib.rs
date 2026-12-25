//! `ring-bridge`: the UniFFI surface The One Ring's Kotlin code calls.
//!
//! Derived from open_health `crates/oura-core` (`staging` and `activity`: `crates/oura-summary`) @ febcdf3
//! (https://github.com/Th0rgal/open_health), MIT License,
//! Copyright (c) 2026 Thomas Marchand. See THIRD_PARTY_NOTICES.md.
//!
//! Layout:
//! - [`queries`]: synchronous, read-only queries over the synced SQLite DB (JSON out).
//! - `staging`: sleep stages for the nights the ring didn't stage itself.
//! - `activity`: steps and calories per day, without the steps made up in bed.
//! - [`session`]: [`session::RingSession`], the async pair/sync driver over a
//!   platform-provided BLE transport ([`session::BleWriter`] + `push_frame`).
//! - [`measurements`]: what the ring measures by itself, and switching it on (tier 2).
//! - [`live`]: the pulse right now, beat by beat (tier 2).
//! - [`key`]: auth-key minting and hex parsing.
//! - [`error`]: the error type surfaced to Kotlin.
//!
//! Ring safety: this crate deliberately exports NO factory reset, DFU, firmware or
//! flight-mode command. See docs/adr/0004 and docs/ring-safety.md before adding any
//! call that sends a new command to the ring.

uniffi::setup_scaffolding!();

mod activity;
pub mod error;
pub mod key;
pub mod live;
pub mod measurements;
pub mod queries;
pub mod session;
mod staging;

/// Build/version string: a trivial call that proves the FFI round trip works.
#[uniffi::export]
pub fn core_version() -> String {
    format!("ring-bridge {}", env!("CARGO_PKG_VERSION"))
}

#[cfg(test)]
mod tests {
    #[test]
    fn core_version_names_the_crate() {
        assert!(super::core_version().starts_with("ring-bridge "));
    }
}
