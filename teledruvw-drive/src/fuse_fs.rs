use crate::backend::StorageBackend;
use crate::checksum::sha256_file;
use crate::config::DriveConfig;
use crate::state::{conflict_copy_path, CachedFileRecord, StateStore};
use chrono::Utc;
use fuser::{
    FileAttr, FileType, Filesystem, ReplyAttr, ReplyCreate, ReplyData, ReplyDirectory, ReplyEmpty,
    ReplyEntry, ReplyOpen, ReplyStatfs, ReplyWrite, Request, TimeOrNow,
};
use libc::{EACCES, EIO, ENOENT};
use std::collections::HashMap;
use std::ffi::OsStr;
use std::fs::{self, OpenOptions};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

const TTL: Duration = Duration::from_secs(2);
const ROOT_INO: u64 = 1;

#[derive(Debug, Clone)]
struct InodeEntry {
    rel_path: String,
    is_dir: bool,
    size: u64,
    mtime: SystemTime,
}

pub struct TeledruvwFuseFs {
    cfg: DriveConfig,
    store: Arc<Mutex<StateStore>>,
    backend: Arc<dyn StorageBackend>,
    inodes: HashMap<u64, InodeEntry>,
    path_to_ino: HashMap<String, u64>,
    next_ino: u64,
    uid: u32,
    gid: u32,
}

impl TeledruvwFuseFs {
    pub fn new(
        cfg: DriveConfig,
        store: Arc<Mutex<StateStore>>,
        backend: Arc<dyn StorageBackend>,
    ) -> Self {
        let mut inodes = HashMap::new();
        let mut path_to_ino = HashMap::new();
        inodes.insert(
            ROOT_INO,
            InodeEntry {
                rel_path: String::new(),
                is_dir: true,
                size: 4096,
                mtime: SystemTime::now(),
            },
        );
        path_to_ino.insert(String::new(), ROOT_INO);
        let uid = unsafe { libc::geteuid() };
        let gid = unsafe { libc::getegid() };
        Self {
            cfg,
            store,
            backend,
            inodes,
            path_to_ino,
            next_ino: ROOT_INO + 1,
            uid,
            gid,
        }
    }

    fn alloc_inode(&mut self, rel_path: String, is_dir: bool, size: u64, modified_epoch: i64) -> u64 {
        let mtime = if modified_epoch > 0 {
            UNIX_EPOCH + Duration::from_secs(modified_epoch as u64)
        } else {
            SystemTime::now()
        };
        if let Some(&existing) = self.path_to_ino.get(&rel_path) {
            if let Some(node) = self.inodes.get_mut(&existing) {
                node.is_dir = is_dir;
                node.size = size;
                node.mtime = mtime;
            }
            return existing;
        }
        let ino = self.next_ino;
        self.next_ino += 1;
        self.path_to_ino.insert(rel_path.clone(), ino);
        self.inodes.insert(
            ino,
            InodeEntry {
                rel_path,
                is_dir,
                size,
                mtime,
            },
        );
        ino
    }

    fn make_attr(&self, ino: u64, entry: &InodeEntry) -> FileAttr {
        let kind = if entry.is_dir {
            FileType::Directory
        } else {
            FileType::RegularFile
        };
        let perm = if entry.is_dir { 0o755 } else { 0o644 };
        let blocks = (entry.size + 511) / 512;
        FileAttr {
            ino,
            size: entry.size,
            blocks,
            atime: entry.mtime,
            mtime: entry.mtime,
            ctime: entry.mtime,
            crtime: entry.mtime,
            kind,
            perm,
            nlink: if entry.is_dir { 2 } else { 1 },
            uid: self.uid,
            gid: self.gid,
            rdev: 0,
            blksize: 4096,
            flags: 0,
        }
    }

    fn cache_file_path(&self, rel_path: &str) -> PathBuf {
        let safe_name = rel_path.replace(['/', '\\'], "__");
        self.cfg.cache_dir.join("files").join(safe_name)
    }

    fn ensure_cached_for_write(&self, rel_path: &str) -> std::io::Result<PathBuf> {
        let cache_path = self.cache_file_path(rel_path);
        if let Some(parent) = cache_path.parent() {
            fs::create_dir_all(parent)?;
        }
        if !cache_path.exists() {
            if self.backend.download_to(rel_path, &cache_path).is_err() {
                fs::write(&cache_path, [])?;
            }
        }
        Ok(cache_path)
    }

