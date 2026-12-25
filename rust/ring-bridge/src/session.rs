//! On-device BLE sync over a platform-provided transport.
//!
//! The platform (Android `BluetoothGatt`, iOS CoreBluetooth) only moves bytes:
//! - outbound: Rust calls [`BleWriter::write`] with one request frame;
//! - inbound: the platform calls [`RingSession::push_frame`] for every notification.
//!
//! Auth, the history drain and storage all happen here, by driving oura-link's
//! `OuraClient` over [`FfiTransport`].
//!
//! Derived from open_health `crates/oura-core` @ febcdf3, MIT, (c) 2026 Thomas Marchand.
//! Deliberately NOT ported: `factory_reset` (docs/adr/0004).

use std::future::Future;
use std::sync::atomic::{AtomicU32, Ordering};
use std::sync::{Arc, Mutex};

use oura_link::transport::Transport;
use oura_link::OuraClient;
use oura_protocol::protocol::Packet;
use oura_store::storage::Store;
use tokio::sync::broadcast::error::TryRecvError;
use tokio::sync::{broadcast, watch};

use crate::error::{auth_failure, storage_failure, SyncError};
use crate::key::{parse_key, random_key, to_hex};
use crate::measurements::{self, Measurements};

/// Implemented by the platform to send one request frame to the ring's write
/// characteristic (98ED0002). Fire-and-forget: responses come back through
/// [`RingSession::push_frame`]. Called from Rust worker threads, so it must be
/// thread-safe and must not block for long.
#[uniffi::export(callback_interface)]
pub trait BleWriter: Send + Sync {
    fn write(&self, data: Vec<u8>);
}

/// Receives sync progress. `stage` is a short machine tag: "auth", "setup", "time",
/// "sync" or "rebase". Free-text diagnostics may also arrive here. During "sync",
/// `bytes_left` is the ring's count of event bytes still to transfer (0 = unknown
/// or finished) and `events_synced` is the number pulled so far this session.
#[uniffi::export(callback_interface)]
pub trait SyncProgressListener: Send + Sync {
    fn on_progress(&self, stage: String, bytes_left: u64, events_synced: u32);
}

#[derive(Debug, uniffi::Record)]
pub struct SyncReport {
    pub serial: String,
    pub events_synced: u32,
    pub inserted: u32,
    pub next_cursor: u32,
    /// What the ring measures by itself, or `None` if it didn't say.
    pub measurements: Option<Measurements>,
    /// Whether the ring records step data, or `None` if it didn't say.
    pub step_data_on: Option<bool>,
}

/// What a successful [`RingSession::pair`] installed.
///
/// `key_hex` is the ONLY copy of the ring's auth key: the ring never reads it back,
/// and losing it can only be undone by another factory reset. The caller must persist
/// it (Keystore/Keychain) before doing anything else, and must never log it.
#[derive(uniffi::Record)]
pub struct PairReport {
    pub serial: String,
    pub key_hex: String,
    /// True when the key was freshly minted, false when `existing_key_hex` was reused.
    pub minted: bool,
}

// Manual Debug so a PairReport can never print its key by accident.
impl std::fmt::Debug for PairReport {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("PairReport")
            .field("serial", &self.serial)
            .field("key_hex", &"<redacted>")
            .field("minted", &self.minted)
            .finish()
    }
}

/// A live session bound to one connected ring. The platform creates it with a writer,
/// feeds inbound frames through `push_frame`, then awaits `pair` or `sync`.
#[derive(uniffi::Object)]
pub struct RingSession {
    stop: watch::Sender<Option<String>>,
    /// Set by `finish_live` (live.rs).
    pub(crate) finish: watch::Sender<bool>,
    tx: broadcast::Sender<Vec<u8>>,
    writer: Arc<dyn BleWriter>,
}

/// Bridges oura-link's `Transport` onto the platform writer and the inbound channel.
pub(crate) struct FfiTransport {
    tx: broadcast::Sender<Vec<u8>>,
    writer: Arc<dyn BleWriter>,
}

#[async_trait::async_trait]
impl Transport for FfiTransport {
    async fn write(&self, data: &[u8]) -> oura_link::Result<()> {
        self.writer.write(data.to_vec());
        Ok(())
    }
    fn subscribe(&self) -> broadcast::Receiver<Vec<u8>> {
        self.tx.subscribe()
    }
}

