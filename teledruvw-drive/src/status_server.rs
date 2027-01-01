use crate::config::DriveConfig;
use crate::state::StateStore;
use serde::Serialize;
use std::fs;
use std::io::{Read, Write};
use std::net::TcpListener;
use std::sync::{Arc, Mutex};
use std::thread;

#[derive(Debug, Clone, Serialize)]
pub struct DaemonStatus {
    pub running: bool,
    pub backend: String,
    pub mount_point: String,
    pub sync_state: String, // "synced" | "syncing" | "queued" | "error"
    pub cache_used_bytes: u64,
    pub cache_limit_bytes: u64,
    pub queued_count: usize,
    pub conflict_count: usize,
    pub rss_memory_mb: f64,
    pub autostart: bool,
    pub last_backup_at: Option<String>,
    pub last_backup_status: Option<String>,
}

/// Read actual Linux resident memory (VmRSS) from /proc/self/status for honest <50 MB reporting.
pub fn current_rss_mb() -> f64 {
    if let Ok(text) = fs::read_to_string("/proc/self/status") {
        for line in text.lines() {
            if let Some(rest) = line.strip_prefix("VmRSS:") {
                let kb: f64 = rest
                    .split_whitespace()
                    .next()
                    .and_then(|s| s.parse::<f64>().ok())
                    .unwrap_or(0.0);
                return (kb / 1024.0 * 10.0).round() / 10.0;
            }
        }
    }
    0.0
}

pub fn build_status(cfg: &DriveConfig, store: &StateStore, running: bool) -> DaemonStatus {
    let cache_used = store.total_cache_bytes().unwrap_or(0);
    let pending = store.list_pending_sync().unwrap_or_default();
    let conflicts = store.list_conflicts().unwrap_or_default();
    let last_backup = store.last_backup_run().ok().flatten();

    let sync_state = if pending.iter().any(|p| p.status == "error") {
        "error"
    } else if !pending.is_empty() {
        "queued"
    } else {
        "synced"
    };

    DaemonStatus {
        running,
        backend: cfg.backend.clone(),
        mount_point: cfg.mount_point.to_string_lossy().to_string(),
        sync_state: sync_state.to_string(),
        cache_used_bytes: cache_used,
        cache_limit_bytes: cfg.cache_limit_bytes,
        queued_count: pending.len(),
        conflict_count: conflicts.iter().filter(|c| !c.resolved).count(),
        rss_memory_mb: current_rss_mb(),
        autostart: cfg.autostart,
        last_backup_at: last_backup.as_ref().map(|b| b.finished_at.clone()),
        last_backup_status: last_backup.as_ref().map(|b| b.status.clone()),
    }
}

/// Starts a tiny loopback-only HTTP server on `127.0.0.1:<status_port>` so the Teledruvw
/// web/desktop UI can inspect live sync status without polling Telegram or heavy runtimes.
pub fn spawn_status_server(cfg: DriveConfig, store: Arc<Mutex<StateStore>>) {
    let addr = format!("127.0.0.1:{}", cfg.status_port);
    let Ok(listener) = TcpListener::bind(&addr) else {
        eprintln!("[status-server] Could not bind {} (continuing without HTTP status)", addr);
        return;
    };

    thread::spawn(move || {
        for stream in listener.incoming().flatten() {
            let mut sock = stream;
            let mut req_buf = [0u8; 1024];
            let _ = sock.read(&mut req_buf);
            let req_line = String::from_utf8_lossy(&req_buf);
            let body = if let Ok(locked) = store.lock() {
                if req_line.starts_with("GET /conflicts ") {
                    serde_json::to_string(&locked.list_conflicts().unwrap_or_default())
                        .unwrap_or_else(|_| "[]".to_string())
                } else {
                    serde_json::to_string(&build_status(&cfg, &locked, true))
                        .unwrap_or_else(|_| "{}".to_string())
                }
            } else {
                "{}".to_string()
            };

            let response = format!(
                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nAccess-Control-Allow-Origin: https://teledruvw-web.vercel.app\r\nAccess-Control-Allow-Methods: GET, OPTIONS\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                body.len(),
                body
            );
            let _ = sock.write_all(response.as_bytes());
            let _ = sock.flush();
        }
    });
}
