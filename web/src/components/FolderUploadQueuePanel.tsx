import React, { useMemo, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Clock,
  FolderUp,
  Loader2,
  Pause,
  Play,
  RotateCcw,
  SkipForward,
  WifiOff,
  X,
  XCircle,
} from 'lucide-react';
import type { FolderQueueState, FolderUploadItem, FolderUploadItemStatus } from '../types';
import { formatBytes, formatDuration } from '../utils/format';

type StatusFilter = 'all' | FolderUploadItemStatus;

interface FolderUploadQueuePanelProps {
  visible: boolean;
  label: string;
  queueState: FolderQueueState;
  items: FolderUploadItem[];
  floodSecondsRemaining: number;
  hasAudioBar: boolean;
  onPause: () => void;
  onResume: () => void;
  onCancelAll: () => void;
  onRetryFailed: () => void;
  onDismiss: () => void;
}

const MAX_RENDERED_ROWS = 200;

export const FolderUploadQueuePanel: React.FC<FolderUploadQueuePanelProps> = ({
  visible,
  label,
  queueState,
  items,
  floodSecondsRemaining,
  hasAudioBar,
  onPause,
  onResume,
  onCancelAll,
  onRetryFailed,
  onDismiss,
}) => {
  const [collapsed, setCollapsed] = useState(false);
  const [filter, setFilter] = useState<StatusFilter>('all');

  const stats = useMemo(() => {
    let pending = 0;
    let uploading = 0;
    let done = 0;
    let skipped = 0;
    let failed = 0;
    let cancelled = 0;
    let totalBytes = 0;
    let loadedBytes = 0;
    const activeNames: string[] = [];

    for (const it of items) {
      if (it.status === 'pending') {
        pending += 1;
        totalBytes += it.size;
      } else if (it.status === 'uploading') {
        uploading += 1;
        totalBytes += it.size;
        loadedBytes += Math.min(it.loaded, it.size);
        activeNames.push(it.name);
      } else if (it.status === 'done') {
        done += 1;
        totalBytes += it.size;
        loadedBytes += it.size;
      } else if (it.status === 'failed') {
        failed += 1;
        totalBytes += it.size;
      } else if (it.status === 'skipped') {
        skipped += 1;
      } else if (it.status === 'cancelled') {
        cancelled += 1;
      }
    }

    const activeTotal = items.length - skipped;
    const pct =
      totalBytes > 0
        ? Math.min(100, Math.round((loadedBytes / totalBytes) * 100))
        : activeTotal === 0
          ? 100
          : 0;

    return {
      pending,
      uploading,
      done,
      skipped,
      failed,
      cancelled,
      activeTotal,
      totalBytes,
      loadedBytes,
      pct,
      activeNames,
    };
  }, [items]);

  const filteredItems = useMemo(() => {
    if (filter === 'all') return items;
    return items.filter((it) => it.status === filter);
  }, [items, filter]);

  if (!visible) return null;

  const isActive =
    queueState === 'running' ||
    queueState === 'paused' ||
    queueState === 'flood-wait' ||
    queueState === 'network-paused';

  const statusText =
    queueState === 'running'
      ? 'Uploading'
      : queueState === 'paused'
        ? 'Paused'
        : queueState === 'flood-wait'
          ? `Rate-limited · ${formatDuration(floodSecondsRemaining)}`
          : queueState === 'network-paused'
            ? 'Network paused'
            : queueState === 'done'
              ? 'Finished'
              : queueState === 'cancelled'
                ? 'Cancelled'
                : 'Idle';

  const statusColor =
    queueState === 'done'
      ? 'var(--success)'
      : queueState === 'flood-wait' || queueState === 'paused'
        ? 'var(--warning)'
        : queueState === 'network-paused' || queueState === 'cancelled'
          ? 'var(--danger)'
          : 'var(--water-primary)';

  const displayedItems = filteredItems.slice(0, MAX_RENDERED_ROWS);

  return (
    <aside
      className={`folder-queue-panel${hasAudioBar ? ' above-audio' : ''}`}
      aria-label="Folder upload queue"
    >
      {/* Header */}
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
          <FolderUp size={18} style={{ color: statusColor, flexShrink: 0 }} />
          <div style={{ minWidth: 0 }}>
            <div className="truncate" style={{ fontWeight: 700, fontSize: '0.88rem' }} title={label}>
              {label || 'Folder upload'}
            </div>
            <div style={{ fontSize: '0.73rem', color: statusColor, fontWeight: 600 }}>
              {statusText}
            </div>
          </div>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexShrink: 0 }}>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => setCollapsed((c) => !c)}
            aria-label={collapsed ? 'Expand upload queue' : 'Collapse upload queue'}
            style={{ width: 32, height: 32, minWidth: 32, minHeight: 32 }}
          >
            {collapsed ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={onDismiss}
            aria-label={isActive ? 'Cancel and close upload queue' : 'Close upload queue'}
            title={isActive ? 'Cancel and close' : 'Close'}
            style={{ width: 32, height: 32, minWidth: 32, minHeight: 32 }}
          >
            <X size={15} />
          </button>
        </div>
      </div>

      {/* Overall progress */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', fontSize: '0.75rem', color: 'var(--text-secondary)' }}>
          <span>
            <strong style={{ color: 'var(--text-primary)' }}>{stats.done}</strong> / {stats.activeTotal} files
            {stats.skipped > 0 ? ` · ${stats.skipped} skipped` : ''}
            {stats.failed > 0 ? ` · ${stats.failed} failed` : ''}
          </span>
          <span className="mono">
            {formatBytes(stats.loadedBytes)} / {formatBytes(stats.totalBytes)} ({stats.pct}%)
          </span>
        </div>
        <div className="progress-track">
          <div className="progress-fill" style={{ width: `${stats.pct}%` }} />
        </div>
        {queueState === 'running' && stats.activeNames.length > 0 && (
          <div className="truncate" style={{ fontSize: '0.73rem', color: 'var(--text-secondary)' }}>
            Current: {stats.activeNames.join(', ')}
          </div>
        )}
      </div>

      {/* Flood-wait banner */}
      {queueState === 'flood-wait' && (
        <div
          className="neu-pressed"
          role="status"
          style={{
            padding: '9px 11px',
            display: 'flex',
            alignItems: 'center',
            gap: 8,
            fontSize: '0.78rem',
            color: 'var(--warning)',
            fontWeight: 600,
          }}
        >
          <Clock size={16} style={{ flexShrink: 0 }} />
          <span>
            Telegram rate limit hit. Auto-resuming in{' '}
            <span className="mono">{formatDuration(floodSecondsRemaining)}</span>...
          </span>
        </div>
      )}

      {/* Network pause banner */}
      {queueState === 'network-paused' && (
        <div
          className="neu-pressed"
          role="alert"
          style={{
            padding: '9px 11px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 8,
            fontSize: '0.78rem',
            color: 'var(--danger)',
            fontWeight: 600,
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 7, minWidth: 0 }}>
            <WifiOff size={16} style={{ flexShrink: 0 }} />
            <span>Connection lost. Queue paused safely.</span>
          </div>
          <button
            type="button"
            className="neu-btn neu-btn-accent"
            onClick={onResume}
            style={{ minHeight: 30, padding: '0 10px', fontSize: '0.74rem', flexShrink: 0 }}
          >
            Retry
          </button>
        </div>
      )}

      {/* Controls */}
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
        {(queueState === 'running' || queueState === 'flood-wait') && (
          <button
            type="button"
            className="neu-btn"
            onClick={onPause}
            style={{ minHeight: 32, padding: '0 10px', fontSize: '0.76rem' }}
          >
            <Pause size={13} /> Pause
          </button>
        )}
        {(queueState === 'paused' || queueState === 'network-paused') && (
          <button
            type="button"
            className="neu-btn neu-btn-accent"
            onClick={onResume}
            style={{ minHeight: 32, padding: '0 10px', fontSize: '0.76rem' }}
          >
            <Play size={13} /> Resume
          </button>
        )}
        {stats.failed > 0 && queueState !== 'running' && (
          <button
            type="button"
            className="neu-btn"
            onClick={onRetryFailed}
            style={{ minHeight: 32, padding: '0 10px', fontSize: '0.76rem', color: 'var(--water-primary)' }}
          >
            <RotateCcw size={13} /> Retry failed ({stats.failed})
          </button>
        )}
        {isActive && (
          <button
            type="button"
            className="neu-btn neu-btn-danger"
            onClick={onCancelAll}
            style={{ minHeight: 32, padding: '0 10px', fontSize: '0.76rem', marginLeft: 'auto' }}
          >
            <XCircle size={13} /> Cancel all
          </button>
        )}
      </div>

      {/* Expanded per-file list */}
      {!collapsed && (
        <>
          <div style={{ display: 'flex', gap: 5, overflowX: 'auto', paddingBottom: 2 }}>
            {(
              [
                ['all', `All (${items.length})`],
                ['uploading', `Active (${stats.uploading})`],
                ['pending', `Pending (${stats.pending})`],
                ['done', `Done (${stats.done})`],
                ['skipped', `Skipped (${stats.skipped})`],
                ['failed', `Failed (${stats.failed})`],
              ] as Array<[StatusFilter, string]>
            )
              .filter(([id]) => {
                if (id === 'all') return true;
                if (id === 'uploading') return stats.uploading > 0;
                if (id === 'pending') return stats.pending > 0;
                if (id === 'done') return stats.done > 0;
                if (id === 'skipped') return stats.skipped > 0;
                if (id === 'failed') return stats.failed > 0;
                return false;
              })
              .map(([id, text]) => (
                <button
                  key={id}
                  type="button"
                  className={`neu-chip${filter === id ? ' active' : ''}`}
                  onClick={() => setFilter(id)}
                  style={{ minHeight: 26, padding: '0 9px', fontSize: '0.71rem' }}
                >
                  {text}
                </button>
              ))}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 7, maxHeight: 230, overflowY: 'auto', paddingRight: 2 }}>
            {displayedItems.map((it) => {
              const pct = it.total > 0 ? Math.min(100, Math.round((it.loaded / it.total) * 100)) : 0;
              return (
                <div key={it.id} style={{ display: 'flex', flexDirection: 'column', gap: 3 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
                    {it.status === 'done' ? (
                      <CheckCircle2 size={14} style={{ color: 'var(--success)', flexShrink: 0 }} />
                    ) : it.status === 'uploading' ? (
                      <Loader2 size={14} className="spin" style={{ color: 'var(--water-primary)', flexShrink: 0 }} />
                    ) : it.status === 'failed' ? (
                      <AlertCircle size={14} style={{ color: 'var(--danger)', flexShrink: 0 }} />
                    ) : it.status === 'skipped' ? (
                      <SkipForward size={14} style={{ color: 'var(--warning)', flexShrink: 0 }} />
                    ) : it.status === 'cancelled' ? (
                      <XCircle size={14} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                    ) : (
                      <Clock size={14} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                    )}
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div className="truncate" style={{ fontSize: '0.76rem', fontWeight: 600 }} title={it.relativePath}>
                        {it.relativePath}
                      </div>
                      {it.reason && (
                        <div
                          className="truncate"
                          style={{
                            fontSize: '0.69rem',
                            color: it.status === 'failed' ? 'var(--danger)' : 'var(--text-secondary)',
                          }}
                          title={it.reason}
                        >
                          {it.reason}
                        </div>
                      )}
                    </div>
                    <span className="mono" style={{ fontSize: '0.69rem', color: 'var(--text-secondary)', flexShrink: 0 }}>
                      {it.status === 'uploading' ? `${pct}%` : formatBytes(it.size)}
                    </span>
                  </div>
                  {it.status === 'uploading' && (
                    <div className="progress-track" style={{ height: 4 }}>
                      <div className="progress-fill" style={{ width: `${pct}%` }} />
                    </div>
                  )}
                </div>
              );
            })}
            {filteredItems.length > MAX_RENDERED_ROWS && (
              <div style={{ fontSize: '0.72rem', color: 'var(--text-secondary)', textAlign: 'center', padding: '4px 0' }}>
                Showing first {MAX_RENDERED_ROWS} of {filteredItems.length} files. Use the filter chips above to inspect failures or active items.
              </div>
            )}
          </div>
        </>
      )}
    </aside>
  );
};