#[uniffi::export(async_runtime = "tokio")]
impl RingSession {
    #[uniffi::constructor]
    pub fn new(writer: Box<dyn BleWriter>) -> Arc<Self> {
        let (tx, _) = broadcast::channel(8192);
        let (stop, _) = watch::channel(None);
        let (finish, _) = watch::channel(false);
        Arc::new(Self {
            stop,
            finish,
            tx,
            writer: Arc::from(writer),
        })
    }

    /// Interrupts a running `pair`/`sync`, even one idle-waiting for a reply.
    pub fn cancel(&self, reason: String) {
        self.stop.send_replace(Some(reason));
    }

    /// The platform pushes each inbound BLE notification frame here
    /// (from any of the notify characteristics 98ED0003..0006).
    pub fn push_frame(&self, data: Vec<u8>) {
        let _ = self.tx.send(data);
    }

    /// Authenticate, set up the app stream, align the ring clock, and drain history
    /// events into the DB at `db_path`. `key_hex` is the 32-char auth key.
    ///
    /// Ring commands sent (docs/ring-safety.md, tier 1): authenticate, app-stream
    /// setup, time sync, sleep-analysis trigger, history drain (no ACK). Also tier 0 reads:
    /// serial, firmware and the status of two measurements and the step data.
    ///
    /// The drain checkpoints its cursor after every batch, so a failed call can be
    /// retried (reconnect + call again) and resumes where it left off.
    pub async fn sync(
        &self,
        db_path: String,
        key_hex: String,
        progress: Box<dyn SyncProgressListener>,
    ) -> Result<SyncReport, SyncError> {
        self.unless_stopped(self.sync_inner(db_path, key_hex, progress))
            .await
    }

    /// Read the ring's serial number. This is **tier 0**: it needs no auth and changes
    /// nothing on the ring. It's used for the pairing confirm step ("…1234") and
    /// Diagnostics → "Test connection". It works on any ring, including one still
    /// provisioned to the official app.
    pub async fn read_serial(&self) -> Result<String, SyncError> {
        self.unless_stopped(async {
            self.client()
                .serial()
                .await
                .map_err(|e| SyncError::Failed(format!("reading the ring serial: {e}")))
        })
        .await
    }

    /// Pair with a **factory-reset** ring: install a 16-byte auth key over the
    /// connected link and verify that it authenticates.
    ///
    /// **Always pass `Some(key)`:** mint the key with `mint_key_hex()` and store it in
    /// `KeyVault` *first*. If verification fails after `set_auth_key` succeeded, the
    /// ring already holds that key, and the stored copy is the only way back in.
    /// `None` (mint inside Rust) is kept only for upstream parity, and app code must not
    /// use it. Re-installing an existing key keeps a re-paired ring's history attributable.
    ///
    /// Only valid on a reset ring. One that still holds a key answers `set_auth_key`
    /// with a non-zero status, and the call fails without changing anything.
    pub async fn pair(&self, existing_key_hex: Option<String>) -> Result<PairReport, SyncError> {
        self.unless_stopped(self.pair_inner(existing_key_hex)).await
    }
}

impl RingSession {
    /// Runs `work` until it ends or [`RingSession::cancel`] is called. After a cancel it never starts.
    pub(crate) async fn unless_stopped<T>(
        &self,
        work: impl Future<Output = Result<T, SyncError>>,
    ) -> Result<T, SyncError> {
        let mut stop = self.stop.subscribe();
        if let Some(reason) = stop.borrow().clone() {
            return Err(SyncError::Interrupted { reason });
        }
        tokio::select! {
            biased;
            _ = stop.changed() => Err(SyncError::Interrupted {
                reason: stop.borrow().clone().unwrap_or_else(|| "cancelled".into()) }),
            result = work => result,
        }
    }

    pub(crate) fn client(&self) -> OuraClient<FfiTransport> {
        OuraClient::new(FfiTransport {
            tx: self.tx.clone(),
            writer: self.writer.clone(),
        })
    }

    async fn pair_inner(&self, existing_key_hex: Option<String>) -> Result<PairReport, SyncError> {
        let fail = SyncError::Failed;
        let (key, minted) = match existing_key_hex
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
        {
            Some(hex) => (
                parse_key(hex).ok_or_else(|| fail("auth key must be 32 hex chars".into()))?,
                false,
            ),
            None => (random_key().map_err(fail)?, true),
        };
        let client = self.client();

        // Read the serial first: it needs no auth, so a dead link or a charging case
        // that won the scan fails here, before a key is installed.
        let serial = client
            .serial()
            .await
            .map_err(|e| fail(format!("reading the ring serial: {e}")))?;
        client
            .set_auth_key(&key)
            .await
            .map_err(|e| fail(format!("{e}: is the ring factory-reset?")))?;
        client.authenticate(&key).await.map_err(|e| {
            fail(format!(
                "key installed on {serial} but verification failed: {e}"
            ))
        })?;
        Ok(PairReport {
            serial,
            key_hex: to_hex(&key),
            minted,
        })
    }

