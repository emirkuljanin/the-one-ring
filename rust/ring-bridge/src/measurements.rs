//! Which measurements the ring runs by itself, and switching them on and off.
//!
//! Daytime heart rate and SpO2 are off after a self-pairing (docs/adr/0004). The official app normally
//! turns them on, so without it something else has to. Step data is a switch of its own: nothing here changes both.

use std::future::Future;
use std::time::Duration;

use oura_link::transport::{transact_until, Transport};
use oura_link::OuraClient;
use oura_protocol::protocol::{
    feature,
    feature_mode,
    req_feature_status,
    req_set_feature_mode, // ring-safety: tier2-approved 2026-12-23
    Packet,
};
use tokio::time::timeout;

use crate::error::{auth_failure, SyncError};
use crate::key::parse_key;
use crate::session::{FfiTransport, RingSession};

/// How long the ring may be silent before a question counts as unanswered. The same as upstream's.
const QUIET: Duration = Duration::from_millis(1_500);

/// The most time one question gets. Every frame restarts [`QUIET`], so without this a ring that keeps sending
/// something else, like a heartbeat every second, would hold it up forever.
pub(crate) const ANSWER_LIMIT: Duration = Duration::from_secs(3);

/// The same for a whole switch, the key check included: normally about ten short exchanges.
const SWITCH_LIMIT: Duration = Duration::from_secs(30);

/// What the ring says it measures by itself, in the background.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct Measurements {
    pub heart_rate_on: bool,
    /// Left in the mode of a live measurement (live.rs) that lost its link. Then `heart_rate_on` is false.
    pub heart_rate_live: bool,
    pub spo2_on: bool,
}

/// How switching them ended.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct SwitchReport {
    /// What the ring said afterwards.
    pub measurements: Measurements,
    /// This run switched at least one of them. False when they were like that already, or the ring refused.
    pub changed: bool,
}

/// How switching the step data ended.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct StepDataReport {
    /// What the ring said afterwards.
    pub on: bool,
    /// This run switched it. False when it was like that already, or the ring refused.
    pub changed: bool,
}

#[uniffi::export(async_runtime = "tokio")]
impl RingSession {
    /// Switches daytime heart rate and SpO2 to automatic (`on`) or off, and returns what the ring says
    /// afterwards.
    ///
    /// **Tier 2** (docs/ring-safety.md): it changes what the ring measures. The app calls it only after the
    /// user confirmed, never by itself, and running it on the real ring needs the owner's OK each time.
    ///
    /// Ring commands sent: authenticate (tier 1), feature status (tier 0), and set feature mode (tier 2)
    /// only for a measurement that isn't in that mode yet. Nothing is changed when the status can't be read.
    pub async fn set_measurements(
        &self,
        key_hex: String,
        on: bool,
    ) -> Result<SwitchReport, SyncError> {
        self.unless_stopped(limited(async {
            switch(&self.signed_in(&key_hex).await?, on).await
        }))
        .await
    }

    /// Switches the ring's step data to automatic (`on`) or off, and returns what the ring says afterwards. Then
    /// it records how the finger moves, as pairs of events (`0x7e` and `0x7f`). It never sends a step count.
    ///
    /// **Tier 2**, with the same rules as [`Self::set_measurements`]. Ring commands sent: authenticate (tier 1),
    /// feature status (tier 0), and set feature mode (tier 2) only when it isn't in that mode yet. Nothing is
    /// changed when the status can't be read. Heart rate and SpO2 aren't touched.
    pub async fn set_step_data(
        &self,
        key_hex: String,
        on: bool,
    ) -> Result<StepDataReport, SyncError> {
        self.unless_stopped(limited(async {
            switch_step_data(&self.signed_in(&key_hex).await?, on).await
        }))
        .await
    }
}

impl RingSession {
    async fn signed_in(&self, key_hex: &str) -> Result<OuraClient<FfiTransport>, SyncError> {
        let key = parse_key(key_hex)
            .ok_or_else(|| SyncError::Failed("auth key must be 32 hex chars".into()))?;
        let client = self.client();
        client.authenticate(&key).await.map_err(auth_failure)?;
        Ok(client)
    }
}

