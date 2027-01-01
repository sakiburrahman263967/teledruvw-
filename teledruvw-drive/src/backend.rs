use crate::checksum::{sha256_file, STREAM_BUF_SIZE};
use crate::config::DriveConfig;
use anyhow::{bail, Context, Result};
use std::fs::{self, File};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::{Component, Path, PathBuf};

#[derive(Debug, Clone)]
pub struct RemoteEntry {
    pub name: String,
    pub is_dir: bool,
    pub size: u64,
    pub modified_epoch: i64,
}

pub trait StorageBackend: Send + Sync {
    fn backend_name(&self) -> &'static str;
    fn list_dir(&self, rel_path: &str) -> Result<Vec<RemoteEntry>>;
    fn stat(&self, rel_path: &str) -> Result<RemoteEntry>;
    fn read_range(&self, rel_path: &str, offset: u64, max_len: u32) -> Result<Vec<u8>>;
    fn download_to(&self, rel_path: &str, local_dest: &Path) -> Result<(String, u64)>;
    fn upload_from(&self, local_src: &Path, storage_key: &str) -> Result<(String, u64)>;
    fn delete(&self, rel_path: &str) -> Result<()>;
}

/// Prevent path traversal outside storage root for any relative path from FUSE/restore/sync.
pub fn sanitize_rel_path(rel_path: &str) -> Result<PathBuf> {
    let trimmed = rel_path.trim().trim_start_matches('/');
    let mut clean = PathBuf::new();
    for comp in Path::new(trimmed).components() {
        match comp {
            Component::Normal(part) => clean.push(part),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                bail!("Unsafe path component rejected: {}", rel_path);
            }
        }
    }
    Ok(clean)
}

/// Real local filesystem mirror backend — used for offline staging, verification,
/// and automated CI tests of FUSE, chunking, SHA-256, LRU cache, conflicts, and backups.
pub struct LocalMirrorBackend {
    root: PathBuf,
}

impl LocalMirrorBackend {
    pub fn new(root: PathBuf) -> Result<Self> {
        fs::create_dir_all(&root)?;
        Ok(Self { root })
    }

    fn resolve(&self, rel_path: &str) -> Result<PathBuf> {
        let safe = sanitize_rel_path(rel_path)?;
        Ok(self.root.join(safe))
    }
}

impl StorageBackend for LocalMirrorBackend {
    fn backend_name(&self) -> &'static str {
        "local_mirror"
    }

    fn list_dir(&self, rel_path: &str) -> Result<Vec<RemoteEntry>> {
        let dir = self.resolve(rel_path)?;
        if !dir.exists() {
            return Ok(Vec::new());
        }
        let mut out = Vec::new();
        for entry in fs::read_dir(&dir)? {
            let entry = entry?;
            let meta = entry.metadata()?;
            let modified = meta
                .modified()
                .ok()
                .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|d| d.as_secs() as i64)
                .unwrap_or(0);
            out.push(RemoteEntry {
                name: entry.file_name().to_string_lossy().to_string(),
                is_dir: meta.is_dir(),
                size: if meta.is_dir() { 4096 } else { meta.len() },
                modified_epoch: modified,
            });
        }
        out.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()));
        Ok(out)
    }

    fn stat(&self, rel_path: &str) -> Result<RemoteEntry> {
        let path = self.resolve(rel_path)?;
        let meta = fs::metadata(&path)
            .with_context(|| format!("Not found in backend: {}", rel_path))?;
        let modified = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0);
        Ok(RemoteEntry {
            name: path
                .file_name()
                .map(|s| s.to_string_lossy().to_string())
                .unwrap_or_else(|| "/".to_string()),
            is_dir: meta.is_dir(),
            size: if meta.is_dir() { 4096 } else { meta.len() },
            modified_epoch: modified,
        })
    }

    fn read_range(&self, rel_path: &str, offset: u64, max_len: u32) -> Result<Vec<u8>> {
        let path = self.resolve(rel_path)?;
        let mut f = File::open(&path)?;
        f.seek(SeekFrom::Start(offset))?;
        let mut buf = vec![0u8; max_len as usize];
        let n = f.read(&mut buf)?;
        buf.truncate(n);
        Ok(buf)
    }

    fn download_to(&self, rel_path: &str, local_dest: &Path) -> Result<(String, u64)> {
        let src = self.resolve(rel_path)?;
        if let Some(parent) = local_dest.parent() {
            fs::create_dir_all(parent)?;
        }
        let tmp = PathBuf::from(format!("{}.part", local_dest.display()));
        stream_copy(&src, &tmp)?;
        let digest = sha256_file(&tmp)?;
        fs::rename(&tmp, local_dest)?;
        Ok(digest)
    }

    fn upload_from(&self, local_src: &Path, storage_key: &str) -> Result<(String, u64)> {
        let dst = self.resolve(storage_key)?;
        if let Some(parent) = dst.parent() {
            fs::create_dir_all(parent)?;
        }
        let tmp = PathBuf::from(format!("{}.uploading", dst.display()));
        stream_copy(local_src, &tmp)?;
        let (src_hash, src_size) = sha256_file(local_src)?;
        let (dst_hash, dst_size) = sha256_file(&tmp)?;
        if src_hash != dst_hash || src_size != dst_size {
            let _ = fs::remove_file(&tmp);
            bail!("Upload checksum verification failed for {}", storage_key);
        }
        fs::rename(&tmp, &dst)?;
        Ok((dst_hash, dst_size))
    }

    fn delete(&self, rel_path: &str) -> Result<()> {
        let path = self.resolve(rel_path)?;
        if path.is_dir() {
            fs::remove_dir_all(&path)?;
        } else if path.exists() {
            fs::remove_file(&path)?;
        }
        Ok(())
    }
}

