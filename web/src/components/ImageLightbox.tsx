import React, { useEffect, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Download,
  Loader2,
  RotateCcw,
  Star,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { telegramService } from '../services/telegramService';
import type { CloudFileItem } from '../types';
import { formatBytes, formatDateTime, formatTelegramError } from '../utils/format';

interface ImageLightboxProps {
  images: CloudFileItem[];
  index: number;
  isFavorite: (key: string) => boolean;
  onChangeIndex: (nextIndex: number) => void;
  onToggleFavorite: (item: CloudFileItem) => void;
  onDownload: (item: CloudFileItem) => void;
  onClose: () => void;
}

export const ImageLightbox: React.FC<ImageLightboxProps> = ({
  images,
  index,
  isFavorite,
  onChangeIndex,
  onToggleFavorite,
  onDownload,
  onClose,
}) => {
  const item = images[index];
  const [blobUrl, setBlobUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [zoom, setZoom] = useState(1);

  useEffect(() => {
    if (!item) return;
    const controller = new AbortController();
    let createdUrl: string | null = null;
    setLoading(true);
    setError(null);
    setBlobUrl(null);
    setZoom(1);

    void telegramService
      .downloadFileBlob(item, undefined, controller.signal)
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
      else if (e.key === 'ArrowLeft' && index > 0) onChangeIndex(index - 1);
      else if (e.key === 'ArrowRight' && index < images.length - 1) onChangeIndex(index + 1);
      else if (e.key === '+' || e.key === '=') setZoom((z) => Math.min(4, Number((z + 0.5).toFixed(2))));
      else if (e.key === '-') setZoom((z) => Math.max(0.5, Number((z - 0.5).toFixed(2))));
      else if (e.key === '0') setZoom(1);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [index, images.length, onChangeIndex, onClose]);

  if (!item) return null;
  const starred = isFavorite(item.key);
  const hasPrev = index > 0;
  const hasNext = index < images.length - 1;

  return (
    <div
      className="modal-backdrop"
      style={{ background: 'rgba(6, 9, 14, 0.94)', flexDirection: 'column', padding: 14 }}
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={`Viewing ${item.name}`}
    >
      {/* Top toolbar */}
      <div
        style={{
          width: '100%',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 12,
          color: '#fff',
          zIndex: 2,
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ minWidth: 0 }}>
          <div className="truncate" style={{ fontWeight: 600, fontSize: '0.96rem' }}>
            {item.name}
          </div>
          <div style={{ fontSize: '0.76rem', color: 'rgba(255,255,255,0.72)' }}>
            {index + 1} / {images.length} &middot; {formatBytes(item.size)} &middot; {formatDateTime(item.date)}
          </div>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => setZoom((z) => Math.max(0.5, Number((z - 0.5).toFixed(2))))}
            aria-label="Zoom out"
          >
            <ZoomOut size={17} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => setZoom(1)}
            aria-label="Reset zoom"
          >
            <RotateCcw size={16} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => setZoom((z) => Math.min(4, Number((z + 0.5).toFixed(2))))}
            aria-label="Zoom in"
          >
            <ZoomIn size={17} />
          </button>
          <button
            type="button"
            className={`neu-icon-btn${starred ? ' active' : ''}`}
            onClick={() => onToggleFavorite(item)}
            aria-label={starred ? 'Remove from Favorites' : 'Add to Favorites'}
          >
            <Star size={17} fill={starred ? 'currentColor' : 'none'} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => onDownload(item)}
            aria-label="Download image"
          >
            <Download size={17} />
          </button>
          <button type="button" className="neu-icon-btn" onClick={onClose} aria-label="Close viewer">
            <X size={18} />
          </button>
        </div>
      </div>

      {/* Image stage */}
      <div
        style={{
          position: 'relative',
          flex: 1,
          width: '100%',
          minHeight: 0,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          overflow: 'auto',
          marginTop: 10,
        }}
        onClick={(e) => e.stopPropagation()}
      >
        {hasPrev && (
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => onChangeIndex(index - 1)}
            aria-label="Previous image"
            style={{ position: 'fixed', left: 16, top: '50%', transform: 'translateY(-50%)', zIndex: 3 }}
          >
            <ChevronLeft size={22} />
          </button>
        )}

        {loading ? (
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10, color: '#fff' }}>
            <Loader2 size={34} className="spin" />
            <span style={{ fontSize: '0.88rem', color: 'rgba(255,255,255,0.8)' }}>Loading full resolution...</span>
          </div>
        ) : error ? (
          <div className="modal-card" style={{ maxWidth: 380, textAlign: 'center' }}>
            <p style={{ margin: '0 0 12px', color: 'var(--danger)', fontSize: '0.9rem' }}>{error}</p>
            <button type="button" className="neu-btn" onClick={() => onDownload(item)}>
              <Download size={16} /> Download instead
            </button>
          </div>
        ) : blobUrl ? (
          <img
            src={blobUrl}
            alt={item.name}
            onDoubleClick={() => setZoom((z) => (z === 1 ? 2 : 1))}
            style={{
              maxWidth: zoom === 1 ? '100%' : 'none',
              maxHeight: zoom === 1 ? '100%' : 'none',
              transform: `scale(${zoom})`,
              transformOrigin: 'center center',
              transition: 'transform 0.16s ease',
              borderRadius: 10,
              cursor: zoom === 1 ? 'zoom-in' : 'zoom-out',
              objectFit: 'contain',
              userSelect: 'none',
            }}
          />
        ) : null}

        {hasNext && (
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => onChangeIndex(index + 1)}
            aria-label="Next image"
            style={{ position: 'fixed', right: 16, top: '50%', transform: 'translateY(-50%)', zIndex: 3 }}
          >
            <ChevronRight size={22} />
          </button>
        )}
      </div>

      {item.caption && (
        <div
          style={{
            marginTop: 8,
            maxWidth: 720,
            color: 'rgba(255,255,255,0.86)',
            fontSize: '0.86rem',
            textAlign: 'center',
            lineHeight: 1.4,
          }}
          onClick={(e) => e.stopPropagation()}
        >
          {item.caption}
        </div>
      )}
    </div>
  );
};
