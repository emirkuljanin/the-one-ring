//! Read-only queries over the synced SQLite database. These calls are synchronous and
//! blocking, so Kotlin must call them off the main thread (`Dispatchers.Default`).
//!
//! JSON-returning queries never throw: on failure they return `{ "error": "…" }`, so
//! the Kotlin DTO layer handles errors in one place.
//!
//! Derived from open_health `crates/oura-core` @ febcdf3, MIT, (c) 2026 Thomas Marchand.

use oura_store::storage::Store;
use serde_json::json;

use crate::error::{storage_failure, SyncError};

/// HRV RMSSD (ms) over inter-beat intervals. Returns -1 when the input is too short.
#[uniffi::export]
pub fn rmssd(ibi_ms: Vec<u16>) -> f64 {
    oura_analysis::ported::hrv::rmssd(&ibi_ms).unwrap_or(-1.0)
}

/// Resting calories depend on it (upstream's Schofield formula).
#[derive(Clone, Copy, uniffi::Enum)]
pub enum Sex {
    Female,
    Male,
    /// The average of the two formulas.
    Unspecified,
}

/// Who the calories are for. No `Debug`, so it can't end up in a log.
#[derive(uniffi::Record)]
pub struct Person {
    pub sex: Sex,
    pub age_years: f64,
    pub weight_kg: f64,
}

/// Upstream reads the person from a `profile.json` next to the database. Without one, it assumes a
/// default person. This is a local file: nothing is sent to the ring.
fn use_person(db: &std::path::Path, person: Option<&Person>) -> Result<(), String> {
    let Some(person) = person else {
        return match std::fs::remove_file(oura_summary::profile_path(db)) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(e.to_string()),
            _ => Ok(()),
        };
    };
    let sex = match person.sex {
        Sex::Female => "F",
        Sex::Male => "M",
        Sex::Unspecified => "O",
    };
    let profile = json!({ "sex": sex, "age": person.age_years, "weight_kg": person.weight_kg });
    oura_summary::write_profile(db, &profile)
        .map(|_| ())
        .map_err(|e| e.to_string())
}

/// The full dashboard summary (oura-summary's `build_summary`) computed from the DB.
/// `tz_offset_hours` is hours from UTC and may be fractional (e.g. 5.5).
///
/// Sleep stages (`nights[].stages*`) ARE present: they come from the ring's own
/// hypnogram, or else from our estimate (`staging.rs`), with no ML model. Only the panels
/// that need a torch model are null: the cardiovascular-age model and activity-session
/// classification. The field map is in docs/data-model.md.
///
/// `activity_daily` is upstream's estimate with our corrections (`activity.rs`). When those can't
/// read the data, the whole answer is an error on purpose: better than steps we know are wrong.
///
/// `person` is who the calories are for. The answer's `profile` says whose details were really
/// used, so a failed write below can't pass someone else's calories off as theirs. The file is
/// removed again right after the query, so the details don't stay behind.
#[uniffi::export]
pub fn summary_json(db_path: String, tz_offset_hours: f64, person: Option<Person>) -> String {
    let db = std::path::Path::new(&db_path);
    let _ = use_person(db, person.as_ref());
    let summary =
        crate::staging::summary_with_stages(db, tz_offset_hours).and_then(|mut summary| {
            crate::activity::correct_daily_totals(db, tz_offset_hours, &mut summary)?;
            Ok(summary)
        });
    let _ = use_person(db, None);
    match summary {
        Ok(v) => v.to_string(),
        Err(e) => json!({ "error": e }).to_string(),
    }
}

/// Hourly heart-rate bars, one per local-clock hour (fields: docs/data-model.md), plus the
/// newest quality-gated reading as `latest`. `days` caps the window (0 = all).
#[uniffi::export]
pub fn hourly_hr_json(db_path: String, tz_offset_hours: f64, days: u32) -> String {
    match oura_summary::hourly_hr::hourly_hr(std::path::Path::new(&db_path), tz_offset_hours, days)
    {
        Ok(v) => v.to_string(),
        Err(e) => json!({ "error": e.to_string() }).to_string(),
    }
}

