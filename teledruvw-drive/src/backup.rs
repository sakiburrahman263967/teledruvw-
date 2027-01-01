use crate::backend::{sanitize_rel_path, StorageBackend};
use crate::checksum::sha256_file;
use crate::chunker::{join_chunks_verified, split_file_into_chunks, ChunkManifest};
use crate::config::DriveConfig;
use crate::state::{conflict_copy_path, BackupRunRecord, StateStore, VersionRecord};
use anyhow::{bail, Context, Result};
use chrono::Utc;
use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone)]
pub struct BackupSummary {
    pub uploaded: u64,
    pub skipped: u64,
    pub failed: u64,
    pub errors: Vec<String>,
}

fn should_skip_hidden(name: &str) -> bool {
    name.starts_with('.') || name == "Thumbs.db" || name == "desktop.ini"
}

fn collect_files(root: &Path, current: &Path, skip_hidden: bool, out: &mut Vec<(PathBuf, String)>) -> Result<()> {
    for entry in fs::read_dir(current)? {
        let entry = entry?;
        let name = entry.file_name().to_string_lossy().to_string();
        if skip_hidden && should_skip_hidden(&name) {
            continue;
        }
        let path = entry.path();
        let meta = entry.metadata()?;
        if meta.is_dir() {
            collect_files(root, &path, skip_hidden, out)?;
        } else if meta.is_file() {
            let rel = path
                .strip_prefix(root)
                .unwrap_or(&path)
                .to_string_lossy()
                .replace('\\', "/");
            out.push((path, rel));
        }
    }
    Ok(())
}

/// Incremental backup engine:
/// - Skips unchanged files (SHA-256 match against latest version)
/// - Chunks files larger than `cfg.chunk_size_bytes` transparently with resume support
/// - Verifies checksum after upload (retries up to 3 times on transient corruption)
/// - Retains at least the last 5 versions per file
pub fn run_incremental_backup(
    cfg: &DriveConfig,
    store: &StateStore,
    backend: &dyn StorageBackend,
    local_folder: &Path,
    remote_folder: &str,
    skip_hidden: bool,
) -> Result<BackupSummary> {
    if !local_folder.exists() || !local_folder.is_dir() {
        bail!("Backup folder does not exist: {}", local_folder.display());
    }
    let started_at = Utc::now().to_rfc3339();
    let mut files = Vec::new();
    collect_files(local_folder, local_folder, skip_hidden, &mut files)?;

    let clean_remote_root = remote_folder.trim_matches('/').to_string();
    let mut uploaded: u64 = 0;
    let mut skipped: u64 = 0;
    let mut failed: u64 = 0;
    let mut errors = Vec::new();

    for (abs_path, rel_path) in files {
        let logical_remote = if clean_remote_root.is_empty() {
            rel_path.clone()
        } else {
            format!("{}/{}", clean_remote_root, rel_path)
        };

        let result = backup_single_file(cfg, store, backend, &abs_path, &logical_remote);
        match result {
            Ok(true) => uploaded += 1,
            Ok(false) => skipped += 1,
            Err(err) => {
                failed += 1;
                errors.push(format!("{}: {}", rel_path, err));
            }
        }
    }

    let finished_at = Utc::now().to_rfc3339();
    let status = if failed == 0 { "ok" } else if uploaded > 0 { "partial" } else { "error" };
    let detail = if errors.is_empty() {
        String::new()
    } else {
        errors.join(" | ")
    };

    let _ = store.record_backup_run(&BackupRunRecord {
        id: 0,
        local_folder: local_folder.to_string_lossy().to_string(),
        remote_folder: clean_remote_root,
        started_at,
        finished_at,
        uploaded,
        skipped,
        failed,
        status: status.to_string(),
        detail,
    });

    Ok(BackupSummary {
        uploaded,
        skipped,
        failed,
        errors,
    })
}

