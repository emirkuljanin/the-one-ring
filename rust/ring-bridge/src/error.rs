//! Error type surfaced to Kotlin (generated as `SyncException`).
//!
//! Derived from open_health `crates/oura-core` @ febcdf3, MIT, (c) 2026 Thomas Marchand.

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum SyncError {
    #[error("{0}")]
    Failed(String),
    #[error("storage operation {operation}: {detail} (sqlite={code}, extended={extended_code}, checkpoint={checkpoint})")]
    Storage {
        operation: String,
        code: i32,
        extended_code: i32,
        // Not `message`: that would clash with Kotlin Throwable.message in the bindings.
        detail: String,
        /// SQLITE_BUSY / SQLITE_LOCKED: retrying the same call may succeed.
        retryable: bool,
        /// The last cursor that was durably committed before the failure.
        checkpoint: u32,
    },
    #[error("sync interrupted: {reason}")]
    Interrupted { reason: String },
    /// The ring answered, and this key isn't the one it holds. Trying again can't help.
    #[error("the ring rejected the key")]
    KeyRejected,
}

/// Why `authenticate` failed. oura-link has no error of its own for a rejected key, only a text (its
/// revision is pinned, and a test goes through the real client).
pub(crate) fn auth_failure(error: oura_link::Error) -> SyncError {
    match error {
        oura_link::Error::Auth(text)
            if text.starts_with("ring rejected auth") && !text.contains("(Unknown") =>
        {
            SyncError::KeyRejected
        }
        // These texts can hold the bytes exchanged, so they stay behind.
        oura_link::Error::Auth(_) => {
            SyncError::Failed("the ring didn't finish the key check".into())
        }
        other => SyncError::Failed(other.to_string()),
    }
}

pub(crate) fn storage_failure(
    operation: &str,
    error: oura_store::error::Error,
    checkpoint: u32,
) -> SyncError {
    let (code, extended_code) = match &error {
        oura_store::error::Error::Sqlite {
            code,
            extended_code,
            ..
        } => (*code, *extended_code),
        _ => (0, 0),
    };
    SyncError::Storage {
        operation: operation.into(),
        code,
        extended_code,
        detail: error.to_string(),
        retryable: code == 5 || code == 6,
        checkpoint,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sqlite_details_survive_ffi_classification() {
        let error = storage_failure(
            "commit_batch",
            oura_store::error::Error::Sqlite {
                code: 10,
                extended_code: 778,
                message: "disk I/O".into(),
            },
            42,
        );
        assert!(matches!(
            error,
            SyncError::Storage {
                code: 10,
                extended_code: 778,
                checkpoint: 42,
                retryable: false,
                ..
            }
        ));
    }
}