/// How often the ring sent each value of its asleep signal, for Diagnostics (fields:
/// docs/data-model.md). It reads every such event, so it isn't part of [`summary_json`].
#[uniffi::export]
pub fn asleep_signal_json(db_path: String) -> String {
    match crate::staging::asleep_signal(std::path::Path::new(&db_path)) {
        Ok(values) => json!({ "values": values }).to_string(),
        Err(e) => json!({ "error": e.to_string() }).to_string(),
    }
}

/// Device and data-health only, with no models and no history scan: the fast path for
/// the Device/Sync screen. Returns
/// `{ serials, device, event_counts, total_events, raw_events, decoded_events }`.
#[uniffi::export]
pub fn quick_summary_json(db_path: String) -> String {
    match quick_summary(&db_path) {
        Ok(v) => v.to_string(),
        Err(e) => json!({ "error": e }).to_string(),
    }
}

fn quick_summary(db_path: &str) -> Result<serde_json::Value, String> {
    let _ = Store::migrate_if_writable(db_path);
    let store = Store::open_read_only(db_path).map_err(|e| e.to_string())?;
    let serials = store.device_serials().map_err(|e| e.to_string())?;
    let primary = serials.first().cloned().unwrap_or_default();

    let device = store.device_info().map_err(|e| e.to_string())?.map(
        |(
            serial,
            hardware_id,
            firmware,
            api_version,
            mac,
            updated_unix,
            last_sync_unix,
            cursor,
        )| {
            json!({ "serial": serial, "hardware_id": hardware_id, "firmware": firmware,
                    "api_version": api_version, "mac": mac, "updated_unix": updated_unix,
                    "last_sync_unix": last_sync_unix, "next_cursor": cursor })
        },
    );

    let event_counts: Vec<_> = store
        .event_counts(&primary)
        .map_err(|e| e.to_string())?
        .into_iter()
        .map(|(kind, n)| json!({ "kind": kind, "count": n }))
        .collect();

    let (raw_events, decoded) = store.event_totals().map_err(|e| e.to_string())?;

    Ok(json!({
        "serials": serials,
        "device": device,
        "event_counts": event_counts,
        "total_events": raw_events,
        "raw_events": raw_events,
        "decoded_events": decoded,
    }))
}

/// Every decoded event, newest first, for the raw-data browser and debug charts.
/// `name_filter` limits to one event type (empty = all); `limit` caps the rows
/// (0 = counts only). Returns `{ counts: [{name, total, decoded}], events: [...] }`.
#[uniffi::export]
pub fn events_json(db_path: String, name_filter: String, limit: u32) -> String {
    match raw_events(&db_path, &name_filter, limit) {
        Ok(v) => v.to_string(),
        Err(e) => json!({ "error": e }).to_string(),
    }
}

