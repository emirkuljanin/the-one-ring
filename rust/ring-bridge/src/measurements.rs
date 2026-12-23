//! Which measurements the ring runs by itself, and switching them on.
//!
//! Daytime heart rate and SpO2 are off after a self-pairing (docs/adr/0004). The official app normally
//! turns them on, so without it something else has to.

use oura_link::transport::Transport;
use oura_link::OuraClient;
use oura_protocol::protocol::{feature, feature_mode};

use crate::error::SyncError;
use crate::key::parse_key;
use crate::session::RingSession;

/// What the ring says it measures by itself, in the background.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct Measurements {
    pub heart_rate_on: bool,
    pub spo2_on: bool,
}

/// How switching them on ended.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct SwitchOnReport {
    /// What the ring said afterwards.
    pub measurements: Measurements,
    /// This run switched at least one of them on. False when they were on already, or the ring refused.
    pub changed: bool,
}

#[uniffi::export(async_runtime = "tokio")]
impl RingSession {
    /// Switches daytime heart rate and SpO2 to automatic, and returns what the ring says afterwards.
    ///
    /// **Tier 2** (docs/ring-safety.md): it changes what the ring measures. The app calls it only after the
    /// user confirmed, never by itself, and running it on the real ring needs the owner's OK each time.
    ///
    /// Ring commands sent: authenticate (tier 1), feature status (tier 0), and set feature mode (tier 2)
    /// only for a measurement that isn't on yet. Nothing is changed when the status can't be read.
    pub async fn enable_measurements(&self, key_hex: String) -> Result<SwitchOnReport, SyncError> {
        self.unless_stopped(async {
            let key = parse_key(&key_hex)
                .ok_or_else(|| SyncError::Failed("auth key must be 32 hex chars".into()))?;
            let client = self.client();
            client
                .authenticate(&key)
                .await
                .map_err(|e| SyncError::Failed(e.to_string()))?;
            switch_on(&client).await
        })
        .await
    }
}

/// Tier 0, but it needs an authenticated session.
pub(crate) async fn read<T: Transport>(client: &OuraClient<T>) -> Result<Measurements, SyncError> {
    Ok(Measurements {
        heart_rate_on: is_automatic(client, feature::DAYTIME_HR).await?,
        spo2_on: is_automatic(client, feature::SPO2).await?,
    })
}

async fn is_automatic<T: Transport>(client: &OuraClient<T>, id: u8) -> Result<bool, SyncError> {
    let status = client
        .feature_status(id)
        .await
        .map_err(|e| SyncError::Failed(format!("reading feature {id:#04x}: {e}")))?;
    // A late answer to an earlier question must not pass for this one.
    if status.feature != id {
        return Err(SyncError::Failed(format!(
            "asked for feature {id:#04x}, got {:#04x}",
            status.feature
        )));
    }
    Ok(status.mode == feature_mode::AUTOMATIC)
}

async fn switch_on<T: Transport>(client: &OuraClient<T>) -> Result<SwitchOnReport, SyncError> {
    let before = read(client).await?;
    if before.heart_rate_on && before.spo2_on {
        return Ok(SwitchOnReport {
            measurements: before,
            changed: false,
        });
    }
    let on = feature_mode::AUTOMATIC;
    let measurements = [
        (feature::DAYTIME_HR, before.heart_rate_on),
        (feature::SPO2, before.spo2_on),
    ];
    for (id, already_on) in measurements {
        if !already_on {
            // A refusal is no reason to skip the other one: what counts is what the ring says below.
            let _ = client.set_feature_mode(id, on).await; // ring-safety: tier2-approved 2026-12-23
        }
    }
    let after = read(client).await?;
    Ok(SwitchOnReport {
        measurements: after,
        changed: (after.heart_rate_on && !before.heart_rate_on)
            || (after.spo2_on && !before.spo2_on),
    })
}

