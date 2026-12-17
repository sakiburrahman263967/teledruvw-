import React from 'react';
import { AlertCircle, CheckCircle2, Download, Trash2, Upload, X } from 'lucide-react';
import type { TransferItem } from '../types';
import { formatBytes } from '../utils/format';

interface TransferTrayProps {
  transfers: TransferItem[];
  hasAudioBar: boolean;
  onCancel: (id: string) => void;
  onDismiss: (id: string) => void;
  onClearFinished: () => void;
}

export const TransferTray: React.FC<TransferTrayProps> = ({
  transfers,
  hasAudioBar,
  onCancel,
  onDismiss,
  onClearFinished,
}) => {
  if (transfers.length === 0) return null;

  const hasFinished = transfers.some((t) => t.status !== 'active');

  return (
    <aside className={`transfer-tray${hasAudioBar ? ' above-audio' : ''}`} aria-label="File transfers">
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <span style={{ fontSize: '0.82rem', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.04em', color: 'var(--text-secondary)' }}>
          Transfers ({transfers.length})
        </span>
        {hasFinished && (
          <button
            type="button"
            onClick={onClearFinished}
            style={{
              border: 'none',
              background: 'transparent',
              color: 'var(--water-primary)',
              fontSize: '0.76rem',
              fontWeight: 600,
              cursor: 'pointer',
              display: 'inline-flex',
              alignItems: 'center',
              gap: 4,
            }}
          >
            <Trash2 size={13} /> Clear done
          </button>
        )}
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 10, maxHeight: 240, overflowY: 'auto' }}>
        {transfers.map((t) => {
          const pct = t.total > 0 ? Math.min(100, Math.round((t.loaded / t.total) * 100)) : 0;
          const DirIcon = t.direction === 'upload' ? Upload : Download;
          return (
            <div key={t.id} style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                {t.status === 'done' ? (
                  <CheckCircle2 size={16} style={{ color: 'var(--success)', flexShrink: 0 }} />
                ) : t.status === 'error' ? (
                  <AlertCircle size={16} style={{ color: 'var(--danger)', flexShrink: 0 }} />
                ) : (
                  <DirIcon size={16} style={{ color: 'var(--water-primary)', flexShrink: 0 }} />
                )}
                <div style={{ minWidth: 0, flex: 1 }}>
                  <div className="truncate" style={{ fontSize: '0.82rem', fontWeight: 600 }}>
                    {t.name}
                  </div>
                  <div style={{ fontSize: '0.72rem', color: t.status === 'error' ? 'var(--danger)' : 'var(--text-secondary)' }} className="truncate">
                    {t.status === 'active'
                      ? `${t.direction === 'upload' ? 'Uploading' : 'Downloading'} · ${formatBytes(t.loaded)}${t.total > 0 ? ` / ${formatBytes(t.total)} (${pct}%)` : ''}`
                      : t.status === 'done'
                        ? t.direction === 'upload'
                          ? 'Uploaded'
                          : 'Saved to device'
                        : t.status === 'cancelled'
                          ? 'Cancelled'
                          : t.error || 'Failed'}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => (t.status === 'active' ? onCancel(t.id) : onDismiss(t.id))}
                  aria-label={t.status === 'active' ? `Cancel ${t.name}` : `Dismiss ${t.name}`}
                  style={{
                    border: 'none',
                    background: 'transparent',
                    cursor: 'pointer',
                    color: 'var(--text-secondary)',
                    display: 'inline-flex',
                    padding: 4,
                  }}
                >
                  <X size={15} />
                </button>
              </div>
              {t.status === 'active' && (
                <div className="progress-track">
                  <div className="progress-fill" style={{ width: `${pct}%` }} />
                </div>
              )}
            </div>
          );
        })}
      </div>
    </aside>
  );
};
