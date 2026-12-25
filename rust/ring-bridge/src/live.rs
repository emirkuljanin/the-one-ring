//! The pulse right now, beat by beat, for up to a minute (docs/product.md → Live heart rate).
//!
//! oura-link does the streaming (`OuraClient::live_heart_rate`). It always leaves the ring on automatic and never
//! checks that, so this module puts the earlier mode back itself and reads it back.

use std::time::Duration;

use oura_link::client::HeartRateSample;
use oura_link::transport::Transport;
use oura_link::OuraClient;
use oura_protocol::protocol::subscription_mode::{LATEST, OFF};
use oura_protocol::protocol::{
    feature,
    feature_mode,
    req_set_feature_mode,         // ring-safety: tier2-approved 2026-12-25
    req_set_feature_subscription, // ring-safety: tier2-approved 2026-12-25
};
use tokio::time::{sleep, timeout};

use crate::error::{auth_failure, SyncError};
use crate::key::parse_key;
use crate::measurements::status;
use crate::session::RingSession;

/// How long it listens for beats, unless [`RingSession::finish_live`] ends it.
const LISTEN: Duration = Duration::from_secs(60);

/// The key check and one question. Every frame restarts the key check's wait for a reply, so without this a ring
/// that keeps sending something else could hold it up.
const START_LIMIT: Duration = Duration::from_secs(15);

/// With one question per try (`ANSWER_LIMIT`, 3 seconds) and the pauses, all tries together take 11 seconds at most.
const PUT_BACK_TRIES: u32 = 3;
const BETWEEN_TRIES: Duration = Duration::from_secs(1);

/// Receives a live measurement as it happens. Called from Rust worker threads, so it must be thread-safe and must
/// not block for long.
#[uniffi::export(callback_interface)]
pub trait LiveHeartRateListener: Send + Sync {
    /// The ring knows the key, and is told to measure now. Beats follow once it has found the pulse.
    fn on_started(&self);
    /// One heartbeat: the time since the one before it, and the pulse that makes.
    fn on_beat(&self, bpm: u16, interval_ms: u16);
}

/// How a live measurement ended.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct LiveReport {
    /// The ring confirmed that it's back in the mode it had before. False: it may still be measuring live.
    pub put_back: bool,
}

#[uniffi::export(async_runtime = "tokio")]
impl RingSession {
    /// Measures the pulse for up to 60 seconds, then puts the ring's daytime heart rate mode back and reads it back.
    ///
    /// **Tier 2** (docs/ring-safety.md): it changes what the ring measures while it runs. The app calls it only
    /// after the user confirmed, never by itself, and running it on the real ring needs the owner's OK.
    ///
    /// Ring commands sent: authenticate, stream setup (tier 1), feature status (tier 0), and daytime heart rate's
    /// mode and subscription (tier 2). Nothing is changed when the status can't be read.
    ///
    /// End it early with [`RingSession::finish_live`]. [`RingSession::cancel`] is for a link that is gone: it stops at
    /// once and puts nothing back.
    pub async fn measure_live(
        &self,
        key_hex: String,
        listener: Box<dyn LiveHeartRateListener>,
    ) -> Result<LiveReport, SyncError> {
        self.unless_stopped(async {
            let key = parse_key(&key_hex)
                .ok_or_else(|| SyncError::Failed("auth key must be 32 hex chars".into()))?;
            let client = self.client();
            let start = async {
                client.authenticate(&key).await.map_err(auth_failure)?;
                status(&client, feature::DAYTIME_HR).await
            };
            let before = timeout(START_LIMIT, start).await.unwrap_or_else(|_| {
                Err(SyncError::Failed("the ring didn't answer in time".into()))
            })?;

            let mut finish = self.finish.subscribe();
            if *finish.borrow() {
                return Ok(LiveReport { put_back: true }); // stopped before anything changed
            }
            listener.on_started();
            let on_beat = |beat: HeartRateSample| listener.on_beat(beat.bpm, beat.ibi_ms);
            let beats = client.live_heart_rate(LISTEN, false, on_beat); // ring-safety: tier2-approved 2026-12-25
            let listened = tokio::select! {
                biased;
                _ = finish.changed() => Ok(()),
                result = beats => result,
            };
            let put_back = put_back(&client, mode_to_return_to(before.mode)).await;
            listened.map_err(|e| SyncError::Failed(format!("measuring live: {e}")))?;
            Ok(LiveReport { put_back })
        })
        .await
    }

