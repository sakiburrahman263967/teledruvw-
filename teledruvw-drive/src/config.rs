use anyhow::{Context, Result};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};

pub const DEFAULT_CACHE_LIMIT_BYTES: u64 = 2 * 1024 * 1024 * 1024; // 2 GiB
pub const DEFAULT_CHUNK_SIZE_BYTES: u64 = 1900 * 1024 * 1024; // 1.9 GiB (under 2 GiB non-Premium Telegram limit)
pub const DEFAULT_MAX_VERSIONS: usize = 5;
pub const DEFAULT_STATUS_PORT: u16 = 47891;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackupFolderRule {
    pub local_path: PathBuf,
    pub remote_folder: String,
    #[serde(default = "default_schedule")]
    pub schedule: String, // "manual" | "hourly" | "daily" | "weekly"
    #[serde(default = "default_true")]
    pub skip_hidden: bool,
}

fn default_schedule() -> String {
    "daily".to_string()
}

fn default_true() -> bool {
    true
}

fn default_mount_point() -> PathBuf {
    home_dir().join("TeledruvwDrive")
}

fn default_cache_dir() -> PathBuf {
    home_dir().join(".cache").join("teledruvw-drive")
}

fn default_db_path() -> PathBuf {
    home_dir().join(".local").join("share").join("teledruvw-drive").join("state.db")
}

fn default_mirror_dir() -> PathBuf {
    home_dir().join(".local").join("share").join("teledruvw-drive").join("remote-mirror")
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DriveConfig {
    #[serde(default = "default_mount_point")]
    pub mount_point: PathBuf,
    #[serde(default = "default_cache_dir")]
    pub cache_dir: PathBuf,
    #[serde(default = "default_db_path")]
    pub db_path: PathBuf,
    /// Optional local staging/mirror root used when backend = "local_mirror" or for automated tests.
    #[serde(default = "default_mirror_dir")]
    pub mirror_dir: PathBuf,
    /// "local_mirror" | "telegram"
    #[serde(default = "default_backend")]
    pub backend: String,
    /// Max LRU cache disk size in bytes (default: 2 GiB).
    #[serde(default = "default_cache_limit")]
    pub cache_limit_bytes: u64,
    /// Chunk size in bytes for files exceeding Telegram's per-file limit.
    #[serde(default = "default_chunk_size")]
    pub chunk_size_bytes: u64,
    /// Minimum number of previous versions retained per file.
    #[serde(default = "default_max_versions")]
    pub max_versions: usize,
    /// Optional login auto-start (default OFF).
    #[serde(default)]
    pub autostart: bool,
    /// Local loopback-only HTTP status server port for UI integration.
    #[serde(default = "default_status_port")]
    pub status_port: u16,
    /// Name of environment variable holding user's Telegram API ID (never store secrets in config).
    #[serde(default = "default_api_id_env")]
    pub telegram_api_id_env: String,
    /// Name of environment variable holding user's Telegram API Hash (never store secrets in config).
    #[serde(default = "default_api_hash_env")]
    pub telegram_api_hash_env: String,
    /// Local path where user's Telegram session file lives (kept outside git).
    #[serde(default)]
    pub telegram_session_path: Option<PathBuf>,
    #[serde(default)]
    pub backup_folders: Vec<BackupFolderRule>,
}

fn default_backend() -> String {
    "local_mirror".to_string()
}
fn default_cache_limit() -> u64 {
    DEFAULT_CACHE_LIMIT_BYTES
}
fn default_chunk_size() -> u64 {
    DEFAULT_CHUNK_SIZE_BYTES
}
fn default_max_versions() -> usize {
    DEFAULT_MAX_VERSIONS
}
fn default_status_port() -> u16 {
    DEFAULT_STATUS_PORT
}
fn default_api_id_env() -> String {
    "TELEDRUVW_API_ID".to_string()
}
fn default_api_hash_env() -> String {
    "TELEDRUVW_API_HASH".to_string()
}

impl Default for DriveConfig {
    fn default() -> Self {
        Self {
            mount_point: default_mount_point(),
            cache_dir: default_cache_dir(),
            db_path: default_db_path(),
            mirror_dir: default_mirror_dir(),
            backend: default_backend(),
            cache_limit_bytes: DEFAULT_CACHE_LIMIT_BYTES,
            chunk_size_bytes: DEFAULT_CHUNK_SIZE_BYTES,
            max_versions: DEFAULT_MAX_VERSIONS,
            autostart: false,
            status_port: DEFAULT_STATUS_PORT,
            telegram_api_id_env: default_api_id_env(),
            telegram_api_hash_env: default_api_hash_env(),
            telegram_session_path: Some(
                home_dir()
                    .join(".config")
                    .join("teledruvw-drive")
                    .join("telegram.session"),
            ),
            backup_folders: Vec::new(),
        }
    }
}

pub fn home_dir() -> PathBuf {
    std::env::var_os("HOME")
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from("."))
}

pub fn default_config_path() -> PathBuf {
    home_dir()
        .join(".config")
        .join("teledruvw-drive")
        .join("config.toml")
}

impl DriveConfig {
    pub fn load_or_default(path: &Path) -> Result<Self> {
        if !path.exists() {
            return Ok(Self::default());
        }
        let raw = fs::read_to_string(path)
            .with_context(|| format!("Failed to read config at {}", path.display()))?;
        let mut cfg: Self = toml::from_str(&raw)
            .with_context(|| format!("Invalid TOML config at {}", path.display()))?;
        if cfg.max_versions < 5 {
            cfg.max_versions = 5;
        }
        if cfg.cache_limit_bytes < 16 * 1024 * 1024 {
            cfg.cache_limit_bytes = 16 * 1024 * 1024;
        }
        if cfg.chunk_size_bytes < 64 * 1024 {
            cfg.chunk_size_bytes = 64 * 1024;
        }
        Ok(cfg)
    }

    pub fn save(&self, path: &Path) -> Result<()> {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let rendered = toml::to_string_pretty(self)?;
        fs::write(path, rendered)?;
        Ok(())
    }

    pub fn ensure_dirs(&self) -> Result<()> {
        fs::create_dir_all(&self.mount_point)?;
        fs::create_dir_all(&self.cache_dir)?;
        if let Some(parent) = self.db_path.parent() {
            fs::create_dir_all(parent)?;
        }
        if self.backend == "local_mirror" {
            fs::create_dir_all(&self.mirror_dir)?;
        }
        Ok(())
    }
}
