import React, { useEffect, useRef, useState } from 'react';
import {
  ListMusic,
  Loader2,
  Music,
  Pause,
  Play,
  SkipBack,
  SkipForward,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { telegramService } from '../services/telegramService';
import type { AudioPlayerState } from '../types';
import { formatDuration, formatTelegramError } from '../utils/format';

interface AudioPlayerBarProps {
  state: AudioPlayerState;
  onSelectIndex: (index: number) => void;
  onClose: () => void;
  onError: (message: string) => void;
}

export const AudioPlayerBar: React.FC<AudioPlayerBarProps> = ({
  state,
  onSelectIndex,
  onClose,
  onError,
}) => {
  const { current, playlist, index } = state;
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [blobUrl, setBlobUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadPct, setLoadPct] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [showQueue, setShowQueue] = useState(false);

  useEffect(() => {
    if (!current) {
      setBlobUrl(null);
      setPlaying(false);
      setCurrentTime(0);
      setDuration(0);
      return;
    }

    const controller = new AbortController();
    let createdUrl: string | null = null;
    setLoading(true);
    setLoadPct(0);
    setPlaying(false);
    setCurrentTime(0);
    setDuration(current.durationSec ?? 0);
    setBlobUrl(null);

    void telegramService
      .downloadFileBlob(
        current,
        (l, t) => {
          if (t > 0) setLoadPct(Math.min(100, Math.round((l / t) * 100)));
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
        setLoading(false);
        onError(`Audio error: ${formatTelegramError(err)}`);
      });

    return () => {
      controller.abort();
      if (createdUrl) URL.revokeObjectURL(createdUrl);
    };
  }, [current, onError]);

  useEffect(() => {
    const el = audioRef.current;
    if (!el || !blobUrl) return;
    el.src = blobUrl;
    void el.play().then(() => setPlaying(true)).catch(() => setPlaying(false));
  }, [blobUrl]);

  useEffect(() => {
    if (audioRef.current) {
      audioRef.current.muted = muted;
    }
  }, [muted]);

  if (!current) return null;

  const hasPrev = index > 0;
  const hasNext = index >= 0 && index < playlist.length - 1;

  const togglePlay = () => {
    const el = audioRef.current;
    if (!el || !blobUrl) return;
    if (el.paused) {
      void el.play().then(() => setPlaying(true)).catch(() => undefined);
    } else {
      el.pause();
      setPlaying(false);
    }
  };

  return (
    <div className="audio-bar-wrap">
      <div style={{ position: 'relative', width: '100%', maxWidth: 980, pointerEvents: 'none' }}>
        {showQueue && (
          <div
            className="neu-raised"
            style={{
              pointerEvents: 'auto',
              position: 'absolute',
              right: 0,
              bottom: 'calc(100% + 10px)',
              width: 'min(360px, 100%)',
              maxHeight: 280,
              overflowY: 'auto',
              padding: 12,
              background: 'var(--neu-high)',
              display: 'flex',
              flexDirection: 'column',
              gap: 6,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 4px 4px' }}>
              <span style={{ fontSize: '0.8rem', fontWeight: 700, color: 'var(--text-secondary)', textTransform: 'uppercase' }}>
                Playlist ({playlist.length})
              </span>
              <button
                type="button"
                onClick={() => setShowQueue(false)}
                aria-label="Close playlist"
                style={{ border: 'none', background: 'transparent', cursor: 'pointer', color: 'var(--text-secondary)', padding: 2 }}
              >
                <X size={15} />
              </button>
            </div>
            {playlist.map((track, idx) => (
              <button
                key={track.key}
                type="button"
                onClick={() => onSelectIndex(idx)}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 8,
                  padding: '8px 10px',
                  borderRadius: 12,
                  border: 'none',
                  background: idx === index ? 'rgba(74, 144, 226, 0.16)' : 'transparent',
                  color: idx === index ? 'var(--water-primary)' : 'var(--text-primary)',
                  textAlign: 'left',
                  cursor: 'pointer',
                  fontSize: '0.83rem',
                  fontWeight: idx === index ? 700 : 500,
                }}
              >
                <Music size={14} style={{ flexShrink: 0 }} />
                <span className="truncate" style={{ flex: 1 }}>
                  {track.name}
                </span>
                {track.durationSec ? (
                  <span className="mono" style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>
                    {formatDuration(track.durationSec)}
                  </span>
                ) : null}
              </button>
            ))}
          </div>
        )}

        <div className="audio-bar">
          <audio
            ref={audioRef}
            onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
            onLoadedMetadata={(e) => {
              if (Number.isFinite(e.currentTarget.duration)) {
                setDuration(e.currentTarget.duration);
              }
            }}
            onPlay={() => setPlaying(true)}
            onPause={() => setPlaying(false)}
            onEnded={() => {
              if (hasNext) onSelectIndex(index + 1);
              else setPlaying(false);
            }}
          />

          <div
            className="avatar"
            style={{ width: 40, height: 40, borderRadius: 12, background: 'linear-gradient(135deg, #26b89f, #4a90e2)' }}
          >
            <Music size={18} />
          </div>

          <div style={{ minWidth: 0, flex: 1, display: 'flex', flexDirection: 'column', gap: 4 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
              <span className="truncate" style={{ fontWeight: 600, fontSize: '0.86rem' }} title={current.name}>
                {current.name}
              </span>
              <span className="mono" style={{ fontSize: '0.72rem', color: 'var(--text-secondary)', flexShrink: 0 }}>
                {loading ? `Loading ${loadPct}%` : `${formatDuration(currentTime)} / ${formatDuration(duration)}`}
              </span>
            </div>

            {loading ? (
              <div className="progress-track">
                <div className="progress-fill" style={{ width: `${loadPct}%` }} />
              </div>
            ) : (
              <input
                type="range"
                className="range-slider"
                min={0}
                max={duration || 1}
                step={0.25}
                value={Math.min(currentTime, duration || 1)}
                onChange={(e) => {
                  const next = Number(e.target.value);
                  setCurrentTime(next);
                  if (audioRef.current) audioRef.current.currentTime = next;
                }}
                aria-label="Seek audio position"
              />
            )}
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0 }}>
            <button
              type="button"
              className="neu-icon-btn"
              onClick={() => hasPrev && onSelectIndex(index - 1)}
              disabled={!hasPrev}
              aria-label="Previous track"
              style={{ width: 36, height: 36, minWidth: 36, minHeight: 36 }}
            >
              <SkipBack size={16} />
            </button>
            <button
              type="button"
              className="neu-icon-btn"
              onClick={togglePlay}
              disabled={loading || !blobUrl}
              aria-label={playing ? 'Pause' : 'Play'}
              style={{ background: 'linear-gradient(135deg, var(--water-primary), var(--water-deep))', color: '#fff', border: 'none' }}
            >
              {loading ? <Loader2 size={18} className="spin" /> : playing ? <Pause size={18} /> : <Play size={18} style={{ marginLeft: 2 }} />}
            </button>
            <button
              type="button"
              className="neu-icon-btn"
              onClick={() => hasNext && onSelectIndex(index + 1)}
              disabled={!hasNext}
              aria-label="Next track"
              style={{ width: 36, height: 36, minWidth: 36, minHeight: 36 }}
            >
              <SkipForward size={16} />
            </button>
            <button
              type="button"
              className="neu-icon-btn"
              onClick={() => setMuted((m) => !m)}
              aria-label={muted ? 'Unmute' : 'Mute'}
              style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
            >
              {muted ? <VolumeX size={15} /> : <Volume2 size={15} />}
            </button>
            {playlist.length > 1 && (
              <button
                type="button"
                className={`neu-icon-btn${showQueue ? ' active' : ''}`}
                onClick={() => setShowQueue((q) => !q)}
                aria-label="Toggle playlist"
                style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
              >
                <ListMusic size={15} />
              </button>
            )}
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onClose}
              aria-label="Close audio player"
              style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
            >
              <X size={15} />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