#[cfg(test)]
mod tests {
    use std::collections::HashMap;
    use std::sync::{Arc, Mutex, OnceLock, Weak};

    use super::*;
    use crate::session::{BleWriter, SyncProgressListener};

    const KEY: &str = "0123456789abcdef0123456789abcdef";
    const HR: u8 = 0x02;
    const SPO2: u8 = 0x04;

    /// How a scripted ring answers. `None` as a mode: it doesn't answer for that feature.
    #[derive(Default)]
    struct Ring {
        modes: Mutex<HashMap<u8, Option<u8>>>,
        refuses: Vec<u8>,
        rejects_key: bool,
        answers_for: Option<u8>,
        written: Mutex<Vec<Vec<u8>>>,
        session: OnceLock<Weak<RingSession>>,
    }

    struct Writer(Arc<Ring>);

    impl BleWriter for Writer {
        fn write(&self, data: Vec<u8>) {
            let ring = &self.0;
            ring.written.lock().unwrap().push(data.clone());
            if let Some(reply) = ring.reply(&data) {
                let session = ring.session.get().and_then(Weak::upgrade).unwrap();
                session.push_frame(reply);
            }
        }
    }

    impl Ring {
        fn new(heart_rate: Option<u8>, spo2: Option<u8>) -> Self {
            Self {
                modes: Mutex::new(HashMap::from([(HR, heart_rate), (SPO2, spo2)])),
                ..Self::default()
            }
        }

        fn reply(&self, request: &[u8]) -> Option<Vec<u8>> {
            let mut modes = self.modes.lock().unwrap();
            match request {
                [0x2f, _, 0x2b, ..] => Some([&[0x2f, 0x10, 0x2c][..], &[7; 15]].concat()),
                [0x2f, _, 0x2d, ..] => Some(vec![0x2f, 0x02, 0x2e, u8::from(self.rejects_key)]),
                [0x2f, _, 0x20, id] => {
                    let mode = modes[id]?;
                    let id = self.answers_for.unwrap_or(*id);
                    Some(vec![0x2f, 0x06, 0x21, id, mode, 0, 0, 0])
                }
                [0x2f, _, 0x22, id, _] if self.refuses.contains(id) => {
                    Some(vec![0x2f, 0x03, 0x23, *id, 0x02])
                }
                [0x2f, _, 0x22, id, mode] => {
                    modes.insert(*id, Some(*mode));
                    Some(vec![0x2f, 0x03, 0x23, *id, 0x00])
                }
                // Only a sync gets here: an old-style ring without any history, silent about the rest.
                [0x2f, ..] => Some(vec![0x2f, 0x02, 0x00, 0x41]),
                [0x10, ..] => Some(vec![0x11, 0x06, 0, 0, 0, 0, 0, 0]),
                _ => None,
            }
        }

        /// The tier 2 commands it got.
        fn changes(&self) -> Vec<Vec<u8>> {
            let written = self.written.lock().unwrap();
            let changes = written.iter().filter(|w| w.get(2) == Some(&0x22));
            changes.cloned().collect()
        }
    }

    fn session(ring: Ring) -> (Arc<RingSession>, Arc<Ring>) {
        let ring = Arc::new(ring);
        let session = RingSession::new(Box::new(Writer(ring.clone())));
        ring.session.set(Arc::downgrade(&session)).unwrap();
        (session, ring)
    }

    struct IgnoreProgress;
    impl SyncProgressListener for IgnoreProgress {
        fn on_progress(&self, _: String, _: u64, _: u32) {}
    }

    async fn enable(ring: Ring) -> (Result<SwitchOnReport, SyncError>, Arc<Ring>) {
        let (session, ring) = session(ring);
        (session.enable_measurements(KEY.into()).await, ring)
    }

    fn report(heart_rate_on: bool, spo2_on: bool, changed: bool) -> SwitchOnReport {
        SwitchOnReport {
            measurements: Measurements {
                heart_rate_on,
                spo2_on,
            },
            changed,
        }
    }