    /// Flush a dirty cached file to the backend with conflict safety (never silently overwrites).
    fn sync_dirty_file(&self, rel_path: &str) {
        let cache_path = self.cache_file_path(rel_path);
        if !cache_path.exists() {
            return;
        }
        let Ok((local_hash, local_size)) = sha256_file(&cache_path) else {
            return;
        };

        let remote_hash_opt = self
            .store
            .lock()
            .ok()
            .and_then(|s| s.get_cache_entry(rel_path).ok().flatten())
            .and_then(|e| e.remote_sha256);

        // Detect remote divergence if backend copy changed since our last synced checksum.
        let mut target_rel = rel_path.to_string();
        if let Some(known_remote) = remote_hash_opt {
            let tmp_probe = self.cfg.cache_dir.join("probe.tmp");
            if let Ok((actual_remote, _)) = self.backend.download_to(rel_path, &tmp_probe) {
                let _ = fs::remove_file(&tmp_probe);
                if actual_remote != known_remote && actual_remote != local_hash {
                    // Preserve BOTH versions: keep remote at original path, upload local with conflict timestamp suffix.
                    let conflict_rel = conflict_copy_path(rel_path, Utc::now());
                    if let Ok(s) = self.store.lock() {
                        let _ = s.record_conflict(rel_path, &conflict_rel, &local_hash, &actual_remote);
                    }
                    eprintln!(
                        "[conflict] '{}' changed in two places — saved local edits as '{}'",
                        rel_path, conflict_rel
                    );
                    target_rel = conflict_rel;
                }
            }
        }

        match self.backend.upload_from(&cache_path, &target_rel) {
            Ok((uploaded_hash, _)) if uploaded_hash == local_hash => {
                if let Ok(s) = self.store.lock() {
                    let _ = s.record_version(
                        &target_rel,
                        &local_hash,
                        local_size,
                        &target_rel,
                        false,
                        None,
                        self.cfg.max_versions,
                    );
                    let _ = s.upsert_cache_entry(&CachedFileRecord {
                        remote_path: rel_path.to_string(),
                        local_path: cache_path.to_string_lossy().to_string(),
                        size: local_size,
                        last_access: Utc::now().timestamp(),
                        remote_sha256: Some(uploaded_hash),
                        local_sha256: Some(local_hash),
                        sync_state: if target_rel == rel_path {
                            "synced".to_string()
                        } else {
                            "conflict".to_string()
                        },
                        dirty: false,
                    });
                    let _ = s.prune_lru_cache(self.cfg.cache_limit_bytes);
                }
            }
            _ => {
                // Offline or transient upload failure: keep dirty on disk & enqueue for later retry!
                if let Ok(s) = self.store.lock() {
                    let _ = s.upsert_cache_entry(&CachedFileRecord {
                        remote_path: rel_path.to_string(),
                        local_path: cache_path.to_string_lossy().to_string(),
                        size: local_size,
                        last_access: Utc::now().timestamp(),
                        remote_sha256: None,
                        local_sha256: Some(local_hash),
                        sync_state: "queued".to_string(),
                        dirty: true,
                    });
                    let _ = s.enqueue_sync("upload", rel_path);
                }
            }
        }
    }
}

impl Filesystem for TeledruvwFuseFs {
    fn lookup(&mut self, _req: &Request<'_>, parent: u64, name: &OsStr, reply: ReplyEntry) {
        let Some(parent_entry) = self.inodes.get(&parent).cloned() else {
            reply.error(ENOENT);
            return;
        };
        let name_str = name.to_string_lossy();
        let child_rel = if parent_entry.rel_path.is_empty() {
            name_str.to_string()
        } else {
            format!("{}/{}", parent_entry.rel_path, name_str)
        };

        // First check backend live metadata; if offline, fall back to persistent cache entry.
        if let Ok(stat) = self.backend.stat(&child_rel) {
            let ino = self.alloc_inode(child_rel, stat.is_dir, stat.size, stat.modified_epoch);
            let node = self.inodes[&ino].clone();
            reply.entry(&TTL, &self.make_attr(ino, &node), 0);
            return;
        }

        let cached_opt = self
            .store
            .lock()
            .ok()
            .and_then(|s| s.get_cache_entry(&child_rel).ok().flatten());
        if let Some(cached) = cached_opt {
            let ino = self.alloc_inode(child_rel, false, cached.size, cached.last_access);
            let node = self.inodes[&ino].clone();
            reply.entry(&TTL, &self.make_attr(ino, &node), 0);
            return;
        }

        reply.error(ENOENT);
    }