    /// Ends a running [`RingSession::measure_live`] early: it still puts the ring's mode back. Called before the
    /// ring was told to measure, nothing is changed at all.
    pub fn finish_live(&self) {
        self.finish.send_replace(true);
    }
}

/// A ring found in live mode was left there by a run that lost its link. What it did before that is unknown, so it
/// goes to automatic: what upstream and the official app leave it on.
fn mode_to_return_to(before: u8) -> u8 {
    if before == feature_mode::CONNECTED_LIVE {
        feature_mode::AUTOMATIC
    } else {
        before
    }
}

/// True once the ring says that it's in `mode` and no longer sends every beat.
async fn put_back<T: Transport>(client: &OuraClient<T>, mode: u8) -> bool {
    let no_beats = req_set_feature_subscription(feature::DAYTIME_HR, OFF); // ring-safety: tier2-approved 2026-12-25
    let mode_back = req_set_feature_mode(feature::DAYTIME_HR, mode); // ring-safety: tier2-approved 2026-12-25
    for attempt in 0..PUT_BACK_TRIES {
        if attempt > 0 {
            sleep(BETWEEN_TRIES).await;
        }
        // The replies don't matter: what counts is what the ring says below.
        let ring = client.transport();
        let _ = ring.write(&mode_back).await;
        let _ = ring.write(&no_beats).await;
        if let Ok(now) = status(client, feature::DAYTIME_HR).await {
            if now.mode == mode && now.subscription != LATEST {
                return true;
            }
        }
    }
    false
}

#[cfg(test)]
mod tests {
    use std::sync::{Arc, Mutex, OnceLock, Weak};

    use tokio::time::{sleep, Instant};

    use super::*;
    use crate::session::BleWriter;

    const KEY: &str = "0123456789abcdef0123456789abcdef";
    const HR: u8 = 0x02;
    const OFF: u8 = 0;
    const AUTOMATIC: u8 = 1;
    const LIVE: u8 = 3;

    /// A worn ring: while it's in live mode and subscribed, it sends a beat every 800 ms.
    #[derive(Default)]
    struct State {
        mode: u8,
        subscription: u8,
        written: Vec<Vec<u8>>,
        beating: bool,
    }

    struct Ring {
        state: Mutex<State>,
        /// Its answer to the key check: 0 is yes.
        key_state: u8,
        /// Says nothing about its mode.
        silent: bool,
        /// Refuses this many commands to stop, for the mode and the subscription each. It keeps beating meanwhile.
        stubborn: [Mutex<u32>; 2],
        /// Also sends something unrelated every second.
        chatters: bool,
        session: OnceLock<Weak<RingSession>>,
    }

    impl Ring {
        fn new(mode: u8) -> Self {
            Self {
                state: Mutex::new(State {
                    mode,
                    ..State::default()
                }),
                key_state: 0,
                silent: false,
                stubborn: Default::default(),
                chatters: false,
                session: OnceLock::new(),
            }
        }

        fn reply(&self, request: &[u8]) -> Option<Vec<u8>> {
            let mut state = self.state.lock().unwrap();
            match request {
                [0x2f, _, 0x2b, ..] => Some([&[0x2f, 0x10, 0x2c][..], &[7; 15]].concat()),
                [0x2f, _, 0x2d, ..] => Some(vec![0x2f, 0x02, 0x2e, self.key_state]),
                [0x2f, _, 0x20, _] if self.silent => None,
                [0x2f, _, 0x20, id] => Some(vec![
                    0x2f,
                    0x06,
                    0x21,
                    *id,
                    state.mode,
                    0,
                    0,
                    state.subscription,
                ]),
                [0x2f, _, 0x22, HR, mode] => {
                    if *mode != LIVE && self.refuses(0) {
                        return Some(vec![0x2f, 0x03, 0x23, HR, 0x02]);
                    }
                    state.mode = *mode;
                    Some(vec![0x2f, 0x03, 0x23, HR, 0x00])
                }
                [0x2f, _, 0x26, HR, subscription] => {
                    if *subscription == OFF && self.refuses(1) {
                        return Some(vec![0x2f, 0x03, 0x27, HR, 0x02]);
                    }
                    state.subscription = *subscription;
                    Some(vec![0x2f, 0x03, 0x27, HR, 0x00])
                }
                _ => None,
            }
        }

        fn refuses(&self, what: usize) -> bool {
            let mut left = self.stubborn[what].lock().unwrap();
            let refuses = *left > 0;
            *left = left.saturating_sub(1);
            refuses
        }