/// A whole switch, within [`SWITCH_LIMIT`].
async fn limited<T>(work: impl Future<Output = Result<T, SyncError>>) -> Result<T, SyncError> {
    timeout(SWITCH_LIMIT, work)
        .await
        .unwrap_or_else(|_| Err(SyncError::Failed("the ring didn't answer in time".into())))
}

/// For a sync, which goes on without an answer. Tier 0, but it needs an authenticated session.
pub(crate) async fn ask<T: Transport>(client: &OuraClient<T>) -> Option<Measurements> {
    Some(Modes::read(client).await.ok()?.into())
}

/// The same for the step data. Only automatic is "on": nobody has seen what the other modes record.
pub(crate) async fn ask_step_data<T: Transport>(client: &OuraClient<T>) -> Option<bool> {
    let mode = mode(client, feature::REAL_STEPS).await.ok()?;
    Some(mode == feature_mode::AUTOMATIC)
}

/// The ring's own setting for each of them (`feature_mode`).
#[derive(Clone, Copy)]
struct Modes {
    heart_rate: u8,
    spo2: u8,
}

impl Modes {
    async fn read<T: Transport>(client: &OuraClient<T>) -> Result<Self, SyncError> {
        Ok(Self {
            heart_rate: mode(client, feature::DAYTIME_HR).await?,
            spo2: mode(client, feature::SPO2).await?,
        })
    }
}

impl From<Modes> for Measurements {
    fn from(modes: Modes) -> Self {
        Self {
            heart_rate_on: modes.heart_rate == feature_mode::AUTOMATIC,
            heart_rate_live: modes.heart_rate == feature_mode::CONNECTED_LIVE,
            spo2_on: modes.spo2 == feature_mode::AUTOMATIC,
        }
    }
}

async fn mode<T: Transport>(client: &OuraClient<T>, id: u8) -> Result<u8, SyncError> {
    Ok(status(client, id).await?.mode)
}

/// What the ring says about one feature.
pub(crate) struct Status {
    pub(crate) mode: u8,
    pub(crate) subscription: u8,
}

/// Tier 0, but it needs an authenticated session.
pub(crate) async fn status<T: Transport>(
    client: &OuraClient<T>,
    id: u8,
) -> Result<Status, SyncError> {
    let answer = answer(client, &req_feature_status(id), 0x21, id).await;
    // Tag, feature, mode, status, state, subscription.
    match answer.as_deref() {
        Some([_, _, mode, _, _, subscription, ..]) => Ok(Status {
            mode: *mode,
            subscription: *subscription,
        }),
        _ => Err(SyncError::Failed(format!(
            "reading feature {id:#04x}: no answer"
        ))),
    }
}

/// Sends `request` and waits for the answer with this tag and feature. It ends on that answer: upstream's own
/// questions wait for silence, which never comes while the ring sends heartbeats. An answer about another
/// feature, like a late one to an earlier question, never passes for this one.
async fn answer<T: Transport>(
    client: &OuraClient<T>,
    request: &[u8],
    tag: u8,
    id: u8,
) -> Option<Vec<u8>> {
    let find = |frame: &[u8]| {
        let mut packets = Packet::parse_many(frame).into_iter();
        packets.find(|p| p.ext_tag() == Some(tag) && p.payload.get(1) == Some(&id))
    };
    let exchange = transact_until(client.transport(), request, QUIET, |f| find(f).is_some());
    let frames = timeout(ANSWER_LIMIT, exchange).await.ok()?.ok()?;
    let packet = frames.iter().find_map(|f| find(f))?;
    Some(packet.payload.to_vec())
}

fn target(on: bool) -> u8 {
    if on {
        feature_mode::AUTOMATIC
    } else {
        feature_mode::OFF
    }
}