fn backup_single_file(
    cfg: &DriveConfig,
    store: &StateStore,
    backend: &dyn StorageBackend,
    abs_path: &Path,
    logical_remote: &str,
) -> Result<bool> {
    let (local_hash, local_size) = sha256_file(abs_path)?;
    let latest_opt = store.latest_version(logical_remote)?;
    if let Some(latest) = &latest_opt {
        if latest.sha256 == local_hash && latest.size == local_size {
            return Ok(false); // Unchanged — skip upload
        }
    }

    let next_ver = latest_opt.map(|v| v.version_num + 1).unwrap_or(1);
    let version_stamp = format!("v{}_{}", next_ver, Utc::now().format("%Y%m%d-%H%M%S-%9f"));
    let needs_chunking = local_size > cfg.chunk_size_bytes;

    if needs_chunking {
        let staging_dir = cfg
            .cache_dir
            .join("chunk_staging")
            .join(&version_stamp);
        let manifest = split_file_into_chunks(abs_path, &staging_dir, cfg.chunk_size_bytes)?;
        let remote_chunk_prefix = format!(".versions/{}/{}", logical_remote, version_stamp);

        for chunk in &manifest.chunks {
            let chunk_local = staging_dir.join(&chunk.file_name);
            let chunk_key = format!("{}/{}", remote_chunk_prefix, chunk.file_name);
            upload_with_retry(backend, &chunk_local, &chunk_key, &chunk.sha256, 3)?;
        }

        let manifest_json = serde_json::to_string(&manifest)?;
        let _ = store.record_version(
            logical_remote,
            &local_hash,
            local_size,
            &remote_chunk_prefix,
            true,
            Some(&manifest_json),
            cfg.max_versions,
        )?;
        let _ = fs::remove_dir_all(&staging_dir);
    } else {
        let storage_key = format!(".versions/{}/{}", logical_remote, version_stamp);
        upload_with_retry(backend, abs_path, &storage_key, &local_hash, 3)?;
        let _ = store.record_version(
            logical_remote,
            &local_hash,
            local_size,
            &storage_key,
            false,
            None,
            cfg.max_versions,
        )?;
    }

    Ok(true)
}

fn upload_with_retry(
    backend: &dyn StorageBackend,
    local_src: &Path,
    storage_key: &str,
    expected_sha256: &str,
    max_attempts: usize,
) -> Result<()> {
    let mut last_err = None;
    for _ in 0..max_attempts {
        match backend.upload_from(local_src, storage_key) {
            Ok((uploaded_hash, _)) if uploaded_hash == expected_sha256 => return Ok(()),
            Ok((uploaded_hash, _)) => {
                last_err = Some(anyhow::anyhow!(
                    "Checksum mismatch after upload (expected {}, got {})",
                    expected_sha256,
                    uploaded_hash
                ));
            }
            Err(err) => last_err = Some(err),
        }
    }
    Err(last_err.unwrap_or_else(|| anyhow::anyhow!("Upload failed after retries")))
}