    async fn sync_inner(
        &self,
        db_path: String,
        key_hex: String,
        progress: Box<dyn SyncProgressListener>,
    ) -> Result<SyncReport, SyncError> {
        let fail = |e: String| SyncError::Failed(e);
        let key =
            parse_key(&key_hex).ok_or_else(|| fail("auth key must be 32 hex chars".into()))?;
        let client = self.client();

        progress.on_progress("auth".into(), 0, 0);
        client.authenticate(&key).await.map_err(auth_failure)?;
        progress.on_progress("setup".into(), 0, 0);
        client
            .setup_app_stream()
            .await
            .map_err(|e| fail(e.to_string()))?;
        // Push the phone clock so this boot logs a `time_sync` anchor: the only
        // wall-clock anchor in the event stream, retroactive for the whole boot epoch.
        progress.on_progress("time".into(), 0, 0);
        // Only for the log: without the ring's answer the sync goes on, and nothing is sent again.
        progress.on_progress(set_clock(&client).await.into(), 0, 0);
        // Ask the ring to post-process sleep before draining. It writes bedtime periods
        // (what the summary turns into nights) only after post-processing.
        // Fire-and-forget: a refusal is not a sync failure.
        let _ = client.check_sleep_analysis(false).await;
        let serial = client.serial().await.unwrap_or_else(|_| "unknown".into());
        let info = client.firmware().await.ok();
        // Only a read, for the app to say when they're off. A ring that doesn't answer still syncs.
        let measurements = measurements::ask(&client).await;
        let step_data_on = measurements::ask_step_data(&client).await;

        // Mutex<Store> keeps the future Send across awaits (rusqlite's Connection is
        // !Sync) while still writing incrementally.
        let store = Mutex::new(Store::open(&db_path).map_err(|e| storage_failure("open", e, 0))?);
        store
            .lock()
            .unwrap()
            .upsert_device(&serial, None, info.as_ref())
            .map_err(|e| storage_failure("upsert_device", e, 0))?;
        let cursor = store
            .lock()
            .unwrap()
            .cursor(&serial)
            .map_err(|e| storage_failure("read_cursor", e, 0))?;

        let inserted = AtomicU32::new(0);
        let db_err: Mutex<Option<SyncError>> = Mutex::new(None);
        let ctx = DrainCtx {
            client: &client,
            serial: &serial,
            store: &store,
            inserted: &inserted,
            db_err: &db_err,
            progress: progress.as_ref(),
        };
        progress.on_progress("sync".into(), 0, 0);
        let mut rejected_cursor_rebased = false;
        let mut outcome = match drain_into_store(&ctx, cursor).await {
            Ok(outcome) => outcome,
            Err(error) if cursor > 0 && is_rejected_history_cursor(&error.to_string()) => {
                // Ring 5 rejects a stale/end cursor with ExtGetEvent result 0xff. Rebase
                // transactionally; inserts are deduplicated.
                rebase_cursor(&store, &serial, cursor)?;
                progress.on_progress("rebase".into(), 0, 0);
                rejected_cursor_rebased = true;
                drain_into_store(&ctx, 0).await?
            }
            Err(error) => return Err(error),
        };

        if outcome.events_synced == 0 && cursor > 0 && !rejected_cursor_rebased {
            let marker_present = cursor_marker_present(&client, cursor).await.map_err(fail)?;
            if should_rebase_cursor(cursor, outcome.events_synced, marker_present) {
                // Checkpoint zero before the recovery drain, so a dropped link resumes
                // the new epoch rather than the stale cursor.
                rebase_cursor(&store, &serial, cursor)?;
                progress.on_progress("rebase".into(), 0, 0);
                outcome = drain_into_store(&ctx, 0).await?;
            }
        }
        // Fallback time anchor: the newest drained ring timestamp paired with the phone
        // clock dates this boot when the firmware never emits time_sync/rtc events.
        if let Some((ring_ds, unix)) =
            phone_anchor_coords(outcome.events_synced, outcome.next_cursor, now_unix())
        {
            if let Err(error) = store
                .lock()
                .unwrap()
                .insert_phone_anchor(&serial, ring_ds, unix)
            {
                progress.on_progress(format!("phone anchor not saved: {error}"), 0, 0);
            }
        }
        Ok(SyncReport {
            serial,
            events_synced: outcome.events_synced,
            inserted: inserted.into_inner(),
            next_cursor: outcome.next_cursor,
            measurements,
            step_data_on,
        })
    }
}