    fn getattr(&mut self, _req: &Request<'_>, ino: u64, reply: ReplyAttr) {
        let Some(entry) = self.inodes.get(&ino) else {
            reply.error(ENOENT);
            return;
        };
        reply.attr(&TTL, &self.make_attr(ino, entry));
    }

    fn readdir(
        &mut self,
        _req: &Request<'_>,
        ino: u64,
        _fh: u64,
        offset: i64,
        mut reply: ReplyDirectory,
    ) {
        let Some(dir_entry) = self.inodes.get(&ino).cloned() else {
            reply.error(ENOENT);
            return;
        };
        if !dir_entry.is_dir {
            reply.error(ENOENT);
            return;
        }

        let mut items: Vec<(u64, FileType, String)> = vec![
            (ino, FileType::Directory, ".".to_string()),
            (ROOT_INO, FileType::Directory, "..".to_string()),
        ];

        if let Ok(entries) = self.backend.list_dir(&dir_entry.rel_path) {
            for e in entries {
                if e.name == ".versions" {
                    continue;
                }
                let child_rel = if dir_entry.rel_path.is_empty() {
                    e.name.clone()
                } else {
                    format!("{}/{}", dir_entry.rel_path, e.name)
                };
                let child_ino = self.alloc_inode(child_rel, e.is_dir, e.size, e.modified_epoch);
                let kind = if e.is_dir {
                    FileType::Directory
                } else {
                    FileType::RegularFile
                };
                items.push((child_ino, kind, e.name));
            }
        }

        for (idx, (child_ino, kind, name)) in items.into_iter().enumerate().skip(offset as usize) {
            if reply.add(child_ino, (idx + 1) as i64, kind, name) {
                break;
            }
        }
        reply.ok();
    }

    fn open(&mut self, _req: &Request<'_>, ino: u64, _flags: i32, reply: ReplyOpen) {
        let Some(entry) = self.inodes.get(&ino) else {
            reply.error(ENOENT);
            return;
        };
        if let Ok(s) = self.store.lock() {
            let _ = s.touch_cache(&entry.rel_path);
        }
        reply.opened(0, 0);
    }

    /// On-demand range read: streams only requested byte ranges so opening a large video
    /// starts playing immediately without loading the entire file into RAM.
    fn read(
        &mut self,
        _req: &Request<'_>,
        ino: u64,
        _fh: u64,
        offset: i64,
        size: u32,
        _flags: i32,
        _lock_owner: Option<u64>,
        reply: ReplyData,
    ) {
        let Some(entry) = self.inodes.get(&ino).cloned() else {
            reply.error(ENOENT);
            return;
        };
        if offset < 0 {
            reply.error(EIO);
            return;
        }
        let cache_path = self.cache_file_path(&entry.rel_path);
        if cache_path.exists() {
            if let Ok(mut f) = OpenOptions::new().read(true).open(&cache_path) {
                if f.seek(SeekFrom::Start(offset as u64)).is_ok() {
                    let mut buf = vec![0u8; size as usize];
                    if let Ok(n) = f.read(&mut buf) {
                        buf.truncate(n);
                        if let Ok(s) = self.store.lock() {
                            let _ = s.touch_cache(&entry.rel_path);
                        }
                        reply.data(&buf);
                        return;
                    }
                }
            }
        }

        match self.backend.read_range(&entry.rel_path, offset as u64, size) {
            Ok(data) => reply.data(&data),
            Err(_) => reply.error(EIO),
        }
    }

    fn write(
        &mut self,
        _req: &Request<'_>,
        ino: u64,
        _fh: u64,
        offset: i64,
        data: &[u8],
        _write_flags: u32,
        _flags: i32,
        _lock_owner: Option<u64>,
        reply: ReplyWrite,
    ) {
        let Some(entry) = self.inodes.get(&ino).cloned() else {
            reply.error(ENOENT);
            return;
        };
        if entry.is_dir || offset < 0 {
            reply.error(EACCES);
            return;
        }
        let Ok(cache_path) = self.ensure_cached_for_write(&entry.rel_path) else {
            reply.error(EIO);
            return;
        };
        let Ok(mut f) = OpenOptions::new().read(true).write(true).create(true).open(&cache_path) else {
            reply.error(EIO);
            return;
        };
        if f.seek(SeekFrom::Start(offset as u64)).is_err() || f.write_all(data).is_err() {
            reply.error(EIO);
            return;
        }
        let new_size = f.metadata().map(|m| m.len()).unwrap_or(entry.size);
        if let Some(node) = self.inodes.get_mut(&ino) {
            node.size = new_size;
            node.mtime = SystemTime::now();
        }
        if let Ok(s) = self.store.lock() {
            let _ = s.upsert_cache_entry(&CachedFileRecord {
                remote_path: entry.rel_path,
                local_path: cache_path.to_string_lossy().to_string(),
                size: new_size,
                last_access: Utc::now().timestamp(),
                remote_sha256: None,
                local_sha256: None,
                sync_state: "queued".to_string(),
                dirty: true,
            });
        }
        reply.written(data.len() as u32);
    }