async fn switch<T: Transport>(client: &OuraClient<T>, on: bool) -> Result<SwitchReport, SyncError> {
    let target = target(on);
    let before = Modes::read(client).await?;
    if before.heart_rate == target && before.spo2 == target {
        return Ok(SwitchReport {
            measurements: before.into(),
            changed: false,
        });
    }
    let measurements = [
        (feature::DAYTIME_HR, before.heart_rate),
        (feature::SPO2, before.spo2),
    ];
    for (id, mode) in measurements {
        if mode != target {
            // A refusal is no reason to skip the other one: what counts is what the ring says below.
            let request = req_set_feature_mode(id, target); // ring-safety: tier2-approved 2026-12-23
            let _ = answer(client, &request, 0x23, id).await;
        }
    }
    let after = Modes::read(client).await?;
    Ok(SwitchReport {
        measurements: after.into(),
        changed: (after.heart_rate == target && before.heart_rate != target)
            || (after.spo2 == target && before.spo2 != target),
    })
}

async fn switch_step_data<T: Transport>(
    client: &OuraClient<T>,
    on: bool,
) -> Result<StepDataReport, SyncError> {
    let target = target(on);
    let before = mode(client, feature::REAL_STEPS).await?;
    let mut after = before;
    if before != target {
        // Its answer doesn't matter: what counts is what the ring says below.
        let request = req_set_feature_mode(feature::REAL_STEPS, target); // ring-safety: tier2-approved 2026-12-25
        let _ = answer(client, &request, 0x23, feature::REAL_STEPS).await;
        after = mode(client, feature::REAL_STEPS).await?;
    }
    // Neither on nor off: "not on" would pass for a ring that did as it was told.
    if !on && after != target && after != feature_mode::AUTOMATIC {
        return Err(SyncError::Failed("the ring didn't switch off".into()));
    }
    Ok(StepDataReport {
        on: after == feature_mode::AUTOMATIC,
        changed: after == target && before != target,
    })
}

#[cfg(test)]
mod tests {
    use std::collections::HashMap;
    use std::sync::{Arc, Mutex, OnceLock, Weak};

    use tokio::time::sleep;

    use super::*;
    use crate::session::{BleWriter, SyncProgressListener};

    const KEY: &str = "0123456789abcdef0123456789abcdef";
    const HR: u8 = 0x02;
    const SPO2: u8 = 0x04;
    const STEPS: u8 = 0x0b;

    /// How a scripted ring answers. `None` as a mode: it doesn't answer for that feature.
    #[derive(Default)]
    struct Ring {
        modes: Mutex<HashMap<u8, Option<u8>>>,
        refuses: Vec<u8>,
        /// Its answer to the key check: 0 is yes, `None` is silence.
        key_state: Option<u8>,
        answers_for: Option<u8>,
        /// How long it thinks about a status.
        delay: Duration,
        /// Asked for a status, it only sends something else, every second until the next command.
        chatters: bool,
        written: Mutex<Vec<Vec<u8>>>,
        session: OnceLock<Weak<RingSession>>,
    }

    struct Writer(Arc<Ring>);

    impl BleWriter for Writer {
        fn write(&self, data: Vec<u8>) {
            let ring = &self.0;
            ring.written.lock().unwrap().push(data.clone());
            let session = ring.session.get().and_then(Weak::upgrade).unwrap();
            if ring.chatters && data[..] == [0x2f, 0x02, 0x20, data[data.len() - 1]] {
                let ring = ring.clone();
                tokio::spawn(async move {
                    while ring.written.lock().unwrap().last() == Some(&data) {
                        session.push_frame(vec![0x42, 0x00]);
                        sleep(Duration::from_secs(1)).await;
                    }
                });
            } else if let ([0x2f, _, 0x20, _], Some(reply)) = (&data[..], ring.reply(&data)) {
                let delay = ring.delay;
                tokio::spawn(async move {
                    sleep(delay).await;
                    session.push_frame(reply);
                });
            } else if let Some(reply) = ring.reply(&data) {
                session.push_frame(reply);
            }
        }
    }

    impl Ring {
        fn new(heart_rate: Option<u8>, spo2: Option<u8>) -> Self {
            Self {
                modes: Mutex::new(HashMap::from([(HR, heart_rate), (SPO2, spo2)])),
                key_state: Some(0),
                ..Self::default()
            }
        }

        /// Heart rate and SpO2 are on, so a step data run that touched them would show.
        fn with_steps(steps: Option<u8>) -> Self {
            let ring = Self::new(Some(1), Some(1));
            ring.modes.lock().unwrap().insert(STEPS, steps);
            ring
        }