/// Sets the ring's clock to the phone's and says, for the log, whether the ring answered. Upstream throws the
/// answer away and reports success either way.
///
/// The answer has tag `0x13`. What's in it isn't fully decoded (open_oura's notes, from a Ring 3), so this can't
/// tell a yes from a no.
async fn set_clock<T: Transport>(client: &OuraClient<T>) -> &'static str {
    let mut heard = client.transport().subscribe();
    // Never with our transport: its write always says yes. If the phone can't send, the app ends the whole
    // session instead (RingSessionAdapter.kt).
    if client.sync_time_app().await.is_err() {
        return "clock not set: the command wasn't sent";
    }
    let mut anything = false;
    loop {
        match heard.try_recv() {
            Ok(frame) if Packet::parse_many(&frame).iter().any(|p| p.tag == 0x13) => {
                return "clock sent: the ring answered";
            }
            Ok(_) | Err(TryRecvError::Lagged(_)) => anything = true,
            Err(TryRecvError::Empty | TryRecvError::Closed) => break,
        }
    }
    if anything {
        "clock sent: the ring sent something else"
    } else {
        "clock sent: the ring didn't answer"
    }
}

struct DrainCtx<'a> {
    client: &'a OuraClient<FfiTransport>,
    serial: &'a str,
    store: &'a Mutex<Store>,
    inserted: &'a AtomicU32,
    db_err: &'a Mutex<Option<SyncError>>,
    progress: &'a dyn SyncProgressListener,
}

fn rebase_cursor(store: &Mutex<Store>, serial: &str, cursor: u32) -> Result<(), SyncError> {
    store
        .lock()
        .unwrap()
        .set_cursor(serial, 0)
        .map_err(|e| storage_failure("rebase_cursor", e, cursor))
}

/// Drain one incremental range, committing each batch before checkpointing it.
/// Returning `false` from a callback stops the drain, so a database failure can never
/// advance the cursor past data that was not persisted. The ring gets no ACK either way.
async fn drain_into_store(
    ctx: &DrainCtx<'_>,
    cursor: u32,
) -> Result<oura_link::client::SyncOutcome, SyncError> {
    let batch = Mutex::new(Vec::new());
    let checkpoint = AtomicU32::new(cursor);
    let outcome = ctx
        .client
        .drain_events(
            cursor,
            |ev| {
                batch.lock().unwrap().push(ev.clone());
                true
            },
            |p| {
                let mut events = batch.lock().unwrap();
                match ctx
                    .store
                    .lock()
                    .unwrap()
                    .commit_batch(ctx.serial, &events, p.next_cursor)
                {
                    Ok(count) => {
                        ctx.inserted.fetch_add(count, Ordering::Relaxed);
                        checkpoint.store(p.next_cursor, Ordering::Relaxed);
                        events.clear();
                        ctx.progress.on_progress(
                            "sync".into(),
                            p.bytes_left as u64,
                            p.events_synced,
                        );
                        true
                    }
                    Err(error) => {
                        *ctx.db_err.lock().unwrap() = Some(storage_failure(
                            "commit_batch",
                            error,
                            checkpoint.load(Ordering::Relaxed),
                        ));
                        false
                    }
                }
            },
        )
        .await;
    // A callback failure surfaces as a protocol error; the database cause wins.
    if let Some(error) = ctx.db_err.lock().unwrap().take() {
        return Err(error);
    }
    outcome.map_err(|e| SyncError::Failed(e.to_string()))
}

/// An empty incremental fetch is normally legitimate. Verify it cheaply: a healthy
/// cursor points one past a retained event. If that marker is absent, the ring clock
/// rebooted below the cursor, and a from-zero drain is required. No SQLite writes.
async fn cursor_marker_present(
    client: &OuraClient<FfiTransport>,
    cursor: u32,
) -> Result<bool, String> {
    if cursor == 0 {
        return Ok(true);
    }
    let outcome = client
        .drain_events(cursor - 1, |_| true, |_| true)
        .await
        .map_err(|e| e.to_string())?;
    Ok(outcome.events_synced > 0 && outcome.next_cursor >= cursor)
}

