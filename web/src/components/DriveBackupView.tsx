import React, { useCallback, useMemo, useRef, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  Clock,
  Copy,
  Download,
  FolderArchive,
  FolderUp,
  HardDrive,
  History,
  Loader2,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  Terminal,
  Trash2,
} from 'lucide-react';
import { telegramService } from '../services/telegramService';
import type { CloudFileItem, ToastKind } from '../types';
import { formatBytes, formatDateTime, formatTelegramError } from '../utils/format';

type BackupSchedule = 'manual' | 'hourly' | 'daily' | 'weekly';

interface BackupChunkRef {
  index: number;
  chatId: string;
  messageId: number;
  name: string;
  size: number;
  sha256: string;
}

interface BackupVersionEntry {
  version: number;
  relativePath: string;
  size: number;
  sha256: string;
  mimeType: string;
  uploadedAt: number;
  chunks: BackupChunkRef[];
}

interface BackupRunSummary {
  at: number;
  uploaded: number;
  skipped: number;
  failed: number;
  bytesUploaded: number;
  verifiedChunks: number;
  message: string;
}

interface BackupManifest {
  version: 1;
  schedule: BackupSchedule;
  chunkLimitMb: number;
  lastRun: BackupRunSummary | null;
  files: Record<string, BackupVersionEntry[]>;
}

interface DaemonStatusSnapshot {
  state: 'offline' | 'checking' | 'online';
  rssMb?: number;
  mountPath?: string;
  cacheUsedBytes?: number;
  cacheLimitBytes?: number;
  queuedOps?: number;
  conflicts?: number;
  backend?: string;
  error?: string;
}

interface DriveBackupViewProps {
  userId: string;
  onToast: (kind: ToastKind, text: string) => void;
}

const MANIFEST_PREFIX = 'teledruvw_backup_manifest_v1_';
const MAX_VERSIONS_PER_FILE = 5;
const DAEMON_STATUS_URL = 'http://127.0.0.1:47891/status';

const INSTALL_CMD = `curl -fsSL https://raw.githubusercontent.com/sakiburrahman263967/teledruvw-/main/teledruvw-drive/scripts/install-zorin.sh | bash`;
const UNMOUNT_CMD = `teledruvw-drive unmount && pkill -f "teledruvw-drive mount" || true`;

function manifestStorageKey(userId: string): string {
  return `${MANIFEST_PREFIX}${userId}`;
}

function loadManifest(userId: string): BackupManifest {
  const fallback: BackupManifest = {
    version: 1,
    schedule: 'daily',
    chunkLimitMb: 1900,
    lastRun: null,
    files: {},
  };
  try {
    const raw = localStorage.getItem(manifestStorageKey(userId));
    if (!raw) return fallback;
    const parsed = JSON.parse(raw) as Partial<BackupManifest>;
    if (!parsed || typeof parsed !== 'object') return fallback;
    return {
      version: 1,
      schedule:
        parsed.schedule === 'manual' ||
        parsed.schedule === 'hourly' ||
        parsed.schedule === 'daily' ||
        parsed.schedule === 'weekly'
          ? parsed.schedule
          : 'daily',
      chunkLimitMb:
        typeof parsed.chunkLimitMb === 'number' && parsed.chunkLimitMb >= 1
          ? Math.min(parsed.chunkLimitMb, 1950)
          : 1900,
      lastRun: parsed.lastRun ?? null,
      files: parsed.files && typeof parsed.files === 'object' ? parsed.files : {},
    };
  } catch {
    return fallback;
  }
}

function saveManifest(userId: string, manifest: BackupManifest): void {
  try {
    localStorage.setItem(manifestStorageKey(userId), JSON.stringify(manifest));
  } catch {
    // ignore storage quota errors
  }
}