fn raw_events(db_path: &str, name_filter: &str, limit: u32) -> Result<serde_json::Value, String> {
    use rusqlite::OpenFlags;
    let conn = rusqlite::Connection::open_with_flags(
        db_path,
        OpenFlags::SQLITE_OPEN_READ_ONLY | OpenFlags::SQLITE_OPEN_URI,
    )
    .map_err(|e| e.to_string())?;

    let mut counts = Vec::new();
    {
        let mut stmt = conn
            .prepare(
                "SELECT name, COUNT(*), SUM(decoded_json IS NOT NULL) \
                 FROM events GROUP BY name ORDER BY COUNT(*) DESC",
            )
            .map_err(|e| e.to_string())?;
        let rows = stmt
            .query_map([], |r| {
                Ok(json!({
                    "name": r.get::<_, String>(0)?,
                    "total": r.get::<_, i64>(1)?,
                    "decoded": r.get::<_, i64>(2)?,
                }))
            })
            .map_err(|e| e.to_string())?;
        for row in rows {
            counts.push(row.map_err(|e| e.to_string())?);
        }
    }

    if limit == 0 {
        return Ok(json!({ "counts": counts, "events": [] }));
    }

    // The clock needs the WHOLE history to find boot epochs and their time anchors;
    // resolving against a filtered slice would misdate events.
    let all = clock_rows(&conn)?;
    let clock = oura_summary::ring_time::RingClock::from_events(&all);

    let filtered = !name_filter.trim().is_empty();
    let sql = if filtered {
        "SELECT name, tag, ring_timestamp, captured_unix, decoded_json, LENGTH(body) \
         FROM events WHERE name = ?1 ORDER BY captured_unix DESC, id DESC LIMIT ?2"
    } else {
        "SELECT name, tag, ring_timestamp, captured_unix, decoded_json, LENGTH(body) \
         FROM events ORDER BY captured_unix DESC, id DESC LIMIT ?2"
    };
    let mut stmt = conn.prepare(sql).map_err(|e| e.to_string())?;
    let mut events = Vec::new();
    let rows = stmt
        .query_map(rusqlite::params![name_filter.trim(), limit as i64], |r| {
            let ds: i64 = r.get(2)?;
            let captured: i64 = r.get(3)?;
            let decoded: Option<String> = r.get(4)?;
            Ok(json!({
                "name": r.get::<_, String>(0)?,
                "tag": r.get::<_, i64>(1)?,
                "ring_timestamp": ds,
                "captured_unix": captured,
                "unix_s": clock.unix_s(ds, captured),
                "body_len": r.get::<_, i64>(5)?,
                "decoded": decoded
                    .and_then(|d| serde_json::from_str::<serde_json::Value>(&d).ok()),
            }))
        })
        .map_err(|e| e.to_string())?;
    for row in rows {
        events.push(row.map_err(|e| e.to_string())?);
    }

    Ok(json!({ "counts": counts, "events": events }))
}

/// `Store::decoded_events` order and shape, with JSON only for the time anchors
/// (`0x42` time_sync, `0x85` RTC beacon), plus raw `0x41` ring_start rows.
pub(crate) fn clock_rows(
    conn: &rusqlite::Connection,
) -> Result<Vec<(i64, u8, String, i64)>, String> {
    let relation = oura_store::storage::clock_events_relation(conn);
    let sql = format!(
        "SELECT ring_timestamp, tag, \
                CASE WHEN tag IN (66, 133) THEN COALESCE(decoded_json, '') ELSE '' END, captured_unix \
         FROM {relation} \
         WHERE decoded_json IS NOT NULL OR (tag = 65 AND LENGTH(body) >= 14) \
         ORDER BY captured_unix, id"
    );
    let mut stmt = conn.prepare(&sql).map_err(|e| e.to_string())?;
    let rows = stmt
        .query_map([], |r| {
            Ok((
                r.get::<_, i64>(0)?,
                r.get::<_, i64>(1)? as u8,
                r.get::<_, String>(2)?,
                r.get::<_, i64>(3)?,
            ))
        })
        .map_err(|e| e.to_string())?
        .collect::<Result<Vec<_>, _>>()
        .map_err(|e| e.to_string())?;
    Ok(rows)
}

/// Write a clean single-file copy of the DB to `dest_path` (`VACUUM INTO`, which folds
/// in the WAL). Returns the size in bytes. The auth key is never in the database.
#[uniffi::export]
pub fn backup_database(db_path: String, dest_path: String) -> Result<u64, SyncError> {
    let _ = std::fs::remove_file(&dest_path); // VACUUM INTO refuses an existing target
    let conn = rusqlite::Connection::open_with_flags(
        &db_path,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY | rusqlite::OpenFlags::SQLITE_OPEN_URI,
    )
    .map_err(|e| SyncError::Failed(format!("opening the database: {e}")))?;
    conn.execute("VACUUM INTO ?1", [&dest_path])
        .map_err(|e| SyncError::Failed(format!("writing the backup: {e}")))?;
    std::fs::metadata(&dest_path)
        .map(|m| m.len())
        .map_err(|e| SyncError::Failed(format!("backup written but unreadable: {e}")))
}