fn should_rebase_cursor(cursor: u32, events_synced: u32, marker_present: bool) -> bool {
    cursor > 0 && events_synced == 0 && !marker_present
}

fn is_rejected_history_cursor(error: &str) -> bool {
    error.contains("extended history request failed with result code 0xff")
}

fn now_unix() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

/// Pair the newest drained ring timestamp with the phone clock for `phone_anchors`.
/// Only meaningful when this sync actually observed new ring time.
fn phone_anchor_coords(events_synced: u32, next_cursor: u32, now: u64) -> Option<(u32, u32)> {
    if events_synced == 0 || next_cursor == 0 || now == 0 {
        return None;
    }
    let unix = u32::try_from(now).ok()?;
    Some((next_cursor - 1, unix))
}

#[cfg(test)]
mod tests {
    use super::*;

    struct SilentWriter;
    impl BleWriter for SilentWriter {
        fn write(&self, _: Vec<u8>) {}
    }
    struct IgnoreProgress;
    impl SyncProgressListener for IgnoreProgress {
        fn on_progress(&self, _: String, _: u64, _: u32) {}
    }

    #[tokio::test]
    async fn cancellation_interrupts_rust_waiting_for_auth_reply() {
        let session = RingSession::new(Box::new(SilentWriter));
        let running = session.clone();
        let task = tokio::spawn(async move {
            running
                .sync(
                    "unused.db".into(),
                    "0123456789abcdef0123456789abcdef".into(),
                    Box::new(IgnoreProgress),
                )
                .await
        });
        tokio::task::yield_now().await;
        session.cancel("background".into());
        let result = tokio::time::timeout(std::time::Duration::from_secs(1), task)
            .await
            .unwrap()
            .unwrap();
        assert!(matches!(result, Err(SyncError::Interrupted { reason }) if reason == "background"));
    }

    #[tokio::test]
    async fn read_serial_honours_cancel() {
        let session = RingSession::new(Box::new(SilentWriter));
        session.cancel("test".into());
        let result = session.read_serial().await;
        assert!(matches!(result, Err(SyncError::Interrupted { reason }) if reason == "test"));
    }

    #[test]
    fn pair_report_debug_never_prints_the_key() {
        let report = PairReport {
            serial: "S1".into(),
            key_hex: "0123456789abcdef0123456789abcdef".into(),
            minted: true,
        };
        let printed = format!("{report:?}");
        assert!(!printed.contains("0123456789abcdef"), "{printed}");
    }

    #[test]
    fn phone_anchor_requires_new_ring_time() {
        assert!(phone_anchor_coords(0, 500, 1_789_056_420).is_none());
        assert!(phone_anchor_coords(3, 0, 1_789_056_420).is_none());
        assert_eq!(
            phone_anchor_coords(3, 705_001, 1_789_056_420),
            Some((705_000, 1_789_056_420))
        );
    }

    #[test]
    fn rebases_empty_sync_when_saved_cursor_marker_is_missing() {
        assert!(should_rebase_cursor(184_190_174, 0, false));
    }

    #[test]
    fn keeps_healthy_or_progressing_cursor() {
        assert!(!should_rebase_cursor(5_586_831, 0, true));
        assert!(!should_rebase_cursor(5_586_831, 12, false));
        assert!(!should_rebase_cursor(0, 0, false));
    }

    #[test]
    fn recognizes_ring5_rejected_cursor_result() {
        assert!(is_rejected_history_cursor(
            "protocol error: extended history request failed with result code 0xff"
        ));
        assert!(!is_rejected_history_cursor("BLE link lost mid-batch"));
    }

    /// Answers every command with the same frames.
    struct ClockWriter {
        tx: broadcast::Sender<Vec<u8>>,
        answers: Vec<Vec<u8>>,
        written: Mutex<Vec<Vec<u8>>>,
    }
    impl BleWriter for ClockWriter {
        fn write(&self, data: Vec<u8>) {
            self.written.lock().unwrap().push(data);
            for answer in &self.answers {
                let _ = self.tx.send(answer.clone());
            }
        }
    }

