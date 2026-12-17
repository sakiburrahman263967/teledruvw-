import React, { useEffect, useState } from 'react';
import { FolderPlus, Loader2, Radio, Users, X } from 'lucide-react';

interface CreateFolderModalProps {
  onClose: () => void;
  onCreate: (title: string, isChannel: boolean) => Promise<void>;
}

export const CreateFolderModal: React.FC<CreateFolderModalProps> = ({ onClose, onCreate }) => {
  const [title, setTitle] = useState('');
  const [isChannel, setIsChannel] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !busy) onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [busy, onClose]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = title.trim();
    if (!cleaned) {
      setError('Please enter a folder name.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await onCreate(cleaned, isChannel);
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create folder.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={() => !busy && onClose()} role="dialog" aria-modal="true" aria-label="Create new folder">
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 16 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <FolderPlus size={20} style={{ color: 'var(--water-primary)' }} />
            <h2 style={{ margin: 0, fontSize: '1.12rem', fontWeight: 700 }}>New Cloud Folder</h2>
          </div>
          <button type="button" className="neu-icon-btn" onClick={onClose} disabled={busy} aria-label="Close">
            <X size={18} />
          </button>
        </div>

        <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div>
            <label htmlFor="folder-name-input" style={{ display: 'block', fontSize: '0.84rem', fontWeight: 600, marginBottom: 8, color: 'var(--text-secondary)' }}>
              Folder name
            </label>
            <div className="neu-input-wrap">
              <input
                id="folder-name-input"
                className="neu-input"
                type="text"
                placeholder="e.g. Photos 2026, Work Docs"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                maxLength={128}
                autoFocus
                disabled={busy}
              />
            </div>
          </div>

          <div>
            <div style={{ fontSize: '0.84rem', fontWeight: 600, marginBottom: 8, color: 'var(--text-secondary)' }}>
              Telegram storage type
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              <button
                type="button"
                className={isChannel ? 'neu-chip active' : 'neu-chip'}
                onClick={() => setIsChannel(true)}
                disabled={busy}
                style={{ justifyContent: 'center', minHeight: 46, borderRadius: 14 }}
              >
                <Radio size={16} />
                Private Channel
              </button>
              <button
                type="button"
                className={!isChannel ? 'neu-chip active' : 'neu-chip'}
                onClick={() => setIsChannel(false)}
                disabled={busy}
                style={{ justifyContent: 'center', minHeight: 46, borderRadius: 14 }}
              >
                <Users size={16} />
                Private Group
              </button>
            </div>
            <p style={{ margin: '8px 0 0', fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.4 }}>
              Creates a private {isChannel ? 'channel' : 'supergroup'} on your Telegram account and pins it to My Folders.
            </p>
          </div>

          {error && (
            <div className="neu-pressed" style={{ padding: '10px 12px', color: 'var(--danger)', fontSize: '0.85rem', fontWeight: 500 }}>
              {error}
            </div>
          )}

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 4 }}>
            <button type="button" className="neu-btn" onClick={onClose} disabled={busy}>
              Cancel
            </button>
            <button type="submit" className="neu-btn neu-btn-accent" disabled={busy || !title.trim()}>
              {busy ? <Loader2 size={16} className="spin" /> : <FolderPlus size={16} />}
              {busy ? 'Creating...' : 'Create Folder'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
