//! The ring's 16-byte app-auth key: minting and hex encoding.
//!
//! Never log a key, and never put one in an error message.
//!
//! Derived from open_health `crates/oura-core` @ febcdf3, MIT, (c) 2026 Thomas Marchand.

/// A fresh 16-byte auth key from the system CSPRNG.
pub(crate) fn random_key() -> Result<[u8; 16], String> {
    let mut key = [0u8; 16];
    getrandom::getrandom(&mut key).map_err(|e| format!("system CSPRNG unavailable: {e}"))?;
    Ok(key)
}

pub(crate) fn to_hex(key: &[u8; 16]) -> String {
    key.iter().map(|b| format!("{b:02x}")).collect()
}

pub(crate) fn parse_key(hex: &str) -> Option<[u8; 16]> {
    let hex = hex.trim();
    if hex.len() != 32 || !hex.bytes().all(|b| b.is_ascii_hexdigit()) {
        return None;
    }
    let mut key = [0u8; 16];
    for (i, byte) in key.iter_mut().enumerate() {
        *byte = u8::from_str_radix(&hex[i * 2..i * 2 + 2], 16).ok()?;
    }
    Some(key)
}

/// Mint a fresh auth key (32 lowercase hex chars) from the system CSPRNG.
///
/// The safe pairing order (docs/ring-safety.md):
/// 1. call `mint_key_hex()`
/// 2. store the key in `KeyVault`
/// 3. call `RingSession.pair(Some(key))`
///
/// The key is persisted before anything is sent to the ring, so a failed verification
/// after `set_auth_key` can never lose the only copy. Never log the result.
#[uniffi::export]
pub fn mint_key_hex() -> Result<String, crate::error::SyncError> {
    random_key()
        .map(|k| to_hex(&k))
        .map_err(crate::error::SyncError::Failed)
}

/// Whether `hex` is a well-formed auth key (32 hex chars). Lets the import-key
/// screen validate input without ever sending the key anywhere.
#[uniffi::export]
pub fn is_valid_key_hex(hex: String) -> bool {
    parse_key(&hex).is_some()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn minted_keys_round_trip_through_hex() {
        let key = random_key().expect("system CSPRNG");
        let hex = to_hex(&key);
        assert_eq!(hex.len(), 32);
        assert!(hex
            .bytes()
            .all(|b| b.is_ascii_hexdigit() && !b.is_ascii_uppercase()));
        assert_eq!(parse_key(&hex), Some(key));
    }

    #[test]
    fn minted_keys_are_not_constant() {
        assert_ne!(random_key().unwrap(), random_key().unwrap());
    }

    #[test]
    fn minted_export_is_a_valid_key() {
        let hex = mint_key_hex().unwrap();
        assert!(is_valid_key_hex(hex.clone()));
        assert_ne!(hex, mint_key_hex().unwrap());
    }

    #[test]
    fn rejects_malformed_keys() {
        assert!(!is_valid_key_hex("".into()));
        assert!(!is_valid_key_hex("0123".into()));
        assert!(!is_valid_key_hex("zz23456789abcdef0123456789abcdef".into()));
        assert!(is_valid_key_hex(
            " 0123456789ABCDEF0123456789abcdef ".into()
        ));
    }
}