        fn reply(&self, request: &[u8]) -> Option<Vec<u8>> {
            let mut modes = self.modes.lock().unwrap();
            match request {
                [0x2f, _, 0x2b, ..] => Some([&[0x2f, 0x10, 0x2c][..], &[7; 15]].concat()),
                [0x2f, _, 0x2d, ..] => Some(vec![0x2f, 0x02, 0x2e, self.key_state?]),
                [0x2f, _, 0x20, id] => {
                    let mode = modes.get(id).copied().flatten()?;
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
            let changes = written.iter().filter(|w| switches(w));
            changes.cloned().collect()
        }
    }

    /// Both bytes count: in other commands the third one can be anything. In the time sync it's the clock.
    fn switches(command: &[u8]) -> bool {
        matches!(command, [0x2f, _, 0x22, ..])
    }

    #[test]
    fn a_time_sync_never_counts_as_a_switch() {
        for second in 0..256 {
            let time = oura_protocol::protocol::req_sync_time(1_766_000_000 + second, 0);
            assert!(!switches(&time), "{time:02x?}");
        }
        assert!(switches(&[0x2f, 0x03, 0x22, HR, 1]));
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

    #[derive(Clone, Default)]
    struct Said(Arc<Mutex<Vec<String>>>);
    impl SyncProgressListener for Said {
        fn on_progress(&self, stage: String, _: u64, _: u32) {
            self.0.lock().unwrap().push(stage);
        }
    }

    async fn set(on: bool, ring: Ring) -> (Result<SwitchReport, SyncError>, Arc<Ring>) {
        let (session, ring) = session(ring);
        (session.set_measurements(KEY.into(), on).await, ring)
    }

    async fn enable(ring: Ring) -> (Result<SwitchReport, SyncError>, Arc<Ring>) {
        set(true, ring).await
    }

    fn report(heart_rate_on: bool, spo2_on: bool, changed: bool) -> SwitchReport {
        SwitchReport {
            measurements: Measurements {
                heart_rate_on,
                heart_rate_live: false,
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
    async fn switches_both_off_and_reads_them_back() {
        let (result, ring) = set(false, Ring::new(Some(1), Some(1))).await;
        assert_eq!(result.unwrap(), report(false, false, true));
        assert_eq!(
            ring.changes(),
            [[0x2f, 0x03, 0x22, HR, 0], [0x2f, 0x03, 0x22, SPO2, 0]]
        );

        let (result, ring) = set(false, Ring::new(Some(0), Some(1))).await;
        assert_eq!(result.unwrap(), report(false, false, true));
        assert_eq!(ring.changes(), [[0x2f, 0x03, 0x22, SPO2, 0]]);

        let (result, ring) = set(false, Ring::new(Some(0), Some(0))).await;
        assert_eq!(result.unwrap(), report(false, false, false));
        assert!(ring.changes().is_empty());

        let mut ring = Ring::new(Some(1), Some(1));
        ring.refuses = vec![HR, SPO2];
        let (result, _) = set(false, ring).await;
        assert_eq!(result.unwrap(), report(true, true, false));
    }

    /// Neither on nor off: a ring left in "live" mode still measures.
    #[tokio::test(start_paused = true)]
    async fn off_also_ends_the_other_modes() {
        let (result, ring) = set(false, Ring::new(Some(3), Some(0))).await;
        assert_eq!(result.unwrap(), report(false, false, true));
        assert_eq!(ring.changes(), [[0x2f, 0x03, 0x22, HR, 0]]);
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
        // 1 to 3 are the ring's ways of saying "not this key". Anything else is unclear, so it may be tried again.
        for key_state in [Some(1), Some(2), Some(3), Some(9), None] {
            let mut ring = Ring::new(Some(0), Some(0));
            ring.key_state = key_state;
            let (result, ring) = enable(ring).await;
            match (key_state, result) {
                (Some(1..=3), Err(SyncError::KeyRejected)) => {}
                (Some(9) | None, Err(SyncError::Failed(text))) => {
                    assert_eq!(text, "the ring didn't finish the key check");
                }
                (_, result) => panic!("{key_state:?}: {result:?}"),
            }
            let written = ring.written.lock().unwrap();
            assert!(written.iter().all(|w| matches!(w[2], 0x2b | 0x2d)));
        }
    }

    #[tokio::test(start_paused = true)]
    async fn a_sync_reports_them_and_never_switches_them_on() {
        let db = std::env::temp_dir().join(format!("ring-bridge-{}.db", std::process::id()));
        let path = db.to_string_lossy().into_owned();
        let only_spo2 = Measurements {
            heart_rate_on: false,
            heart_rate_live: false,
            spo2_on: true,
        };
        for (spo2, expected) in [(Some(1), Some(only_spo2)), (None, None)] {
            let (session, ring) = session(Ring::new(Some(0), spo2));
            let said = Said::default();
            let report = session.sync(path.clone(), KEY.into(), Box::new(said.clone()));
            assert_eq!(report.await.unwrap().measurements, expected);
            // This ring doesn't answer the clock either.
            let clock = "clock sent: the ring didn't answer";
            assert!(said.0.lock().unwrap().iter().any(|stage| stage == clock));
            assert!(ring.changes().is_empty());
        }
        let _ = std::fs::remove_file(db);
    }

    async fn set_steps(on: bool, ring: Ring) -> (Result<StepDataReport, SyncError>, Arc<Ring>) {
        let (session, ring) = session(ring);
        (session.set_step_data(KEY.into(), on).await, ring)
    }

    #[tokio::test(start_paused = true)]
    async fn step_data_is_switched_alone_and_read_back() {
        for (on, before, mode) in [(true, 0, 1), (false, 1, 0), (false, 3, 0)] {
            let (result, ring) = set_steps(on, Ring::with_steps(Some(before))).await;
            assert_eq!(result.unwrap(), StepDataReport { on, changed: true });
            assert_eq!(ring.changes(), [[0x2f, 0x03, 0x22, STEPS, mode]]);
        }
    }

    #[tokio::test(start_paused = true)]
    async fn step_data_that_is_like_that_already_is_left_alone() {
        for on in [true, false] {
            let (result, ring) = set_steps(on, Ring::with_steps(Some(on.into()))).await;
            assert_eq!(result.unwrap(), StepDataReport { on, changed: false });
            assert!(ring.changes().is_empty());
        }
    }

    #[tokio::test(start_paused = true)]
    async fn refused_step_data_shows_in_the_result() {
        for (on, before) in [(true, 0), (false, 1), (true, 3)] {
            let mut ring = Ring::with_steps(Some(before));
            ring.refuses = vec![STEPS];
            let (result, _) = set_steps(on, ring).await;
            assert_eq!(
                result.unwrap(),
                StepDataReport {
                    on: !on,
                    changed: false
                }
            );
        }
    }

    /// It isn't on, but it didn't do as it was told either.
    #[tokio::test(start_paused = true)]
    async fn step_data_left_in_an_unknown_mode_is_no_success() {
        let mut ring = Ring::with_steps(Some(3));
        ring.refuses = vec![STEPS];
        let (result, _) = set_steps(false, ring).await;
        assert!(matches!(result, Err(SyncError::Failed(_))));
    }

    #[tokio::test(start_paused = true)]
    async fn step_data_stays_as_it_is_when_the_ring_is_unclear() {
        let silent = Ring::with_steps(None);
        let mut no_key = Ring::with_steps(Some(0));
        no_key.key_state = Some(1);
        let mut chatters = Ring::with_steps(Some(0));
        chatters.chatters = true;
        for ring in [silent, no_key, chatters] {
            let (result, ring) = set_steps(true, ring).await;
            assert!(result.is_err());
            assert!(ring.changes().is_empty());
        }

        let (session, ring) = session(Ring::with_steps(Some(0)));
        session.cancel("test".into());
        let result = session.set_step_data(KEY.into(), true).await;
        assert!(matches!(result, Err(SyncError::Interrupted { .. })));
        assert!(ring.written.lock().unwrap().is_empty());
    }

    /// The other two answers don't depend on it, and a sync never switches it on.
    #[tokio::test(start_paused = true)]
    async fn a_sync_reports_step_data_or_that_the_ring_did_not_say() {
        let db = std::env::temp_dir().join(format!("ring-bridge-steps-{}.db", std::process::id()));
        let path = db.to_string_lossy().into_owned();
        let answers = [
            (Some(1), Some(true)),
            (Some(0), Some(false)),
            (Some(3), Some(false)),
            (None, None),
        ];
        for (steps, expected) in answers {
            let (session, ring) = session(Ring::with_steps(steps));
            let sync = session.sync(path.clone(), KEY.into(), Box::new(IgnoreProgress));
            let report = sync.await.unwrap();
            assert_eq!(report.step_data_on, expected);
            assert!(report.measurements.unwrap().spo2_on);
            assert!(ring.changes().is_empty());
        }
        let _ = std::fs::remove_file(db);
    }

    /// Asked by the next sync after a live measurement lost its link.
    #[tokio::test(start_paused = true)]
    async fn a_ring_left_in_live_mode_says_so() {
        let (session, _) = session(Ring::new(Some(3), Some(1)));
        let client = session.client();
        client.authenticate(&[7; 16]).await.unwrap();
        let answer = ask(&client).await.unwrap();
        assert!(answer.heart_rate_live && !answer.heart_rate_on && answer.spo2_on);
    }

    /// Upstream waits 1.5 seconds for each answer.
    #[tokio::test(start_paused = true)]
    async fn slow_answers_still_count() {
        let mut ring = Ring::new(Some(1), Some(1));
        ring.delay = Duration::from_millis(1_400);
        let (session, _) = session(ring);
        let client = session.client();
        client.authenticate(&[7; 16]).await.unwrap();
        let answer = ask(&client).await.unwrap();
        assert!(answer.heart_rate_on && answer.spo2_on);
    }

    /// It never says which measurements are on, and never stops talking.
    #[tokio::test(start_paused = true)]
    async fn a_ring_that_only_chatters_holds_nothing_up() {
        let chatters = || {
            let mut ring = Ring::new(Some(0), Some(0));
            ring.chatters = true;
            ring
        };
        let minute = Duration::from_secs(60);

        let (result, ring) = timeout(minute, enable(chatters())).await.unwrap();
        assert!(matches!(result, Err(SyncError::Failed(_))));
        assert!(ring.changes().is_empty());

        let db = std::env::temp_dir().join(format!("ring-bridge-chat-{}.db", std::process::id()));
        let path = db.to_string_lossy().into_owned();
        let (session, _) = session(chatters());
        let sync = session.sync(path, KEY.into(), Box::new(IgnoreProgress));
        let report = timeout(minute, sync).await.unwrap().unwrap();
        assert_eq!(report.measurements, None);
        let _ = std::fs::remove_file(db);
    }

    /// Left live and subscribed by a run that lost its link: a heartbeat every 0.8 seconds, all the time.
    #[tokio::test(start_paused = true)]
    async fn heartbeats_in_between_hold_nothing_up() {
        let (session, ring) = session(Ring::new(Some(3), Some(1)));
        let beating = session.clone();
        tokio::spawn(async move {
            loop {
                beating.push_frame(vec![0x2f, 0x0f, 0x28, HR, 0, 0, 0, 0, 0x20, 0x13]);
                sleep(Duration::from_millis(800)).await;
            }
        });

        let client = session.client();
        client.authenticate(&[7; 16]).await.unwrap();
        assert!(ask(&client).await.unwrap().heart_rate_live);

        let result = session.set_measurements(KEY.into(), true).await;
        assert_eq!(result.unwrap(), report(true, true, true));
        assert_eq!(ring.changes(), [[0x2f, 0x03, 0x22, HR, 1]]);
    }

    #[tokio::test(start_paused = true)]
    async fn a_cancelled_session_sends_nothing() {
        let (session, ring) = session(Ring::new(Some(0), Some(0)));
        session.cancel("test".into());
        let result = session.set_measurements(KEY.into(), true).await;
        assert!(matches!(result, Err(SyncError::Interrupted { reason }) if reason == "test"));
        assert!(ring.written.lock().unwrap().is_empty());
    }
}