/// SQLite `quick_check` on the DB; returns "ok" when healthy.
#[uniffi::export]
pub fn database_integrity(db_path: String) -> Result<String, SyncError> {
    Store::open_read_only(db_path)
        .and_then(|s| s.integrity_check())
        .map_err(|e| storage_failure("quick_check", e, 0))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_db(tag: &str) -> std::path::PathBuf {
        let dir = std::env::temp_dir().join(format!("ring-bridge-{tag}-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let db = dir.join("ring.db");
        let _ = std::fs::remove_file(&db);
        db
    }

    #[test]
    fn missing_database_reports_an_error_object() {
        let out = events_json("/nonexistent/ring.db".into(), String::new(), 10);
        let v: serde_json::Value = serde_json::from_str(&out).unwrap();
        assert!(v.get("error").is_some(), "{out}");
    }

    #[test]
    fn empty_database_yields_empty_lists() {
        let db = temp_db("empty");
        drop(Store::open(db.to_str().unwrap()).unwrap()); // creates the schema
        let out = events_json(db.to_str().unwrap().into(), String::new(), 10);
        let v: serde_json::Value = serde_json::from_str(&out).unwrap();
        assert_eq!(v["counts"].as_array().unwrap().len(), 0, "{out}");
        assert_eq!(v["events"].as_array().unwrap().len(), 0, "{out}");
    }

    #[test]
    fn summary_of_an_empty_database_is_json() {
        let db = temp_db("summary");
        drop(Store::open(db.to_str().unwrap()).unwrap());
        let out = summary_json(db.to_str().unwrap().into(), 0.0, None);
        assert!(
            serde_json::from_str::<serde_json::Value>(&out).is_ok(),
            "{out}"
        );
    }

    #[test]
    fn the_calories_are_for_the_given_person_and_no_details_stay_behind() {
        let db = temp_db("person");
        let store = Store::open(db.to_str().unwrap()).unwrap();
        let event = oura_protocol::events::RingEvent {
            tag: 0x42,
            name: "time_sync",
            timestamp: 1_000,
            body: vec![0],
            decoded: Some(json!({ "unix_time": 1_766_000_000 })),
        };
        assert!(store.insert_event("SYNTHETIC", &event).unwrap());
        drop(store);
        let profile_of = |person: Option<Person>| {
            let out = summary_json(db.to_str().unwrap().into(), 0.0, person);
            assert!(!oura_summary::profile_path(&db).exists());
            serde_json::from_str::<serde_json::Value>(&out).unwrap()["profile"].clone()
        };

        for (sex, code) in [
            (Sex::Female, "F"),
            (Sex::Male, "M"),
            (Sex::Unspecified, "O"),
        ] {
            let used = profile_of(Some(Person {
                sex,
                age_years: 41.0,
                weight_kg: 62.5,
            }));
            assert_eq!(
                (&used["sex"], &used["age"], &used["weight_kg"]),
                (&json!(code), &json!(41.0), &json!(62.5))
            );
        }
        // Left behind by a process that was killed during a query.
        std::fs::write(
            oura_summary::profile_path(&db),
            r#"{"sex":"F","weight_kg":62.5}"#,
        )
        .unwrap();
        let default = profile_of(None);
        assert_eq!(
            (&default["sex"], &default["age"], &default["weight_kg"]),
            (&json!("M"), &json!(30.0), &json!(75.0))
        );
    }

    #[test]
    fn a_failed_summary_leaves_no_details_behind() {
        let db = temp_db("person-error");
        let out = summary_json(
            db.to_str().unwrap().into(),
            0.0,
            Some(Person {
                sex: Sex::Male,
                age_years: 41.0,
                weight_kg: 62.5,
            }),
        );
        assert!(out.contains("error"), "{out}");
        assert!(!oura_summary::profile_path(&db).exists());
    }

    #[test]
    fn backup_round_trips_through_vacuum_into() {
        let src = temp_db("backup");
        let dst = src.with_file_name("backup.db");
        let _ = std::fs::remove_file(&dst);
        drop(Store::open(src.to_str().unwrap()).unwrap());

        let bytes = backup_database(src.to_str().unwrap().into(), dst.to_str().unwrap().into())
            .expect("backup");
        assert!(bytes > 0);
        assert!(database_integrity(dst.to_str().unwrap().into())
            .expect("integrity")
            .contains("ok"));
        // Re-running overwrites rather than failing on an existing file.
        backup_database(src.to_str().unwrap().into(), dst.to_str().unwrap().into())
            .expect("second backup");
    }
}