async function sha256Hex(blob: Blob): Promise<string> {
  const buf = await blob.arrayBuffer();
  const digest = await crypto.subtle.digest('SHA-256', buf);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

function makeConfigToml(cacheLimitGb: number, autostart: boolean, mountPath: string): string {
  const limitBytes = Math.round(cacheLimitGb * 1024 * 1024 * 1024);
  return [
    '# Teledruvw Drive configuration (NO secrets stored in this file)',
    `mount_path = "${mountPath}"`,
    'cache_dir = "~/.cache/teledruvw-drive"',
    `cache_limit_bytes = ${limitBytes}`,
    'chunk_size_bytes = 2040109465 # ~1.9 GiB Telegram safe split',
    `max_versions = ${MAX_VERSIONS_PER_FILE}`,
    `autostart = ${autostart ? 'true' : 'false'}`,
    'status_bind = "127.0.0.1:47891"',
    '',
    '[telegram]',
    '# Provide credentials via environment variables:',
    '# export TELEDRUVW_API_ID=123456',
    '# export TELEDRUVW_API_HASH="your_api_hash"',
    'api_id_env = "TELEDRUVW_API_ID"',
    'api_hash_env = "TELEDRUVW_API_HASH"',
    '',
  ].join('\n');
}

function getRelativePath(file: File): string {
  const withPath = file as File & { webkitRelativePath?: string };
  return (withPath.webkitRelativePath && withPath.webkitRelativePath.trim()) || file.name;
}

export const DriveBackupView: React.FC<DriveBackupViewProps> = ({ userId, onToast }) => {
  const [manifest, setManifest] = useState<BackupManifest>(() => loadManifest(userId));
  const [cacheLimitGb, setCacheLimitGb] = useState<number>(2);
  const [autostart, setAutostart] = useState<boolean>(false);
  const [mountPath, setMountPath] = useState<string>('~/TeledruvwDrive');
  const [daemon, setDaemon] = useState<DaemonStatusSnapshot>({ state: 'offline' });

  const [backingUp, setBackingUp] = useState(false);
  const [backupProgress, setBackupProgress] = useState<string>('');
  const [restoringKey, setRestoringKey] = useState<string | null>(null);
  const folderInputRef = useRef<HTMLInputElement | null>(null);

  const persistManifest = useCallback(
    (next: BackupManifest) => {
      setManifest(next);
      saveManifest(userId, next);
    },
    [userId],
  );

  const copyText = useCallback(
    async (text: string, label: string) => {
      try {
        await navigator.clipboard.writeText(text);
        onToast('success', `${label} copied`);
      } catch {
        onToast('error', `Could not copy ${label.toLowerCase()}`);
      }
    },
    [onToast],
  );

  const handleDownloadConfig = useCallback(() => {
    const content = makeConfigToml(cacheLimitGb, autostart, mountPath.trim() || '~/TeledruvwDrive');
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'config.toml';
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 4000);
    onToast('success', 'Downloaded config.toml (no secrets included)');
  }, [autostart, cacheLimitGb, mountPath, onToast]);

  const checkLocalDaemon = useCallback(async () => {
    setDaemon({ state: 'checking' });
    const controller = new AbortController();
    const timeout = window.setTimeout(() => controller.abort(), 1800);
    try {
      const res = await fetch(DAEMON_STATUS_URL, { signal: controller.signal });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = (await res.json()) as {
        rss_bytes?: number;
        mount_path?: string;
        cache_used_bytes?: number;
        cache_limit_bytes?: number;
        queued_ops?: number;
        conflicts?: number;
        backend?: string;
      };
      setDaemon({
        state: 'online',
        rssMb: typeof data.rss_bytes === 'number' ? data.rss_bytes / (1024 * 1024) : undefined,
        mountPath: data.mount_path,
        cacheUsedBytes: data.cache_used_bytes,
        cacheLimitBytes: data.cache_limit_bytes,
        queuedOps: data.queued_ops,
        conflicts: data.conflicts,
        backend: data.backend,
      });
    } catch (err) {
      setDaemon({
        state: 'offline',
        error: err instanceof Error ? err.message : 'Not reachable on 127.0.0.1:47891',
      });
    } finally {
      window.clearTimeout(timeout);
    }
  }, []);

  const uploadChunkWithRetry = useCallback(
    async (
      chunkBlob: Blob,
      chunkName: string,
      relativePath: string,
      expectedSha: string,
      chunkIdx: number,
      totalChunks: number,
    ): Promise<BackupChunkRef> => {
      let lastErr: unknown = null;
      for (let attempt = 1; attempt <= 3; attempt += 1) {
        try {
          const chunkFile = new File([chunkBlob], chunkName, {
            type: chunkBlob.type || 'application/octet-stream',
          });
          const caption = [
            `[teledruvw-backup] ${relativePath}`,
            totalChunks > 1 ? `part ${chunkIdx + 1}/${totalChunks}` : 'single',
            `sha256:${expectedSha}`,
          ].join(' | ');
          const uploaded = await telegramService.uploadFile(
            userId,
            'Saved Messages',
            chunkFile,
            undefined,
            undefined,
            { caption },
          );
          if (!uploaded) {
            throw new Error('Telegram returned empty upload confirmation');
          }
          return {
            index: chunkIdx,
            chatId: uploaded.chatId,
            messageId: uploaded.messageId,
            name: uploaded.name,
            size: chunkBlob.size,
            sha256: expectedSha,
          };
        } catch (err) {
          lastErr = err;
          if (attempt < 3) {
            await new Promise((r) => window.setTimeout(r, 800 * attempt));
          }
        }
      }
      throw lastErr instanceof Error ? lastErr : new Error('Upload failed after 3 attempts');
    },
    [userId],
  );

  const handleBackupFolder = useCallback(
    async (fileList: FileList | null) => {
      if (!fileList || fileList.length === 0) return;
      const files = Array.from(fileList).filter((f) => f.size > 0);
      if (files.length === 0) {
        onToast('info', 'No non-empty files found in selected folder.');
        return;
      }

      setBackingUp(true);
      let uploaded = 0;
      let skipped = 0;
      let failed = 0;
      let bytesUploaded = 0;
      let verifiedChunks = 0;
      const nextFiles: Record<string, BackupVersionEntry[]> = { ...manifest.files };
      const chunkBytes = Math.max(1, manifest.chunkLimitMb) * 1024 * 1024;

      try {
        for (let i = 0; i < files.length; i += 1) {
          const file = files[i];
          const relPath = getRelativePath(file);
          setBackupProgress(`Checking ${i + 1}/${files.length}: ${relPath}`);

          try {
            const fullSha = await sha256Hex(file);
            const existing = nextFiles[relPath] ?? [];
            const latest = existing[0];
            if (latest && latest.sha256 === fullSha && latest.size === file.size) {
              skipped += 1;
              continue;
            }

            const totalChunks = Math.max(1, Math.ceil(file.size / chunkBytes));
            const chunkRefs: BackupChunkRef[] = [];
            for (let c = 0; c < totalChunks; c += 1) {
              const start = c * chunkBytes;
              const end = Math.min(start + chunkBytes, file.size);
              const slice = totalChunks === 1 ? file : file.slice(start, end);
              const partSha = totalChunks === 1 ? fullSha : await sha256Hex(slice);
              const partName =
                totalChunks === 1
                  ? file.name
                  : `${file.name}.part${String(c + 1).padStart(3, '0')}of${String(totalChunks).padStart(3, '0')}`;
              setBackupProgress(
                `Uploading ${i + 1}/${files.length}: ${relPath}${totalChunks > 1 ? ` (chunk ${c + 1}/${totalChunks})` : ''}`,
              );
              const ref = await uploadChunkWithRetry(slice, partName, relPath, partSha, c, totalChunks);
              chunkRefs.push(ref);
              verifiedChunks += 1;
            }

            const nextVersionNum = (latest?.version ?? 0) + 1;
            const entry: BackupVersionEntry = {
              version: nextVersionNum,
              relativePath: relPath,
              size: file.size,
              sha256: fullSha,
              mimeType: file.type || 'application/octet-stream',
              uploadedAt: Math.floor(Date.now() / 1000),
              chunks: chunkRefs,
            };

            nextFiles[relPath] = [entry, ...existing].slice(0, MAX_VERSIONS_PER_FILE);
            uploaded += 1;
            bytesUploaded += file.size;
          } catch (err) {
            failed += 1;
            onToast('error', `Backup failed for ${relPath}: ${formatTelegramError(err)}`);
          }
        }

        const msg = `Uploaded ${uploaded}, skipped ${skipped} unchanged, failed ${failed}`;
        persistManifest({
          ...manifest,
          files: nextFiles,
          lastRun: {
            at: Math.floor(Date.now() / 1000),
            uploaded,
            skipped,
            failed,
            bytesUploaded,
            verifiedChunks,
            message: msg,
          },
        });
        onToast(failed > 0 ? 'error' : 'success', `Backup done: ${msg}`);
      } finally {
        setBackingUp(false);
        setBackupProgress('');
        if (folderInputRef.current) folderInputRef.current.value = '';
      }
    },
    [manifest, onToast, persistManifest, uploadChunkWithRetry],
  );

  const handleRestoreVersion = useCallback(
    async (entry: BackupVersionEntry) => {
      const key = `${entry.relativePath}#v${entry.version}`;
      setRestoringKey(key);
      try {
        const blobs: Blob[] = [];
        for (const chunk of [...entry.chunks].sort((a, b) => a.index - b.index)) {
          const item: CloudFileItem = {
            key: `${chunk.chatId}:${chunk.messageId}`,
            chatId: chunk.chatId,
            chatTitle: 'Saved Messages',
            messageId: chunk.messageId,
            name: chunk.name,
            caption: '',
            mimeType: 'application/octet-stream',
            size: chunk.size,
            date: entry.uploadedAt,
            category: 'docs',
            hasThumbnail: false,
            isPhoto: false,
          };
          const { blob, url } = await telegramService.downloadFileBlob(item);
          URL.revokeObjectURL(url);
          const actualChunkSha = await sha256Hex(blob);
          if (actualChunkSha !== chunk.sha256) {
            throw new Error(`Checksum mismatch in chunk ${chunk.index + 1}`);
          }
          blobs.push(blob);
        }

        const combined = new Blob(blobs, { type: entry.mimeType || 'application/octet-stream' });
        const actualFullSha = await sha256Hex(combined);
        if (actualFullSha !== entry.sha256) {
          throw new Error('Restored file SHA-256 checksum mismatch — aborted to prevent corruption');
        }

        const fileName = entry.relativePath.split('/').pop() || entry.relativePath;
        const url = URL.createObjectURL(combined);
        const a = document.createElement('a');
        a.href = url;
        a.download = fileName;
        document.body.appendChild(a);
        a.click();
        a.remove();
        window.setTimeout(() => URL.revokeObjectURL(url), 8000);
        onToast('success', `Restored & verified ${fileName} (v${entry.version})`);
      } catch (err) {
        onToast('error', `Restore failed: ${formatTelegramError(err)}`);
      } finally {
        setRestoringKey(null);
      }
    },
    [onToast],
  );

  const trackedEntries = useMemo(() => {
    return Object.entries(manifest.files)
      .sort(([a], [b]) => a.localeCompare(b))
      .map(([path, versions]) => ({ path, versions }));
  }, [manifest.files]);

  const totalVersions = useMemo(
    () => trackedEntries.reduce((sum, item) => sum + item.versions.length, 0),
    [trackedEntries],
  );

  return (
    <section className="neu-raised pane drive-pane" aria-label="Drive and Backup">
      <div className="drive-card-head" style={{ paddingBottom: 4 }}>
        <div>
          <h2 style={{ margin: 0, fontSize: '1.28rem', letterSpacing: '-0.02em' }}>
            Drive &amp; Backup
          </h2>
          <div style={{ fontSize: '0.84rem', color: 'var(--text-secondary)', marginTop: 2 }}>
            Linux SSD mount settings (Rust FUSE daemon) + live incremental Telegram backup
          </div>
        </div>
        <button
          type="button"
          className="neu-btn"
          onClick={() => void checkLocalDaemon()}
          disabled={daemon.state === 'checking'}
        >
          {daemon.state === 'checking' ? (
            <Loader2 size={16} className="spin" />
          ) : (
            <RefreshCw size={16} />
          )}
          Check local daemon
        </button>
      </div>

      {/* Daemon status summary */}
      <div className="neu-pressed drive-card">
        <div className="drive-card-head">
          <div className="drive-card-title">
            <Activity size={18} />
            Local Rust Mount Service
          </div>
          <span
            className={`drive-badge ${
              daemon.state === 'online' ? 'ok' : daemon.state === 'checking' ? 'warn' : 'neutral'
            }`}
          >
            {daemon.state === 'online'
              ? 'Running on 127.0.0.1:47891'
              : daemon.state === 'checking'
                ? 'Checking...'
                : 'Not detected locally'}
          </span>
        </div>
        {daemon.state === 'online' ? (
          <div className="drive-stat-row">
            <div className="neu-raised drive-stat-pill">
              <span className="drive-stat-label">RAM (RSS)</span>
              <span className="drive-stat-value">
                {daemon.rssMb !== undefined ? `${daemon.rssMb.toFixed(1)} MB` : 'n/a'}
              </span>
            </div>
            <div className="neu-raised drive-stat-pill">
              <span className="drive-stat-label">Cache Used</span>
              <span className="drive-stat-value">
                {formatBytes(daemon.cacheUsedBytes ?? 0)} / {formatBytes(daemon.cacheLimitBytes ?? 0)}
              </span>
            </div>
            <div className="neu-raised drive-stat-pill">
              <span className="drive-stat-label">Queued Sync</span>
              <span className="drive-stat-value">{daemon.queuedOps ?? 0}</span>
            </div>
            <div className="neu-raised drive-stat-pill">
              <span className="drive-stat-label">Conflicts</span>
              <span className="drive-stat-value">{daemon.conflicts ?? 0}</span>
            </div>
          </div>
        ) : (
          <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
            When <code>teledruvw-drive mount</code> runs on your Zorin OS laptop, click{' '}
            <strong>Check local daemon</strong> to inspect live RAM usage, cache fill, offline queue,
            and conflict count.
          </div>
        )}
      </div>

      <div className="drive-grid">
        {/* Linux FUSE mount config */}
        <div className="neu-raised drive-card">
          <div className="drive-card-head">
            <div className="drive-card-title">
              <HardDrive size={18} />
              Linux Drive Mount (Zorin / Ubuntu 24.04)
            </div>
            <span className="drive-badge neutral">Rust · FUSE 3</span>
          </div>

          <label style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: '0.82rem' }}>
            <span style={{ color: 'var(--text-secondary)', fontWeight: 600 }}>Mount folder</span>
            <input
              type="text"
              className="neu-input"
              value={mountPath}
              onChange={(e) => setMountPath(e.target.value)}
              placeholder="~/TeledruvwDrive"
            />
          </label>

          <label style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: '0.82rem' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 600 }}>
              <span style={{ color: 'var(--text-secondary)' }}>LRU local cache limit</span>
              <span>{cacheLimitGb} GB</span>
            </div>
            <input
              type="range"
              min={0.5}
              max={20}
              step={0.5}
              value={cacheLimitGb}
              onChange={(e) => setCacheLimitGb(Number(e.target.value))}
            />
          </label>

          <label
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 12,
              fontSize: '0.84rem',
              cursor: 'pointer',
            }}
          >
            <span>Auto-start mount on login (default off)</span>
            <input
              type="checkbox"
              checked={autostart}
              onChange={(e) => setAutostart(e.target.checked)}
            />
          </label>

          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button type="button" className="neu-btn neu-btn-primary" onClick={handleDownloadConfig}>
              <Download size={15} />
              Download config.toml
            </button>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ fontSize: '0.78rem', fontWeight: 600, color: 'var(--text-secondary)' }}>
                <Terminal size={13} style={{ verticalAlign: '-2px', marginRight: 5 }} />
                Install &amp; start
              </span>
              <button
                type="button"
                className="neu-btn"
                style={{ padding: '4px 10px', fontSize: '0.75rem' }}
                onClick={() => void copyText(INSTALL_CMD, 'Install command')}
              >
                <Copy size={13} />
                Copy
              </button>
            </div>
            <div className="neu-pressed drive-code-block">{INSTALL_CMD}</div>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ fontSize: '0.78rem', fontWeight: 600, color: 'var(--text-secondary)' }}>
                Unmount &amp; stop cleanly
              </span>
              <button
                type="button"
                className="neu-btn"
                style={{ padding: '4px 10px', fontSize: '0.75rem' }}
                onClick={() => void copyText(UNMOUNT_CMD, 'Unmount command')}
              >
                <Copy size={13} />
                Copy
              </button>
            </div>
            <div className="neu-pressed drive-code-block">{UNMOUNT_CMD}</div>
          </div>
        </div>

        {/* Live Incremental Backup card */}
        <div className="neu-raised drive-card">
          <div className="drive-card-head">
            <div className="drive-card-title">
              <FolderArchive size={18} />
              Incremental Folder Backup
            </div>
            <span className="drive-badge ok">Live Telegram</span>
          </div>

          <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
            Backs up changed files only (SHA-256 diff), splits large files into chunks, retries up
            to 3× on error, and keeps the last <strong>{MAX_VERSIONS_PER_FILE} versions</strong> per
            file in Saved Messages.
          </div>

          <div className="drive-stat-row">
            <div className="neu-pressed drive-stat-pill">
              <span className="drive-stat-label">Tracked Files</span>
              <span className="drive-stat-value">{trackedEntries.length}</span>
            </div>
            <div className="neu-pressed drive-stat-pill">
              <span className="drive-stat-label">Saved Versions</span>
              <span className="drive-stat-value">{totalVersions}</span>
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 5, fontSize: '0.78rem' }}>
              <span style={{ color: 'var(--text-secondary)', fontWeight: 600 }}>Schedule preference</span>
              <select
                className="neu-input"
                value={manifest.schedule}
                onChange={(e) =>
                  persistManifest({ ...manifest, schedule: e.target.value as BackupSchedule })
                }
              >
                <option value="manual">Manual only</option>
                <option value="hourly">Hourly</option>
                <option value="daily">Daily</option>
                <option value="weekly">Weekly</option>
              </select>
            </label>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 5, fontSize: '0.78rem' }}>
              <span style={{ color: 'var(--text-secondary)', fontWeight: 600 }}>Chunk split (MB)</span>
              <input
                type="number"
                className="neu-input"
                min={1}
                max={1950}
                value={manifest.chunkLimitMb}
                onChange={(e) =>
                  persistManifest({
                    ...manifest,
                    chunkLimitMb: Math.max(1, Math.min(1950, Number(e.target.value) || 1900)),
                  })
                }
              />
            </label>
          </div>

          <input
            ref={folderInputRef}
            type="file"
            multiple
            style={{ display: 'none' }}
            {...({ webkitdirectory: '', directory: '' } as React.InputHTMLAttributes<HTMLInputElement>)}
            onChange={(e) => void handleBackupFolder(e.target.files)}
          />

          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button
              type="button"
              className="neu-btn neu-btn-primary"
              disabled={backingUp}
              onClick={() => folderInputRef.current?.click()}
            >
              {backingUp ? <Loader2 size={15} className="spin" /> : <FolderUp size={15} />}
              {backingUp ? 'Backing up...' : 'Select folder & backup now'}
            </button>
            {trackedEntries.length > 0 && (
              <button
                type="button"
                className="neu-btn neu-btn-danger"
                disabled={backingUp}
                onClick={() => {
                  persistManifest({ ...manifest, files: {}, lastRun: null });
                  onToast('info', 'Local backup manifest cleared (Telegram files kept safe).');
                }}
              >
                <Trash2 size={15} />
                Clear local log
              </button>
            )}
          </div>

          {backupProgress && (
            <div className="neu-pressed" style={{ padding: '8px 12px', fontSize: '0.8rem' }}>
              {backupProgress}
            </div>
          )}

          {manifest.lastRun && (
            <div
              className="neu-pressed"
              style={{ padding: '10px 12px', fontSize: '0.8rem', display: 'flex', gap: 8, alignItems: 'center' }}
            >
              <Clock size={15} />
              <div>
                <strong>Last backup:</strong> {formatDateTime(manifest.lastRun.at)} —{' '}
                {manifest.lastRun.message} ({formatBytes(manifest.lastRun.bytesUploaded)} uploaded)
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Version History & Verified Restore */}
      <div className="neu-raised drive-card">
        <div className="drive-card-head">
          <div className="drive-card-title">
            <History size={18} />
            Version History &amp; Verified Restore (last {MAX_VERSIONS_PER_FILE} versions)
          </div>
          <span className="drive-badge ok">
            <ShieldCheck size={13} />
            SHA-256 checked
          </span>
        </div>

        {trackedEntries.length === 0 ? (
          <div style={{ fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
            No backed-up files tracked yet. Choose a folder above to run your first incremental
            backup directly to Saved Messages.
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {trackedEntries.map(({ path, versions }) => (
              <div key={path} className="neu-pressed" style={{ padding: '10px 12px', borderRadius: 14 }}>
                <div style={{ fontWeight: 700, fontSize: '0.88rem', marginBottom: 6 }}>{path}</div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                  {versions.map((ver) => {
                    const rowKey = `${ver.relativePath}#v${ver.version}`;
                    const busy = restoringKey === rowKey;
                    return (
                      <div key={rowKey} className="neu-raised drive-version-row">
                        <div style={{ fontSize: '0.78rem', minWidth: 0 }}>
                          <strong>v{ver.version}</strong> · {formatBytes(ver.size)} ·{' '}
                          {ver.chunks.length} {ver.chunks.length === 1 ? 'part' : 'chunks'} ·{' '}
                          {formatDateTime(ver.uploadedAt)}
                          <div style={{ fontSize: '0.71rem', color: 'var(--text-secondary)' }}>
                            SHA-256: {ver.sha256.slice(0, 16)}…
                          </div>
                        </div>
                        <button
                          type="button"
                          className="neu-btn"
                          style={{ padding: '6px 12px', fontSize: '0.78rem' }}
                          disabled={busy}
                          onClick={() => void handleRestoreVersion(ver)}
                        >
                          {busy ? (
                            <Loader2 size={14} className="spin" />
                          ) : (
                            <RotateCcw size={14} />
                          )}
                          Restore
                        </button>
                      </div>
                    );
                  })}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Honest status card */}
      <div className="neu-pressed drive-card">
        <div className="drive-card-title">
          <AlertTriangle size={17} />
          Current Integration Status
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: '0.82rem' }}>
          <div>
            <CheckCircle2 size={14} style={{ verticalAlign: '-2px', marginRight: 6, color: 'var(--success)' }} />
            <strong>Web Backup &amp; Restore:</strong> Live against Telegram Saved Messages with
            incremental SHA-256 diff, chunking, 3× retry, last-5 versions, and verified restore.
          </div>
          <div>
            <AlertTriangle size={14} style={{ verticalAlign: '-2px', marginRight: 6, color: '#c27d0e' }} />
            <strong>Rust FUSE Daemon (<code>teledruvw-drive/</code>):</strong> Full crate + CI
            workflow built, including local-mirror backend, LRU cache, conflict copies, and SQLite
            queue. Native Telegram MTProto transport inside Rust is intentionally stubbed until
            compiled with credentials on Linux/CI (<code>cargo</code> is not installed in this
            sandbox).
          </div>
        </div>
      </div>
    </section>
  );
};