/// Restore a specific file (latest or chosen `version_num`) into `dest_path` with full SHA-256 verification.
/// Never silently overwrites an existing file whose contents differ — keeps a timestamped conflict copy instead!
pub fn restore_file_version(
    cfg: &DriveConfig,
    store: &StateStore,
    backend: &dyn StorageBackend,
    remote_path: &str,
    version_num: Option<i64>,
    dest_path: &Path,
) -> Result<VersionRecord> {
    let _safe = sanitize_rel_path(remote_path)?;
    let versions = store.list_versions(remote_path)?;
    let target = match version_num {
        Some(n) => versions
            .into_iter()
            .find(|v| v.version_num == n)
            .with_context(|| format!("Version {} not found for {}", n, remote_path))?,
        None => versions
            .into_iter()
            .next()
            .with_context(|| format!("No backed-up versions found for {}", remote_path))?,
    };

    // Conflict safety: preserve existing file if its hash differs from the version being restored.
    if dest_path.exists() {
        if let Ok((existing_hash, _)) = sha256_file(dest_path) {
            if existing_hash != target.sha256 {
                let renamed = conflict_copy_path(&dest_path.to_string_lossy(), Utc::now());
                let renamed_path = PathBuf::from(&renamed);
                fs::copy(dest_path, &renamed_path)?;
                let _ = store.record_conflict(remote_path, &renamed, &existing_hash, &target.sha256);
            }
        }
    }

    if target.is_chunked {
        let json = target
            .manifest_json
            .as_deref()
            .context("Chunked version missing manifest JSON")?;
        let manifest: ChunkManifest = serde_json::from_str(json)?;
        let dl_dir = cfg
            .cache_dir
            .join("restore_tmp")
            .join(format!("v_{}", target.version_num));
        let _ = fs::remove_dir_all(&dl_dir);
        fs::create_dir_all(&dl_dir)?;
        for chunk in &manifest.chunks {
            let remote_key = format!("{}/{}", target.storage_ref, chunk.file_name);
            let local_chunk = dl_dir.join(&chunk.file_name);
            backend.download_to(&remote_key, &local_chunk)?;
        }
        join_chunks_verified(&manifest, &dl_dir, dest_path)?;
        let _ = fs::remove_dir_all(&dl_dir);
    } else {
        let (got_hash, got_size) = backend.download_to(&target.storage_ref, dest_path)?;
        if got_hash != target.sha256 || got_size != target.size {
            let _ = fs::remove_file(dest_path);
            bail!(
                "Restored file failed integrity check for {} (expected {}, got {})",
                remote_path,
                target.sha256,
                got_hash
            );
        }
    }

    Ok(target)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::backend::LocalMirrorBackend;

    #[test]
    fn incremental_backup_skips_unchanged_and_restores_old_version() {
        let base = std::env::temp_dir().join(format!("td_bk_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let src_dir = base.join("docs");
        fs::create_dir_all(&src_dir).unwrap();
        let file_a = src_dir.join("a.txt");
        let file_b = src_dir.join("b.txt");
        fs::write(&file_a, b"version-1-alpha").unwrap();
        fs::write(&file_b, b"unchanged-beta").unwrap();

        let cfg = DriveConfig {
            cache_dir: base.join("cache"),
            mirror_dir: base.join("mirror"),
            db_path: base.join("state.db"),
            mount_point: base.join("mnt"),
            chunk_size_bytes: 1024 * 1024,
            max_versions: 5,
            ..DriveConfig::default()
        };
        let store = StateStore::open(&cfg.db_path).unwrap();
        let backend = LocalMirrorBackend::new(cfg.mirror_dir.clone()).unwrap();

        // First backup uploads both files
        let run1 = run_incremental_backup(&cfg, &store, &backend, &src_dir, "laptop", true).unwrap();
        assert_eq!(run1.uploaded, 2);
        assert_eq!(run1.skipped, 0);
        assert_eq!(run1.failed, 0);

        // Modify only a.txt — second backup must upload ONLY a.txt
        fs::write(&file_a, b"version-2-alpha-edited").unwrap();
        let run2 = run_incremental_backup(&cfg, &store, &backend, &src_dir, "laptop", true).unwrap();
        assert_eq!(run2.uploaded, 1);
        assert_eq!(run2.skipped, 1);
        assert_eq!(run2.failed, 0);

        // Restore version 1 of a.txt and confirm exact original content
        let restore_v1 = base.join("restored_v1.txt");
        restore_file_version(&cfg, &store, &backend, "laptop/a.txt", Some(1), &restore_v1).unwrap();
        assert_eq!(fs::read(&restore_v1).unwrap(), b"version-1-alpha");

        // Restore latest into existing differing file preserves conflict copy
        let conflict_target = base.join("target.txt");
        fs::write(&conflict_target, b"local-divergent-copy").unwrap();
        restore_file_version(&cfg, &store, &backend, "laptop/a.txt", Some(2), &conflict_target).unwrap();
        assert_eq!(fs::read(&conflict_target).unwrap(), b"version-2-alpha-edited");
        assert_eq!(store.list_conflicts().unwrap().len(), 1);

        let _ = fs::remove_dir_all(&base);
    }
}