/// Telegram backend placeholder that refuses to fake success until the user supplies
/// their own Telegram API credentials and compiles the MTProto transport feature.
pub struct TelegramBackendStub {
    api_id_env: String,
    api_hash_env: String,
}

impl TelegramBackendStub {
    pub fn from_config(cfg: &DriveConfig) -> Result<Self> {
        let api_id = std::env::var(&cfg.telegram_api_id_env).unwrap_or_default();
        let api_hash = std::env::var(&cfg.telegram_api_hash_env).unwrap_or_default();
        if api_id.trim().is_empty() || api_hash.trim().is_empty() {
            bail!(
                "Telegram backend requires your own credentials in env vars {} and {}. No keys are bundled in code.",
                cfg.telegram_api_id_env,
                cfg.telegram_api_hash_env
            );
        }
        Ok(Self {
            api_id_env: cfg.telegram_api_id_env.clone(),
            api_hash_env: cfg.telegram_api_hash_env.clone(),
        })
    }

    fn not_enabled_err(&self) -> anyhow::Error {
        anyhow::anyhow!(
            "Direct Rust MTProto Telegram transport is not compiled into this binary yet (env vars {} / {} detected). Use backend = \"local_mirror\" for local drive/backup testing or use the Teledruvw Web/Android app for live Telegram cloud backup & versioned restore.",
            self.api_id_env,
            self.api_hash_env
        )
    }
}

impl StorageBackend for TelegramBackendStub {
    fn backend_name(&self) -> &'static str {
        "telegram"
    }
    fn list_dir(&self, _rel_path: &str) -> Result<Vec<RemoteEntry>> {
        Err(self.not_enabled_err())
    }
    fn stat(&self, _rel_path: &str) -> Result<RemoteEntry> {
        Err(self.not_enabled_err())
    }
    fn read_range(&self, _rel_path: &str, _offset: u64, _max_len: u32) -> Result<Vec<u8>> {
        Err(self.not_enabled_err())
    }
    fn download_to(&self, _rel_path: &str, _local_dest: &Path) -> Result<(String, u64)> {
        Err(self.not_enabled_err())
    }
    fn upload_from(&self, _local_src: &Path, _storage_key: &str) -> Result<(String, u64)> {
        Err(self.not_enabled_err())
    }
    fn delete(&self, _rel_path: &str) -> Result<()> {
        Err(self.not_enabled_err())
    }
}

pub fn open_backend(cfg: &DriveConfig) -> Result<Box<dyn StorageBackend>> {
    match cfg.backend.as_str() {
        "local_mirror" => Ok(Box::new(LocalMirrorBackend::new(cfg.mirror_dir.clone())?)),
        "telegram" => Ok(Box::new(TelegramBackendStub::from_config(cfg)?)),
        other => bail!("Unknown backend '{}'. Expected 'local_mirror' or 'telegram'.", other),
    }
}

fn stream_copy(src: &Path, dst: &Path) -> Result<u64> {
    let mut reader = File::open(src)?;
    let mut writer = File::create(dst)?;
    let mut buf = vec![0u8; STREAM_BUF_SIZE];
    let mut total: u64 = 0;
    loop {
        let n = reader.read(&mut buf)?;
        if n == 0 {
            break;
        }
        writer.write_all(&buf[..n])?;
        total += n as u64;
    }
    writer.flush()?;
    Ok(total)
}
