import React, { useEffect, useRef, useState } from 'react';
import { Download, Loader2, Star, X } from 'lucide-react';
import { telegramService } from '../services/telegramService';
import type { CloudFileItem } from '../types';
import { formatBytes, formatDateTime, formatTelegramError } from '../utils/format';

interface VideoPlayerModalProps {
  item: CloudFileItem;
  starred: boolean;
  onToggleFavorite: (item: CloudFileItem) => void;
  onClose: () => void;
}

export const VideoPlayerModal: React.FC<VideoPlayerModalProps> = ({
  item,
  starred,
  onToggleFavorite,
  onClose,
}) => {
  const [blobUrl, setBlobUrl] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(0);
  const [total, setTotal] = useState(item.size);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const abortRef = useRef<AbortController | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    abortRef.current = controller;
    let createdUrl: string | null = null;
    setLoading(true);
    setError(null);
    setLoaded(0);
    setTotal(item.size);
    setBlobUrl(null);

    void telegramService
      .downloadFileBlob(
        item,
        (l, t) => {
          setLoaded(l);
          setTotal(t);
        },
        controller.signal,
      )
      .then(({ url }) => {
        if (controller.signal.aborted) {
          URL.revokeObjectURL(url);
          return;
        }
        createdUrl = url;
        setBlobUrl(url);
        setLoading(false);
      })
      .catch((err) => {
        if (controller.signal.aborted) return;
        setError(formatTelegramError(err));
        setLoading(false);
      });

    return () => {
      controller.abort();
      if (createdUrl) URL.revokeObjectURL(createdUrl);
    };
  }, [item]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const handleSave = () => {
    if (!blobUrl) return;
    const a = document.createElement('a');
    a.href = blobUrl;
    a.download = item.name;
    document.body.appendChild(a);
    a.click();
    a.remove();
  };

  const pct = total > 0 ? Math.min(100, Math.round((loaded / total) * 100)) : 0;

  return (
    <div
      className="modal-backdrop"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={`Playing ${item.name}`}
    >
      <div
        className="modal-card"
        style={{ maxWidth: 920, padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
          <div style={{ minWidth: 0 }}>
            <h2 className="truncate" style={{ margin: 0, fontSize: '1.05rem', fontWeight: 700 }}>
              {item.name}
            </h2>
            <div style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
              {formatBytes(item.size)} &middot; {formatDateTime(item.date)}
            </div>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
            <button
              type="button"
              className={`neu-icon-btn${starred ? ' active' : ''}`}
              onClick={() => onToggleFavorite(item)}
              aria-label={starred ? 'Remove from Favorites' : 'Add to Favorites'}
            >
              <Star size={17} fill={starred ? 'currentColor' : 'none'} />
            </button>
            {blobUrl && (
              <button type="button" className="neu-icon-btn" onClick={handleSave} aria-label="Save video">
                <Download size={17} />
              </button>
            )}
            <button type="button" className="neu-icon-btn" onClick={onClose} aria-label="Close video player">
              <X size={18} />
            </button>
          </div>
        </div>

        <div
          style={{
            width: '100%',
            aspectRatio: '16 / 9',
            borderRadius: 16,
            overflow: 'hidden',
            background: '#000',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          {loading ? (
            <div style={{ width: 'min(320px, 85%)', textAlign: 'center', color: '#fff', display: 'flex', flexDirection: 'column', gap: 12, alignItems: 'center' }}>
              <Loader2 size={32} className="spin" />
              <div style={{ fontSize: '0.92rem', fontWeight: 600 }}>Preparing video...</div>
              <div className="progress-track">
                <div className="progress-fill" style={{ width: `${pct}%` }} />
              </div>
              <div className="mono" style={{ fontSize: '0.76rem', color: 'rgba(255,255,255,0.75)' }}>
                {formatBytes(loaded)} {total > 0 ? `/ ${formatBytes(total)} (${pct}%)` : ''}
              </div>
              <button
                type="button"
                className="neu-btn"
                onClick={() => {
                  abortRef.current?.abort();
                  onClose();
                }}
                style={{ minHeight: 38, fontSize: '0.82rem' }}
              >
                Cancel
              </button>
            </div>
          ) : error ? (
            <div style={{ padding: 20, textAlign: 'center', color: '#fff', maxWidth: 380 }}>
              <p style={{ margin: '0 0 12px', color: '#ff8a93', fontSize: '0.9rem' }}>{error}</p>
              <button type="button" className="neu-btn" onClick={onClose}>
                Close
              </button>
            </div>
          ) : blobUrl ? (
            <video
              src={blobUrl}
              controls
              autoPlay
              playsInline
              style={{ width: '100%', height: '100%', objectFit: 'contain' }}
            />
          ) : null}
        </div>
      </div>
    </div>
  );
};