    fn release(
        &mut self,
        _req: &Request<'_>,
        ino: u64,
        _fh: u64,
        _flags: i32,
        _lock_owner: Option<u64>,
        _flush: bool,
        reply: ReplyEmpty,
    ) {
        if let Some(entry) = self.inodes.get(&ino).cloned() {
            let is_dirty = self
                .store
                .lock()
                .ok()
                .and_then(|s| s.get_cache_entry(&entry.rel_path).ok().flatten())
                .map(|r| r.dirty)
                .unwrap_or(false);
            if is_dirty {
                self.sync_dirty_file(&entry.rel_path);
            }
        }
        reply.ok();
    }

    fn create(
        &mut self,
        _req: &Request<'_>,
        parent: u64,
        name: &OsStr,
        _mode: u32,
        _umask: u32,
        _flags: i32,
        reply: ReplyCreate,
    ) {
        let Some(parent_entry) = self.inodes.get(&parent).cloned() else {
            reply.error(ENOENT);
            return;
        };
        let rel_path = if parent_entry.rel_path.is_empty() {
            name.to_string_lossy().to_string()
        } else {
            format!("{}/{}", parent_entry.rel_path, name.to_string_lossy())
        };
        let cache_path = self.cache_file_path(&rel_path);
        if let Some(dir) = cache_path.parent() {
            let _ = fs::create_dir_all(dir);
        }
        if fs::write(&cache_path, []).is_err() {
            reply.error(EIO);
            return;
        }
        let now_epoch = Utc::now().timestamp();
        let ino = self.alloc_inode(rel_path.clone(), false, 0, now_epoch);
        if let Ok(s) = self.store.lock() {
            let _ = s.upsert_cache_entry(&CachedFileRecord {
                remote_path: rel_path,
                local_path: cache_path.to_string_lossy().to_string(),
                size: 0,
                last_access: now_epoch,
                remote_sha256: None,
                local_sha256: None,
                sync_state: "queued".to_string(),
                dirty: true,
            });
        }
        let node = self.inodes[&ino].clone();
        reply.created(&TTL, &self.make_attr(ino, &node), 0, 0, 0);
    }

    fn setattr(
        &mut self,
        _req: &Request<'_>,
        ino: u64,
        _mode: Option<u32>,
        _uid: Option<u32>,
        _gid: Option<u32>,
        size: Option<u64>,
        _atime: Option<TimeOrNow>,
        _mtime: Option<TimeOrNow>,
        _ctime: Option<SystemTime>,
        _fh: Option<u64>,
        _crtime: Option<SystemTime>,
        _chgtime: Option<SystemTime>,
        _bkuptime: Option<SystemTime>,
        _flags: Option<u32>,
        reply: ReplyAttr,
    ) {
        let Some(entry) = self.inodes.get(&ino).cloned() else {
            reply.error(ENOENT);
            return;
        };
        if let Some(new_size) = size {
            if let Ok(cache_path) = self.ensure_cached_for_write(&entry.rel_path) {
                if let Ok(f) = OpenOptions::new().write(true).open(&cache_path) {
                    let _ = f.set_len(new_size);
                }
            }
            if let Some(node) = self.inodes.get_mut(&ino) {
                node.size = new_size;
                node.mtime = SystemTime::now();
            }
        }
        let node = &self.inodes[&ino];
        reply.attr(&TTL, &self.make_attr(ino, node));
    }

    fn statfs(&mut self, _req: &Request<'_>, _ino: u64, reply: ReplyStatfs) {
        let bsize = 4096u32;
        let total_blocks = (1024u64 * 1024 * 1024 * 1024) / bsize as u64; // Virtual 1 TiB display
        let used = self
            .store
            .lock()
            .ok()
            .and_then(|s| s.total_cache_bytes().ok())
            .unwrap_or(0)
            / bsize as u64;
        let free = total_blocks.saturating_sub(used);
        reply.statfs(total_blocks, free, free, 1_000_000, 999_000, bsize, 255, bsize);
    }
}