        fn is_live(&self) -> bool {
            let state = self.state.lock().unwrap();
            state.mode == LIVE && state.subscription == 2
        }

        /// The tier 2 commands it got, as (what, value).
        fn changes(&self) -> Vec<(u8, u8)> {
            let state = self.state.lock().unwrap();
            let changes = state.written.iter().filter_map(|w| match w[..] {
                [0x2f, 0x03, what @ (0x22 | 0x26), HR, value] => Some((what, value)),
                _ => None,
            });
            changes.collect()
        }

        fn mode(&self) -> (u8, u8) {
            let state = self.state.lock().unwrap();
            (state.mode, state.subscription)
        }
    }

    struct Writer(Arc<Ring>);

    impl BleWriter for Writer {
        fn write(&self, data: Vec<u8>) {
            let ring = self.0.clone();
            ring.state.lock().unwrap().written.push(data.clone());
            let session = ring.session.get().and_then(Weak::upgrade).unwrap();
            if let Some(reply) = ring.reply(&data) {
                session.push_frame(reply);
            }
            let starts =
                ring.is_live() && !std::mem::replace(&mut ring.state.lock().unwrap().beating, true);
            if starts {
                tokio::spawn(async move {
                    sleep(Duration::from_millis(800)).await;
                    while ring.is_live() {
                        // 800 ms (0x320), marked as valid, and one that isn't.
                        session.push_frame(vec![0x2f, 0x0f, 0x28, HR, 0, 0, 0, 0, 0x20, 0x13]);
                        session.push_frame(vec![0x2f, 0x0f, 0x28, HR, 0, 0, 0, 0, 0x20, 0x23]);
                        sleep(Duration::from_millis(800)).await;
                    }
                    ring.state.lock().unwrap().beating = false;
                });
            }
        }
    }

    #[derive(Default)]
    struct Heard {
        started: Mutex<u32>,
        beats: Mutex<Vec<(u16, u16)>>,
        /// Ends the measurement at this beat, like a tap on Stop.
        stop_at: Option<usize>,
        session: OnceLock<Weak<RingSession>>,
    }

    struct Listener(Arc<Heard>);

    impl LiveHeartRateListener for Listener {
        fn on_started(&self) {
            *self.0.started.lock().unwrap() += 1;
        }
        fn on_beat(&self, bpm: u16, interval_ms: u16) {
            let mut beats = self.0.beats.lock().unwrap();
            beats.push((bpm, interval_ms));
            if Some(beats.len()) == self.0.stop_at {
                let session = self.0.session.get().and_then(Weak::upgrade).unwrap();
                session.finish_live();
            }
        }
    }

    struct Run {
        session: Arc<RingSession>,
        ring: Arc<Ring>,
        heard: Arc<Heard>,
    }

    impl Run {
        fn new(ring: Ring, heard: Heard) -> Self {
            let (ring, heard) = (Arc::new(ring), Arc::new(heard));
            let session = RingSession::new(Box::new(Writer(ring.clone())));
            ring.session.set(Arc::downgrade(&session)).unwrap();
            heard.session.set(Arc::downgrade(&session)).unwrap();
            if ring.chatters {
                let session = session.clone();
                tokio::spawn(async move {
                    loop {
                        session.push_frame(vec![0x42, 0x00]);
                        sleep(Duration::from_secs(1)).await;
                    }
                });
            }
            Self {
                session,
                ring,
                heard,
            }
        }

        async fn measure(&self) -> Result<LiveReport, SyncError> {
            let listener = Box::new(Listener(self.heard.clone()));
            self.session.measure_live(KEY.into(), listener).await
        }

        fn beats(&self) -> usize {
            self.heard.beats.lock().unwrap().len()
        }
    }

    const PUT_BACK: LiveReport = LiveReport { put_back: true };

    #[tokio::test(start_paused = true)]
    async fn measures_a_minute_and_puts_the_mode_back() {
        for before in [AUTOMATIC, OFF] {
            let run = Run::new(Ring::new(before), Heard::default());
            let start = Instant::now();

            assert_eq!(run.measure().await.unwrap(), PUT_BACK);

            assert_eq!(*run.heard.started.lock().unwrap(), 1);
            let beats = run.beats();
            assert!((70..=75).contains(&beats), "{beats}");
            assert!(run
                .heard
                .beats
                .lock()
                .unwrap()
                .iter()
                .all(|b| *b == (75, 800)));
            let seconds = start.elapsed().as_secs();
            assert!((60..75).contains(&seconds), "{seconds}");
            assert_eq!(run.ring.mode(), (before, 0));
            // Upstream asks four times and leaves automatic; the last two are ours.
            let changes = run.ring.changes();
            assert_eq!(changes[..2], [(0x22, LIVE), (0x26, 2)]);
            assert_eq!(changes[changes.len() - 2..], [(0x22, before), (0x26, 0)]);
        }
    }

