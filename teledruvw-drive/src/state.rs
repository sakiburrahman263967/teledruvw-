use anyhow::Result;
use chrono::{DateTime, Utc};
use rusqlite::{params, Connection, OptionalExtension};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CachedFileRecord {
    pub remote_path: String,
    pub local_path: String,
    pub size: u64,
    pub last_access: i64,
    pub remote_sha256: Option<String>,
    pub local_sha256: Option<String>,
    pub sync_state: String, // "synced" | "syncing" | "queued" | "error" | "conflict"
    pub dirty: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VersionRecord {
    pub id: i64,
    pub remote_path: String,
    pub version_num: i64,
    pub sha256: String,
    pub size: u64,
    pub created_at: String,
    pub storage_ref: String,
    pub is_chunked: bool,
    pub manifest_json: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ConflictRecord {
    pub id: i64,
    pub remote_path: String,
    pub conflict_path: String,
    pub local_sha256: String,
    pub remote_sha256: String,
    pub detected_at: String,
    pub resolved: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackupRunRecord {
    pub id: i64,
    pub local_folder: String,
    pub remote_folder: String,
    pub started_at: String,
    pub finished_at: String,
    pub uploaded: u64,
    pub skipped: u64,
    pub failed: u64,
    pub status: String,
    pub detail: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncQueueItem {
    pub id: i64,
    pub op: String, // "upload" | "delete"
    pub remote_path: String,
    pub queued_at: String,
    pub retries: i64,
    pub last_error: Option<String>,
    pub status: String, // "queued" | "syncing" | "error"
}

pub struct StateStore {
    conn: Connection,
}

impl StateStore {
    pub fn open(db_path: &Path) -> Result<Self> {
        if let Some(parent) = db_path.parent() {
            fs::create_dir_all(parent)?;
        }
        let conn = Connection::open(db_path)?;
        conn.execute_batch(
            "
            PRAGMA journal_mode = WAL;
            PRAGMA synchronous = NORMAL;

            CREATE TABLE IF NOT EXISTS cached_files (
                remote_path TEXT PRIMARY KEY,
                local_path TEXT NOT NULL,
                size INTEGER NOT NULL DEFAULT 0,
                last_access INTEGER NOT NULL DEFAULT 0,
                remote_sha256 TEXT,
                local_sha256 TEXT,
                sync_state TEXT NOT NULL DEFAULT 'synced',
                dirty INTEGER NOT NULL DEFAULT 0
            );

            CREATE TABLE IF NOT EXISTS file_versions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                remote_path TEXT NOT NULL,
                version_num INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                size INTEGER NOT NULL,
                created_at TEXT NOT NULL,
                storage_ref TEXT NOT NULL,
                is_chunked INTEGER NOT NULL DEFAULT 0,
                manifest_json TEXT
            );
            CREATE INDEX IF NOT EXISTS idx_versions_path ON file_versions(remote_path, version_num DESC);

            CREATE TABLE IF NOT EXISTS sync_queue (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                op TEXT NOT NULL,
                remote_path TEXT NOT NULL,
                queued_at TEXT NOT NULL,
                retries INTEGER NOT NULL DEFAULT 0,
                last_error TEXT,
                status TEXT NOT NULL DEFAULT 'queued'
            );

            CREATE TABLE IF NOT EXISTS conflicts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                remote_path TEXT NOT NULL,
                conflict_path TEXT NOT NULL,
                local_sha256 TEXT NOT NULL,
                remote_sha256 TEXT NOT NULL,
                detected_at TEXT NOT NULL,
                resolved INTEGER NOT NULL DEFAULT 0
            );

            CREATE TABLE IF NOT EXISTS backup_runs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                local_folder TEXT NOT NULL,
                remote_folder TEXT NOT NULL,
                started_at TEXT NOT NULL,
                finished_at TEXT NOT NULL,
                uploaded INTEGER NOT NULL DEFAULT 0,
                skipped INTEGER NOT NULL DEFAULT 0,
                failed INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL,
                detail TEXT NOT NULL DEFAULT ''
            );
            ",
        )?;
        Ok(Self { conn })
    }

    pub fn upsert_cache_entry(&self, entry: &CachedFileRecord) -> Result<()> {
        self.conn.execute(
            "INSERT INTO cached_files (remote_path, local_path, size, last_access, remote_sha256, local_sha256, sync_state, dirty)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
             ON CONFLICT(remote_path) DO UPDATE SET
               local_path=excluded.local_path,
               size=excluded.size,
               last_access=excluded.last_access,
               remote_sha256=excluded.remote_sha256,
               local_sha256=excluded.local_sha256,
               sync_state=excluded.sync_state,
               dirty=excluded.dirty",
            params![
                entry.remote_path,
                entry.local_path,
                entry.size as i64,
                entry.last_access,
                entry.remote_sha256,
                entry.local_sha256,
                entry.sync_state,
                if entry.dirty { 1 } else { 0 }
            ],
        )?;
        Ok(())
    }

    pub fn get_cache_entry(&self, remote_path: &str) -> Result<Option<CachedFileRecord>> {
        let row = self
            .conn
            .query_row(
                "SELECT remote_path, local_path, size, last_access, remote_sha256, local_sha256, sync_state, dirty
                 FROM cached_files WHERE remote_path = ?1",
                params![remote_path],
                |r| {
                    Ok(CachedFileRecord {
                        remote_path: r.get(0)?,
                        local_path: r.get(1)?,
                        size: r.get::<_, i64>(2)?.max(0) as u64,
                        last_access: r.get(3)?,
                        remote_sha256: r.get(4)?,
                        local_sha256: r.get(5)?,
                        sync_state: r.get(6)?,
                        dirty: r.get::<_, i64>(7)? != 0,
                    })
                },
            )
            .optional()?;
        Ok(row)
    }

    pub fn touch_cache(&self, remote_path: &str) -> Result<()> {
        let now = Utc::now().timestamp();
        self.conn.execute(
            "UPDATE cached_files SET last_access = ?1 WHERE remote_path = ?2",
            params![now, remote_path],
        )?;
        Ok(())
    }

    pub fn total_cache_bytes(&self) -> Result<u64> {
        let total: i64 = self
            .conn
            .query_row("SELECT COALESCE(SUM(size), 0) FROM cached_files", [], |r| r.get(0))?;
        Ok(total.max(0) as u64)
    }

    /// Evict least-recently-used CLEAN cached files until total cached bytes <= `limit_bytes`.
    /// Dirty (offline unsynced) files are NEVER evicted so user edits are never lost.
    pub fn prune_lru_cache(&self, limit_bytes: u64) -> Result<u64> {
        let mut total = self.total_cache_bytes()?;
        if total <= limit_bytes {
            return Ok(0);
        }

        let mut stmt = self.conn.prepare(
            "SELECT remote_path, local_path, size
             FROM cached_files
             WHERE dirty = 0
             ORDER BY last_access ASC",
        )?;
        let candidates: Vec<(String, String, u64)> = stmt
            .query_map([], |r| {
                Ok((
                    r.get::<_, String>(0)?,
                    r.get::<_, String>(1)?,
                    r.get::<_, i64>(2)?.max(0) as u64,
                ))
            })?
            .collect::<std::result::Result<Vec<_>, _>>()?;
        drop(stmt);

        let mut evicted_bytes: u64 = 0;
        for (remote_path, local_path, size) in candidates {
            if total <= limit_bytes {
                break;
            }
            let p = PathBuf::from(&local_path);
            if p.exists() {
                let _ = fs::remove_file(&p);
            }
            self.conn.execute(
                "DELETE FROM cached_files WHERE remote_path = ?1",
                params![remote_path],
            )?;
            total = total.saturating_sub(size);
            evicted_bytes += size;
        }
        Ok(evicted_bytes)
    }

    pub fn latest_version(&self, remote_path: &str) -> Result<Option<VersionRecord>> {
        let row = self
            .conn
            .query_row(
                "SELECT id, remote_path, version_num, sha256, size, created_at, storage_ref, is_chunked, manifest_json
                 FROM file_versions
                 WHERE remote_path = ?1
                 ORDER BY version_num DESC
                 LIMIT 1",
                params![remote_path],
                map_version_row,
            )
            .optional()?;
        Ok(row)
    }

    pub fn list_versions(&self, remote_path: &str) -> Result<Vec<VersionRecord>> {
        let mut stmt = self.conn.prepare(
            "SELECT id, remote_path, version_num, sha256, size, created_at, storage_ref, is_chunked, manifest_json
             FROM file_versions
             WHERE remote_path = ?1
             ORDER BY version_num DESC",
        )?;
        let rows = stmt
            .query_map(params![remote_path], map_version_row)?
            .collect::<std::result::Result<Vec<_>, _>>()?;
        Ok(rows)
    }

    /// Record a new file version and trim older metadata beyond `max_versions` (always >= 5).
    /// Returns any pruned `storage_ref` paths so callers may clean obsolete blobs safely.
    pub fn record_version(
        &self,
        remote_path: &str,
        sha256: &str,
        size: u64,
        storage_ref: &str,
        is_chunked: bool,
        manifest_json: Option<&str>,
        max_versions: usize,
    ) -> Result<(VersionRecord, Vec<String>)> {
        let keep = max_versions.max(5);
        let next_num: i64 = self.conn.query_row(
            "SELECT COALESCE(MAX(version_num), 0) + 1 FROM file_versions WHERE remote_path = ?1",
            params![remote_path],
            |r| r.get(0),
        )?;
        let created_at = Utc::now().to_rfc3339();
        self.conn.execute(
            "INSERT INTO file_versions (remote_path, version_num, sha256, size, created_at, storage_ref, is_chunked, manifest_json)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)",
            params![
                remote_path,
                next_num,
                sha256,
                size as i64,
                created_at,
                storage_ref,
                if is_chunked { 1 } else { 0 },
                manifest_json
            ],
        )?;
        let id = self.conn.last_insert_rowid();

        let all = self.list_versions(remote_path)?;
        let mut pruned_refs = Vec::new();
        if all.len() > keep {
            for old in &all[keep..] {
                self.conn
                    .execute("DELETE FROM file_versions WHERE id = ?1", params![old.id])?;
                pruned_refs.push(old.storage_ref.clone());
            }
        }

        Ok((
            VersionRecord {
                id,
                remote_path: remote_path.to_string(),
                version_num: next_num,
                sha256: sha256.to_string(),
                size,
                created_at,
                storage_ref: storage_ref.to_string(),
                is_chunked,
                manifest_json: manifest_json.map(|s| s.to_string()),
            },
            pruned_refs,
        ))
    }

    pub fn enqueue_sync(&self, op: &str, remote_path: &str) -> Result<i64> {
        let existing: Option<i64> = self
            .conn
            .query_row(
                "SELECT id FROM sync_queue WHERE remote_path = ?1 AND op = ?2 AND status = 'queued' LIMIT 1",
                params![remote_path, op],
                |r| r.get(0),
            )
            .optional()?;
        if let Some(id) = existing {
            return Ok(id);
        }
        let now = Utc::now().to_rfc3339();
        self.conn.execute(
            "INSERT INTO sync_queue (op, remote_path, queued_at, status) VALUES (?1, ?2, ?3, 'queued')",
            params![op, remote_path, now],
        )?;
        Ok(self.conn.last_insert_rowid())
    }

    pub fn list_pending_sync(&self) -> Result<Vec<SyncQueueItem>> {
        let mut stmt = self.conn.prepare(
            "SELECT id, op, remote_path, queued_at, retries, last_error, status
             FROM sync_queue
             WHERE status IN ('queued', 'error')
             ORDER BY id ASC",
        )?;
        let rows = stmt
            .query_map([], |r| {
                Ok(SyncQueueItem {
                    id: r.get(0)?,
                    op: r.get(1)?,
                    remote_path: r.get(2)?,
                    queued_at: r.get(3)?,
                    retries: r.get(4)?,
                    last_error: r.get(5)?,
                    status: r.get(6)?,
                })
            })?
            .collect::<std::result::Result<Vec<_>, _>>()?;
        Ok(rows)
    }

    pub fn mark_sync_done(&self, queue_id: i64) -> Result<()> {
        self.conn
            .execute("DELETE FROM sync_queue WHERE id = ?1", params![queue_id])?;
        Ok(())
    }

    pub fn mark_sync_error(&self, queue_id: i64, error: &str) -> Result<()> {
        self.conn.execute(
            "UPDATE sync_queue SET status = 'error', retries = retries + 1, last_error = ?1 WHERE id = ?2",
            params![error, queue_id],
        )?;
        Ok(())
    }

    pub fn record_conflict(
        &self,
        remote_path: &str,
        conflict_path: &str,
        local_sha256: &str,
        remote_sha256: &str,
    ) -> Result<i64> {
        let now = Utc::now().to_rfc3339();
        self.conn.execute(
            "INSERT INTO conflicts (remote_path, conflict_path, local_sha256, remote_sha256, detected_at)
             VALUES (?1, ?2, ?3, ?4, ?5)",
            params![remote_path, conflict_path, local_sha256, remote_sha256, now],
        )?;
        Ok(self.conn.last_insert_rowid())
    }

    pub fn list_conflicts(&self) -> Result<Vec<ConflictRecord>> {
        let mut stmt = self.conn.prepare(
            "SELECT id, remote_path, conflict_path, local_sha256, remote_sha256, detected_at, resolved
             FROM conflicts ORDER BY id DESC LIMIT 50",
        )?;
        let rows = stmt
            .query_map([], |r| {
                Ok(ConflictRecord {
                    id: r.get(0)?,
                    remote_path: r.get(1)?,
                    conflict_path: r.get(2)?,
                    local_sha256: r.get(3)?,
                    remote_sha256: r.get(4)?,
                    detected_at: r.get(5)?,
                    resolved: r.get::<_, i64>(6)? != 0,
                })
            })?
            .collect::<std::result::Result<Vec<_>, _>>()?;
        Ok(rows)
    }

    pub fn record_backup_run(&self, run: &BackupRunRecord) -> Result<()> {
        self.conn.execute(
            "INSERT INTO backup_runs (local_folder, remote_folder, started_at, finished_at, uploaded, skipped, failed, status, detail)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
            params![
                run.local_folder,
                run.remote_folder,
                run.started_at,
                run.finished_at,
                run.uploaded as i64,
                run.skipped as i64,
                run.failed as i64,
                run.status,
                run.detail
            ],
        )?;
        Ok(())
    }

    pub fn last_backup_run(&self) -> Result<Option<BackupRunRecord>> {
        let row = self
            .conn
            .query_row(
                "SELECT id, local_folder, remote_folder, started_at, finished_at, uploaded, skipped, failed, status, detail
                 FROM backup_runs ORDER BY id DESC LIMIT 1",
                [],
                |r| {
                    Ok(BackupRunRecord {
                        id: r.get(0)?,
                        local_folder: r.get(1)?,
                        remote_folder: r.get(2)?,
                        started_at: r.get(3)?,
                        finished_at: r.get(4)?,
                        uploaded: r.get::<_, i64>(5)?.max(0) as u64,
                        skipped: r.get::<_, i64>(6)?.max(0) as u64,
                        failed: r.get::<_, i64>(7)?.max(0) as u64,
                        status: r.get(8)?,
                        detail: r.get(9)?,
                    })
                },
            )
            .optional()?;
        Ok(row)
    }
}

fn map_version_row(r: &rusqlite::Row<'_>) -> rusqlite::Result<VersionRecord> {
    Ok(VersionRecord {
        id: r.get(0)?,
        remote_path: r.get(1)?,
        version_num: r.get(2)?,
        sha256: r.get(3)?,
        size: r.get::<_, i64>(4)?.max(0) as u64,
        created_at: r.get(5)?,
        storage_ref: r.get(6)?,
        is_chunked: r.get::<_, i64>(7)? != 0,
        manifest_json: r.get(8)?,
    })
}

/// Generates a non-destructive conflict filename:
/// `notes/report.md` -> `notes/report.conflict-20261231-223000.md`
pub fn conflict_copy_path(remote_path: &str, when: DateTime<Utc>) -> String {
    let stamp = when.format("%Y%m%d-%H%M%S").to_string();
    let p = Path::new(remote_path);
    let parent = p.parent().and_then(|d| {
        let s = d.to_string_lossy();
        if s.is_empty() {
            None
        } else {
            Some(s.to_string())
        }
    });
    let stem = p.file_stem().map(|s| s.to_string_lossy().to_string()).unwrap_or_else(|| "file".to_string());
    let ext = p.extension().map(|s| s.to_string_lossy().to_string());
    let renamed = match ext {
        Some(e) if !e.is_empty() => format!("{}.conflict-{}.{}", stem, stamp, e),
        _ => format!("{}.conflict-{}", stem, stamp),
    };
    match parent {
        Some(dir) => format!("{}/{}", dir.trim_end_matches('/'), renamed),
        None => renamed,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lru_evicts_clean_oldest_and_protects_dirty_files() {
        let dir = std::env::temp_dir().join(format!("td_state_{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let db = StateStore::open(&dir.join("state.db")).unwrap();

        let f1 = dir.join("old_clean.bin");
        let f2 = dir.join("dirty_offline.bin");
        let f3 = dir.join("new_clean.bin");
        fs::write(&f1, vec![1u8; 60]).unwrap();
        fs::write(&f2, vec![2u8; 60]).unwrap();
        fs::write(&f3, vec![3u8; 60]).unwrap();

        db.upsert_cache_entry(&CachedFileRecord {
            remote_path: "a.bin".into(),
            local_path: f1.to_string_lossy().into(),
            size: 60,
            last_access: 100,
            remote_sha256: Some("h1".into()),
            local_sha256: Some("h1".into()),
            sync_state: "synced".into(),
            dirty: false,
        })
        .unwrap();
        db.upsert_cache_entry(&CachedFileRecord {
            remote_path: "b.bin".into(),
            local_path: f2.to_string_lossy().into(),
            size: 60,
            last_access: 50,
            remote_sha256: Some("h2".into()),
            local_sha256: Some("h2b".into()),
            sync_state: "queued".into(),
            dirty: true,
        })
        .unwrap();
        db.upsert_cache_entry(&CachedFileRecord {
            remote_path: "c.bin".into(),
            local_path: f3.to_string_lossy().into(),
            size: 60,
            last_access: 200,
            remote_sha256: Some("h3".into()),
            local_sha256: Some("h3".into()),
            sync_state: "synced".into(),
            dirty: false,
        })
        .unwrap();

        let evicted = db.prune_lru_cache(120).unwrap();
        assert_eq!(evicted, 60);
        assert!(!f1.exists(), "oldest clean file should be evicted");
        assert!(f2.exists(), "dirty offline edit must NEVER be evicted");
        assert!(f3.exists(), "newest clean file stays cached");

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn conflict_rename_preserves_extension_and_timestamp() {
        let dt = DateTime::parse_from_rfc3339("2026-12-31T22:30:05Z")
            .unwrap()
            .with_timezone(&Utc);
        assert_eq!(
            conflict_copy_path("docs/notes.txt", dt),
            "docs/notes.conflict-20261231-223005.txt"
        );
        assert_eq!(
            conflict_copy_path("README", dt),
            "README.conflict-20261231-223005"
        );
    }

    #[test]
    fn version_history_keeps_at_least_five_versions() {
        let dir = std::env::temp_dir().join(format!("td_ver_{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let db = StateStore::open(&dir.join("state.db")).unwrap();

        for i in 1..=7 {
            let _ = db
                .record_version(
                    "docs/a.txt",
                    &format!("hash{i}"),
                    10 * i,
                    &format!("ref{i}"),
                    false,
                    None,
                    3, // even if caller asks for <5, store enforces min 5
                )
                .unwrap();
        }
        let versions = db.list_versions("docs/a.txt").unwrap();
        assert_eq!(versions.len(), 5);
        assert_eq!(versions[0].version_num, 7);
        assert_eq!(versions[4].version_num, 3);
        let _ = fs::remove_dir_all(&dir);
    }
}