    /// What the log says about the clock when the ring answers like this.
    async fn clock_log(answers: &[&[u8]]) -> &'static str {
        let (tx, _) = broadcast::channel(64);
        let writer = Arc::new(ClockWriter {
            tx: tx.clone(),
            answers: answers.iter().map(|a| a.to_vec()).collect(),
            written: Mutex::default(),
        });
        let transport = FfiTransport {
            tx,
            writer: writer.clone(),
        };
        let client = OuraClient::new(transport).with_quiet(std::time::Duration::from_millis(20));
        let said = set_clock(&client).await;
        let written = writer.written.lock().unwrap();
        let tags: Vec<u8> = written.iter().map(|w| w[0]).collect();
        assert_eq!(
            tags,
            [0x12],
            "the clock is sent once, whatever the ring says"
        );
        said
    }

    #[tokio::test]
    async fn the_log_says_whether_the_ring_answered_the_clock() {
        const ANSWER: &[u8] = &[0x13, 0x05, 0, 0, 0, 0, 0];
        const OTHER: &[u8] = &[0x2f, 0x02, 0x2f, 0x01];
        let yes = "clock sent: the ring answered";
        assert_eq!(clock_log(&[ANSWER]).await, yes);
        assert_eq!(clock_log(&[OTHER, ANSWER]).await, yes);
        let together = [OTHER, ANSWER].concat();
        assert_eq!(clock_log(&[&together]).await, yes);
        assert_eq!(
            clock_log(&[OTHER]).await,
            "clock sent: the ring sent something else"
        );
        assert_eq!(clock_log(&[]).await, "clock sent: the ring didn't answer");
    }

    fn event_frame(tag: u8, ts: u32, payload: &[u8]) -> Vec<u8> {
        let mut out = vec![tag, (4 + payload.len()) as u8];
        out.extend_from_slice(&ts.to_le_bytes());
        out.extend_from_slice(payload);
        out
    }

    fn summary_frame(events_received: u8, bytes_left: u32) -> Vec<u8> {
        let mut out = vec![0x11, 0x06, events_received, 0x00];
        out.extend_from_slice(&bytes_left.to_le_bytes());
        out
    }

    /// A scripted ring: answers the legacy history protocol with two batches, the
    /// second replaying the first's tail (which must terminate, not loop).
    struct ScriptedWriter {
        tx: broadcast::Sender<Vec<u8>>,
        step: AtomicU32,
    }
    impl BleWriter for ScriptedWriter {
        fn write(&self, data: Vec<u8>) {
            let tx = self.tx.clone();
            match data.first().copied() {
                Some(0x28) => {
                    let _ = tx.send(vec![0x29, 0x01, 0x00]);
                }
                Some(0x2f) => {
                    // Unsupported ExtGetEvent -> fall back to legacy GetEvent (0x10)
                    let _ = tx.send(vec![0x2f, 0x02, 0x00, 0x41]);
                }
                Some(0x10) => match self.step.fetch_add(1, Ordering::SeqCst) {
                    0 => {
                        let _ = tx.send(event_frame(0x43, 100, &[90, 10]));
                        let _ = tx.send(event_frame(0x43, 101, &[89, 10]));
                        let _ = tx.send(summary_frame(2, 16));
                    }
                    1 => {
                        let _ = tx.send(event_frame(0x43, 100, &[90, 10]));
                        let _ = tx.send(event_frame(0x43, 101, &[89, 10]));
                        let _ = tx.send(summary_frame(2, 0));
                    }
                    _ => {
                        let _ = tx.send(summary_frame(0, 0));
                    }
                },
                _ => {}
            }
        }
    }

    #[tokio::test]
    async fn drain_commits_batches_and_terminates_on_replayed_tail() {
        let (tx, _) = broadcast::channel(64);
        let writer = Arc::new(ScriptedWriter {
            tx: tx.clone(),
            step: AtomicU32::new(0),
        });
        let client = OuraClient::new(FfiTransport { tx, writer })
            .with_quiet(std::time::Duration::from_millis(20));
        let store = Mutex::new(Store::open_in_memory().unwrap());
        store
            .lock()
            .unwrap()
            .upsert_device("S1", None, None)
            .unwrap();
        let inserted = AtomicU32::new(0);
        let db_err = Mutex::new(None);
        let ctx = DrainCtx {
            client: &client,
            serial: "S1",
            store: &store,
            inserted: &inserted,
            db_err: &db_err,
            progress: &IgnoreProgress,
        };

        let outcome = drain_into_store(&ctx, 0).await.unwrap();
        assert_eq!(outcome.events_synced, 2);
        assert_eq!(outcome.next_cursor, 102);
        assert_eq!(inserted.load(Ordering::Relaxed), 2);
        assert_eq!(store.lock().unwrap().cursor("S1").unwrap(), 102);
    }
}