    #[tokio::test(start_paused = true)]
    async fn stopping_early_puts_the_mode_back_too() {
        for before in [AUTOMATIC, OFF] {
            let heard = Heard {
                stop_at: Some(3),
                ..Heard::default()
            };
            let run = Run::new(Ring::new(before), heard);

            assert_eq!(run.measure().await.unwrap(), PUT_BACK);

            assert_eq!(run.beats(), 3);
            assert_eq!(run.ring.mode(), (before, 0));
            assert_eq!(
                run.ring.changes(),
                [(0x22, LIVE), (0x26, 2), (0x22, before), (0x26, 0)]
            );
        }
    }

    #[tokio::test(start_paused = true)]
    async fn stopping_before_it_starts_changes_nothing() {
        let run = Run::new(Ring::new(AUTOMATIC), Heard::default());
        run.session.finish_live();

        assert_eq!(run.measure().await.unwrap(), PUT_BACK);

        assert_eq!(*run.heard.started.lock().unwrap(), 0);
        assert!(run.ring.changes().is_empty());
    }

    /// Left there by a run that lost its link: subscribed, it sends beats before anything was asked.
    #[tokio::test(start_paused = true)]
    async fn a_ring_already_in_live_mode_goes_to_automatic() {
        for subscription in [OFF, 2] {
            let ring = Ring::new(LIVE);
            ring.state.lock().unwrap().subscription = subscription;
            let run = Run::new(ring, Heard::default());
            assert_eq!(run.measure().await.unwrap(), PUT_BACK);
            assert_eq!(run.ring.mode(), (AUTOMATIC, 0));
        }
    }

    #[tokio::test(start_paused = true)]
    async fn other_frames_never_hide_that_the_ring_is_back() {
        let mut ring = Ring::new(AUTOMATIC);
        ring.chatters = true;
        let heard = Heard {
            stop_at: Some(1),
            ..Heard::default()
        };
        let run = Run::new(ring, heard);
        assert_eq!(run.measure().await.unwrap(), PUT_BACK);
    }

    #[tokio::test(start_paused = true)]
    async fn tries_again_and_says_when_the_ring_stays_live() {
        for (refusals, put_back) in [(2, true), (100, false)] {
            let heard = Heard {
                stop_at: Some(1),
                ..Heard::default()
            };
            let mut ring = Ring::new(AUTOMATIC);
            ring.stubborn = [Mutex::new(refusals), Mutex::new(refusals)];
            let run = Run::new(ring, heard);
            let start = Instant::now();

            assert_eq!(run.measure().await.unwrap(), LiveReport { put_back });

            let seconds = start.elapsed().as_secs();
            assert!((2..12).contains(&seconds), "tries are apart: {seconds}");

            let tries = run
                .ring
                .changes()
                .iter()
                .filter(|c| **c == (0x22, AUTOMATIC))
                .count();
            assert_eq!(tries, 3);
        }
    }

    #[tokio::test(start_paused = true)]
    async fn changes_nothing_without_a_status_or_a_valid_key() {
        let mut silent = Ring::new(AUTOMATIC);
        silent.silent = true;
        let run = Run::new(silent, Heard::default());
        assert!(matches!(run.measure().await, Err(SyncError::Failed(_))));
        assert!(run.ring.changes().is_empty());

        let mut other_key = Ring::new(AUTOMATIC);
        other_key.key_state = 1;
        let run = Run::new(other_key, Heard::default());
        assert!(matches!(run.measure().await, Err(SyncError::KeyRejected)));
        assert!(run.ring.changes().is_empty());
        assert_eq!(*run.heard.started.lock().unwrap(), 0);
    }

    #[tokio::test(start_paused = true)]
    async fn a_lost_link_ends_it_at_once() {
        let run = Run::new(Ring::new(AUTOMATIC), Heard::default());
        let (session, start) = (run.session.clone(), Instant::now());
        tokio::spawn(async move {
            sleep(Duration::from_secs(20)).await;
            session.cancel("link closed".into());
        });

        let result = run.measure().await;

        assert!(
            matches!(result, Err(SyncError::Interrupted { reason }) if reason == "link closed")
        );
        assert_eq!(start.elapsed().as_secs(), 20);
    }
}
