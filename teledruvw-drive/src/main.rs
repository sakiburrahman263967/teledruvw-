mod backend;
mod backup;
mod checksum;
mod chunker;
mod config;
mod fuse_fs;
mod state;
mod status_server;

use anyhow::{bail, Result};
use clap::{Parser, Subcommand};
use fuser::MountOption;
use notify::{Config as NotifyConfig, RecommendedWatcher, RecursiveMode, Watcher};
use std::path::PathBuf;
use std::process::Command;
use std::sync::{mpsc, Arc, Mutex};
use std::time::Duration;

#[derive(Parser)]
#[command(
    name = "teledruvw-drive",
    version,
    about = "Lightweight Rust FUSE drive mount, LRU cache, offline sync queue, incremental backup & chunking daemon for Teledruvw"
)]
struct Cli {
    #[arg(long, global = true, help = "Path to config.toml (default: ~/.config/teledruvw-drive/config.toml)")]
    config: Option<PathBuf>,

    #[command(subcommand)]
    command: Commands,
}

#[derive(Subcommand)]
enum Commands {
    /// Initialize default config.toml (no secrets stored; autostart defaults to false)
    InitConfig {
        #[arg(long)]
        force: bool,
    },
    /// Mount TeledruvwDrive via FUSE so it appears in the Linux file manager
    Mount,
    /// Cleanly unmount ~/TeledruvwDrive via fusermount3 / fusermount
    Unmount,
    /// Run incremental backup of a folder (SHA-256 verified, chunked if large, last 5+ versions)
    Backup {
        #[arg(long)]
        folder: PathBuf,
        #[arg(long, default_value = "laptop")]
        remote_folder: String,
        #[arg(long, help = "Keep watching the folder using inotify (zero busy polling)")]
        watch: bool,
        #[arg(long, default_value_t = true)]
        skip_hidden: bool,
    },
    /// Restore a backed-up file (latest or chosen version number) with SHA-256 verification
    Restore {
        #[arg(long)]
        remote_path: String,
        #[arg(long)]
        dest: PathBuf,
        #[arg(long)]
        version: Option<i64>,
    },
    /// List saved versions for a remote path
    Versions {
        #[arg(long)]
        remote_path: String,
    },
    /// Show sync status, cache usage, conflict count, and actual Linux VmRSS memory
    Status,
    /// Evict least-recently-used clean cached files down to cache_limit_bytes
    CachePrune,
    /// Run a local self-check of streaming SHA-256 and chunk split/join integrity
    SelfCheck {
        #[arg(long)]
        file: PathBuf,
        #[arg(long, default_value_t = 256 * 1024)]
        chunk_size: u64,
    },
}