    #[tokio::test(start_paused = true)]
    async fn switches_both_on_and_reads_them_back() {
        let (result, ring) = enable(Ring::new(Some(0), Some(0))).await;
        assert_eq!(result.unwrap(), report(true, true, true));
        assert_eq!(
            ring.changes(),
            [[0x2f, 0x03, 0x22, HR, 1], [0x2f, 0x03, 0x22, SPO2, 1]]
        );
    }

    #[tokio::test(start_paused = true)]
    async fn changes_only_what_is_off() {
        let (result, ring) = enable(Ring::new(Some(1), Some(0))).await;
        assert_eq!(result.unwrap(), report(true, true, true));
        assert_eq!(ring.changes(), [[0x2f, 0x03, 0x22, SPO2, 1]]);

        let (result, ring) = enable(Ring::new(Some(1), Some(1))).await;
        assert_eq!(result.unwrap(), report(true, true, false));
        assert!(ring.changes().is_empty());
    }

    #[tokio::test(start_paused = true)]
    async fn a_refusal_shows_in_the_result_and_does_not_stop_the_other_one() {
        let mut ring = Ring::new(Some(0), Some(0));
        ring.refuses = vec![HR];
        let (result, _) = enable(ring).await;
        assert_eq!(result.unwrap(), report(false, true, true));

        let mut ring = Ring::new(Some(0), Some(1));
        ring.refuses = vec![HR];
        let (result, _) = enable(ring).await;
        assert_eq!(result.unwrap(), report(false, true, false));
    }

    #[tokio::test(start_paused = true)]
    async fn changes_nothing_when_the_status_is_unclear() {
        let (result, ring) = enable(Ring::new(Some(0), None)).await;
        assert!(matches!(result, Err(SyncError::Failed(_))));
        assert!(ring.changes().is_empty());

        let mut ring = Ring::new(Some(0), Some(0));
        ring.answers_for = Some(HR);
        let (result, ring) = enable(ring).await;
        assert!(matches!(result, Err(SyncError::Failed(_))));
        assert!(ring.changes().is_empty());
    }

    #[tokio::test(start_paused = true)]
    async fn changes_nothing_without_a_valid_key() {
        let mut ring = Ring::new(Some(0), Some(0));
        ring.rejects_key = true;
        let (result, ring) = enable(ring).await;
        let Err(SyncError::Failed(reason)) = result else {
            panic!("the ring rejected the key");
        };
        assert!(!reason.contains(KEY), "{reason}");
        let written = ring.written.lock().unwrap();
        assert!(written.iter().all(|w| matches!(w[2], 0x2b | 0x2d)));
    }

    #[tokio::test(start_paused = true)]
    async fn a_sync_reports_them_and_never_switches_them_on() {
        let db = std::env::temp_dir().join(format!("ring-bridge-{}.db", std::process::id()));
        let path = db.to_string_lossy().into_owned();
        let only_spo2 = Measurements {
            heart_rate_on: false,
            spo2_on: true,
        };
        for (spo2, expected) in [(Some(1), Some(only_spo2)), (None, None)] {
            let (session, ring) = session(Ring::new(Some(0), spo2));
            let report = session.sync(path.clone(), KEY.into(), Box::new(IgnoreProgress));
            assert_eq!(report.await.unwrap().measurements, expected);
            assert!(ring.changes().is_empty());
        }
        let _ = std::fs::remove_file(db);
    }

    #[tokio::test(start_paused = true)]
    async fn a_cancelled_session_sends_nothing() {
        let (session, ring) = session(Ring::new(Some(0), Some(0)));
        session.cancel("test".into());
        let result = session.enable_measurements(KEY.into()).await;
        assert!(matches!(result, Err(SyncError::Interrupted { reason }) if reason == "test"));
        assert!(ring.written.lock().unwrap().is_empty());
    }
}