fn main() -> Result<()> {
    let cli = Cli::parse();
    let cfg_path = cli.config.unwrap_or_else(config::default_config_path);

    match cli.command {
        Commands::InitConfig { force } => {
            if cfg_path.exists() && !force {
                println!("Config already exists at {} (use --force to overwrite)", cfg_path.display());
                return Ok(());
            }
            let cfg = config::DriveConfig::default();
            cfg.save(&cfg_path)?;
            println!("Wrote config to {}", cfg_path.display());
            println!("Note: No API keys or tokens were written. Set env vars {} and {} yourself if enabling Telegram transport.", cfg.telegram_api_id_env, cfg.telegram_api_hash_env);
        }
        Commands::Mount => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            cfg.ensure_dirs()?;
            let store = Arc::new(Mutex::new(state::StateStore::open(&cfg.db_path)?));
            let backend: Arc<dyn backend::StorageBackend> = Arc::from(backend::open_backend(&cfg)?);

            status_server::spawn_status_server(cfg.clone(), Arc::clone(&store));
            let fs = fuse_fs::TeledruvwFuseFs::new(cfg.clone(), Arc::clone(&store), backend);

            let options = vec![
                MountOption::FSName("TeledruvwDrive".to_string()),
                MountOption::AutoUnmount,
                MountOption::RW,
                MountOption::DefaultPermissions,
            ];
            println!(
                "Mounting TeledruvwDrive ({}) at {} (cache limit: {} MB, status: http://127.0.0.1:{}/status)",
                cfg.backend,
                cfg.mount_point.display(),
                cfg.cache_limit_bytes / (1024 * 1024),
                cfg.status_port
            );
            fuser::mount2(fs, &cfg.mount_point, &options)?;
        }
        Commands::Unmount => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            let target = cfg.mount_point.to_string_lossy().to_string();
            let status = Command::new("fusermount3")
                .args(["-u", &target])
                .status()
                .or_else(|_| Command::new("fusermount").args(["-u", &target]).status())?;
            if !status.success() {
                bail!("Failed to unmount {} (is it currently mounted?)", target);
            }
            println!("Unmounted {}", target);
        }
        Commands::Backup {
            folder,
            remote_folder,
            watch,
            skip_hidden,
        } => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            cfg.ensure_dirs()?;
            let store = state::StateStore::open(&cfg.db_path)?;
            let backend = backend::open_backend(&cfg)?;

            let summary = backup::run_incremental_backup(
                &cfg,
                &store,
                backend.as_ref(),
                &folder,
                &remote_folder,
                skip_hidden,
            )?;
            println!(
                "Backup complete: uploaded={}, skipped={}, failed={}",
                summary.uploaded, summary.skipped, summary.failed
            );
            for err in &summary.errors {
                eprintln!("  ERR: {}", err);
            }

            if watch {
                println!("Watching {} via inotify (Ctrl+C to stop)...", folder.display());
                let (tx, rx) = mpsc::channel();
                let mut watcher = RecommendedWatcher::new(
                    move |res| {
                        let _ = tx.send(res);
                    },
                    NotifyConfig::default(),
                )?;
                watcher.watch(&folder, RecursiveMode::Recursive)?;
                loop {
                    // Block on OS filesystem event (zero busy polling)
                    match rx.recv() {
                        Ok(Ok(_event)) => {
                            // Brief debounce so multi-write saves coalesce into one backup pass
                            std::thread::sleep(Duration::from_millis(800));
                            while rx.try_recv().is_ok() {}
                            match backup::run_incremental_backup(
                                &cfg,
                                &store,
                                backend.as_ref(),
                                &folder,
                                &remote_folder,
                                skip_hidden,
                            ) {
                                Ok(s) => println!(
                                    "Auto-backup: uploaded={}, skipped={}, failed={}",
                                    s.uploaded, s.skipped, s.failed
                                ),
                                Err(e) => eprintln!("Auto-backup error: {}", e),
                            }
                        }
                        Ok(Err(e)) => eprintln!("Watch error: {}", e),
                        Err(_) => break,
                    }
                }
            }
        }
        Commands::Restore {
            remote_path,
            dest,
            version,
        } => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            let store = state::StateStore::open(&cfg.db_path)?;
            let backend = backend::open_backend(&cfg)?;
            let restored = backup::restore_file_version(
                &cfg,
                &store,
                backend.as_ref(),
                &remote_path,
                version,
                &dest,
            )?;
            println!(
                "Restored {} (version v{}, {} bytes, sha256={}) -> {}",
                remote_path,
                restored.version_num,
                restored.size,
                restored.sha256,
                dest.display()
            );
        }
        Commands::Versions { remote_path } => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            let store = state::StateStore::open(&cfg.db_path)?;
            let list = store.list_versions(&remote_path)?;
            if list.is_empty() {
                println!("No versions recorded for {}", remote_path);
            } else {
                for v in list {
                    println!(
                        "v{} | {} | {} B | chunked={} | sha256={}",
                        v.version_num, v.created_at, v.size, v.is_chunked, v.sha256
                    );
                }
            }
        }
        Commands::Status => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            let store = state::StateStore::open(&cfg.db_path)?;
            let st = status_server::build_status(&cfg, &store, false);
            println!("{}", serde_json::to_string_pretty(&st)?);
        }
        Commands::CachePrune => {
            let cfg = config::DriveConfig::load_or_default(&cfg_path)?;
            let store = state::StateStore::open(&cfg.db_path)?;
            let freed = store.prune_lru_cache(cfg.cache_limit_bytes)?;
            println!("LRU cache prune freed {} bytes (limit: {} bytes)", freed, cfg.cache_limit_bytes);
        }
        Commands::SelfCheck { file, chunk_size } => {
            let tmp = std::env::temp_dir().join(format!("teledruvw_selfcheck_{}", std::process::id()));
            let chunks_dir = tmp.join("chunks");
            let joined = tmp.join("joined.bin");
            let (orig_hash, orig_size) = checksum::sha256_file(&file)?;
            let manifest = chunker::split_file_into_chunks(&file, &chunks_dir, chunk_size)?;
            chunker::join_chunks_verified(&manifest, &chunks_dir, &joined)?;
            let (restored_hash, restored_size) = checksum::sha256_file(&joined)?;
            let _ = std::fs::remove_dir_all(&tmp);
            println!(
                "Self-check OK: {} chunks, {} B, sha256 match={} ({})",
                manifest.chunks.len(),
                orig_size,
                orig_hash == restored_hash && orig_size == restored_size,
                restored_hash
            );
        }
    }

    Ok(())
}
