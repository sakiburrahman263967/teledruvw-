import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  File,
  FileText,
  Film,
  FolderUp,
  Image as ImageIcon,
  MessageSquareText,
  Music,
  Upload,
  Users,
  X,
  type LucideIcon,
} from 'lucide-react';
import type {
  DialogSummary,
  FileCategory,
  FolderStructureMode,
  FolderUploadConfig,
  ScannedFolderBatch,
} from '../types';
import { getTelegramMaxFileBytes } from '../utils/folderScan';
import { formatBytes } from '../utils/format';

interface FolderUploadSummaryModalProps {
  batch: ScannedFolderBatch;
  dialogs: DialogSummary[];
  myFolderIds: Set<string>;
  savedMessagesId: string;
  defaultChatId: string;
  isPremium?: boolean;
  onCancel: () => void;
  onStart: (config: FolderUploadConfig) => void;
}

const CATEGORY_META: Array<{
  id: Exclude<FileCategory, 'all'>;
  label: string;
  color: string;
  icon: LucideIcon;
}> = [
  { id: 'images', label: 'Images', color: 'var(--water-primary)', icon: ImageIcon },
  { id: 'videos', label: 'Videos', color: '#e59842', icon: Film },
  { id: 'audio', label: 'Audio', color: '#26b89f', icon: Music },
  { id: 'docs', label: 'Docs', color: '#8b5cf6', icon: FileText },
  { id: 'other', label: 'Other', color: 'var(--text-secondary)', icon: File },
];

export const FolderUploadSummaryModal: React.FC<FolderUploadSummaryModalProps> = ({
  batch,
  dialogs,
  myFolderIds,
  savedMessagesId,
  defaultChatId,
  isPremium,
  onCancel,
  onStart,
}) => {
  const [destinationChatId, setDestinationChatId] = useState<string>(defaultChatId || savedMessagesId);
  const [structureMode, setStructureMode] = useState<FolderStructureMode>('caption-path');
  const [skipHidden, setSkipHidden] = useState(true);
  const [concurrency, setConcurrency] = useState<1 | 2 | 3>(2);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onCancel();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onCancel]);

  const maxBytes = getTelegramMaxFileBytes(isPremium);
  const limitLabel = isPremium ? '4 GB (Premium)' : '2 GB (4 GB with Premium)';

  const destinationGroups = useMemo(() => {
    const saved = dialogs.find((d) => d.id === savedMessagesId || d.kind === 'saved');
    const pinned = dialogs.filter(
      (d) => d.id !== saved?.id && myFolderIds.has(d.id),
    );
    const others = dialogs.filter(
      (d) => d.id !== saved?.id && !myFolderIds.has(d.id),
    );
    return { saved, pinned, others };
  }, [dialogs, myFolderIds, savedMessagesId]);

  const stats = useMemo(() => {
    let hiddenCount = 0;
    const included = batch.files.filter((f) => {
      if (f.isHidden) {
        hiddenCount += 1;
        if (skipHidden) return false;
      }
      return true;
    });

    const oversized = included.filter((f) => f.size > maxBytes);
    const empty = included.filter((f) => f.isEmpty);
    const uploadable = included.filter((f) => f.size <= maxBytes && !f.isEmpty);
    const totalSize = included.reduce((sum, f) => sum + f.size, 0);
    const uploadableSize = uploadable.reduce((sum, f) => sum + f.size, 0);

    const breakdown: Record<Exclude<FileCategory, 'all'>, { count: number; size: number }> = {
      images: { count: 0, size: 0 },
      videos: { count: 0, size: 0 },
      audio: { count: 0, size: 0 },
      docs: { count: 0, size: 0 },
      other: { count: 0, size: 0 },
    };
    for (const f of included) {
      breakdown[f.category].count += 1;
      breakdown[f.category].size += f.size;
    }

    const activeTopFolders = Array.from(
      new Set(uploadable.map((f) => f.topLevelFolder).filter(Boolean)),
    );
    const looseFilesCount = uploadable.filter((f) => !f.topLevelFolder).length;

    return {
      hiddenCount,
      includedCount: included.length,
      totalSize,
      oversized,
      empty,
      uploadableCount: uploadable.length,
      uploadableSize,
      breakdown,
      activeTopFolders,
      looseFilesCount,
    };
  }, [batch.files, maxBytes, skipHidden]);

  const selectedChatTitle = useMemo(() => {
    if (destinationChatId === savedMessagesId) return 'Saved Messages';
    return dialogs.find((d) => d.id === destinationChatId)?.title ?? 'Saved Messages';
  }, [destinationChatId, dialogs, savedMessagesId]);

  const handleConfirm = () => {
    if (stats.uploadableCount === 0 && stats.oversized.length === 0 && stats.empty.length === 0) {
      return;
    }
    onStart({
      destinationChatId: destinationChatId || savedMessagesId,
      destinationChatTitle: selectedChatTitle,
      structureMode,
      skipHidden,
      concurrency,
    });
  };

  return (
    <div
      className="modal-backdrop"
      onClick={onCancel}
      role="dialog"
      aria-modal="true"
      aria-label="Folder upload summary"
    >
      <div
        className="modal-card"
        style={{ maxWidth: 580, display: 'flex', flexDirection: 'column', gap: 16 }}
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
            <div className="brand-mark" style={{ width: 38, height: 38, borderRadius: 12 }}>
              <FolderUp size={20} />
            </div>
            <div style={{ minWidth: 0 }}>
              <h2 className="truncate" style={{ margin: 0, fontSize: '1.12rem', fontWeight: 700 }}>
                Upload Folder: {batch.rootLabel}
              </h2>
              <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                {stats.includedCount} {stats.includedCount === 1 ? 'file' : 'files'} &middot;{' '}
                {formatBytes(stats.totalSize)}
                {skipHidden && stats.hiddenCount > 0 ? ` · ${stats.hiddenCount} hidden excluded` : ''}
              </div>
            </div>
          </div>
          <button type="button" className="neu-icon-btn" onClick={onCancel} aria-label="Close">
            <X size={18} />
          </button>
        </div>

        {/* File-type breakdown */}
        <div className="neu-pressed" style={{ padding: '12px 14px' }}>
          <div style={{ fontSize: '0.76rem', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.04em', color: 'var(--text-secondary)', marginBottom: 8 }}>
            File breakdown
          </div>
          {stats.includedCount === 0 ? (
            <div style={{ fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
              No files remaining to upload{stats.hiddenCount > 0 ? ' (all files are hidden)' : ''}.
            </div>
          ) : (
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
              {CATEGORY_META.filter((c) => stats.breakdown[c.id].count > 0).map((cat) => {
                const Icon = cat.icon;
                const info = stats.breakdown[cat.id];
                return (
                  <span
                    key={cat.id}
                    className="neu-raised-sm"
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 6,
                      padding: '5px 10px',
                      borderRadius: 999,
                      fontSize: '0.78rem',
                      fontWeight: 600,
                    }}
                  >
                    <span style={{ color: cat.color, display: 'inline-flex' }}>
                      <Icon size={14} />
                    </span>
                    <span>
                      {cat.label}: {info.count}
                    </span>
                    <span style={{ color: 'var(--text-secondary)', fontWeight: 500 }}>
                      ({formatBytes(info.size)})
                    </span>
                  </span>
                );
              })}
            </div>
          )}
        </div>

        {/* Oversized files warning */}
        {stats.oversized.length > 0 && (
          <div
            className="neu-pressed"
            role="alert"
            style={{
              padding: '12px 14px',
              borderColor: 'var(--warning)',
              borderWidth: 1,
              display: 'flex',
              flexDirection: 'column',
              gap: 6,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, color: 'var(--warning)', fontWeight: 700, fontSize: '0.86rem' }}>
              <AlertTriangle size={17} />
              <span>
                {stats.oversized.length} oversized {stats.oversized.length === 1 ? 'file' : 'files'} will be skipped
              </span>
            </div>
            <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.4 }}>
              Telegram&apos;s per-file limit is <strong>{limitLabel}</strong>. The following {stats.oversized.length === 1 ? 'file exceeds' : 'files exceed'} the limit and will be skipped automatically:
            </div>
            <div style={{ maxHeight: 96, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 3 }}>
              {stats.oversized.map((f) => (
                <div key={f.id} className="mono truncate" style={{ fontSize: '0.74rem', color: 'var(--text-primary)' }} title={f.relativePath}>
                  &bull; {f.relativePath} ({formatBytes(f.size)})
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Empty files note */}
        {stats.empty.length > 0 && (
          <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
            Note: {stats.empty.length} empty (0 B) {stats.empty.length === 1 ? 'file' : 'files'} will be skipped because Telegram rejects 0-byte uploads.
          </div>
        )}

        {/* Destination chat */}
        <div>
          <label
            htmlFor="folder-dest-select"
            style={{ display: 'block', fontSize: '0.82rem', fontWeight: 600, color: 'var(--text-secondary)', marginBottom: 6 }}
          >
            {structureMode === 'group-per-folder'
              ? 'Fallback chat (for loose root files)'
              : 'Destination chat'}
          </label>
          <select
            id="folder-dest-select"
            className="neu-select"
            value={destinationChatId}
            onChange={(e) => setDestinationChatId(e.target.value)}
          >
            <option value={savedMessagesId}>Saved Messages</option>
            {destinationGroups.pinned.length > 0 && (
              <optgroup label="My Folders">
                {destinationGroups.pinned.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.title}
                  </option>
                ))}
              </optgroup>
            )}
            {destinationGroups.others.length > 0 && (
              <optgroup label="All Groups & Chats">
                {destinationGroups.others.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.title}
                  </option>
                ))}
              </optgroup>
            )}
          </select>
        </div>

        {/* Preserve structure option */}
        <div>
          <div style={{ fontSize: '0.82rem', fontWeight: 600, color: 'var(--text-secondary)', marginBottom: 8 }}>
            Folder structure
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <button
              type="button"
              className={`neu-option-card${structureMode === 'caption-path' ? ' active' : ''}`}
              onClick={() => setStructureMode('caption-path')}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 7, fontWeight: 700, fontSize: '0.84rem' }}>
                <MessageSquareText size={16} />
                <span>Path in caption</span>
              </div>
              <div style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', lineHeight: 1.38 }}>
                Upload all files to <strong>{selectedChatTitle}</strong> and save each relative path in its caption.
              </div>
            </button>

            <button
              type="button"
              className={`neu-option-card${structureMode === 'group-per-folder' ? ' active' : ''}`}
              onClick={() => setStructureMode('group-per-folder')}
              disabled={batch.topLevelFolders.length === 0}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: 7, fontWeight: 700, fontSize: '0.84rem' }}>
                <Users size={16} />
                <span>Group per folder</span>
              </div>
              <div style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', lineHeight: 1.38 }}>
                Reuse or create a private Telegram group per top-level folder
                {stats.activeTopFolders.length > 0 ? ` (${stats.activeTopFolders.length})` : ''}; nested paths go in captions.
              </div>
            </button>
          </div>
          {structureMode === 'group-per-folder' && stats.activeTopFolders.length > 0 && (
            <div style={{ marginTop: 6, fontSize: '0.75rem', color: 'var(--text-secondary)', lineHeight: 1.4 }}>
              Target groups: <strong>{stats.activeTopFolders.slice(0, 4).join(', ')}</strong>
              {stats.activeTopFolders.length > 4 ? ` +${stats.activeTopFolders.length - 4} more` : ''}.
              {stats.looseFilesCount > 0 ? ` ${stats.looseFilesCount} loose file(s) will upload to ${selectedChatTitle}.` : ''}
            </div>
          )}
        </div>

        {/* Hidden files + parallel speed */}
        <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
          <label
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 8,
              cursor: 'pointer',
              fontSize: '0.84rem',
              fontWeight: 500,
              userSelect: 'none',
            }}
          >
            <input
              type="checkbox"
              checked={skipHidden}
              onChange={(e) => setSkipHidden(e.target.checked)}
              style={{ width: 17, height: 17, accentColor: 'var(--water-primary)', cursor: 'pointer' }}
            />
            <span>
              Skip hidden files <span style={{ color: 'var(--text-secondary)', fontSize: '0.76rem' }}>({stats.hiddenCount} found)</span>
            </span>
          </label>

          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <span style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', fontWeight: 600 }}>Parallel:</span>
            {([1, 2, 3] as const).map((n) => (
              <button
                key={n}
                type="button"
                className={`neu-chip${concurrency === n ? ' active' : ''}`}
                onClick={() => setConcurrency(n)}
                style={{ minHeight: 30, padding: '0 10px', fontSize: '0.76rem' }}
              >
                {n === 1 ? '1 (Seq)' : `${n}x`}
              </button>
            ))}
          </div>
        </div>

        {/* Actions */}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 2 }}>
          <button type="button" className="neu-btn" onClick={onCancel}>
            Cancel
          </button>
          <button
            type="button"
            className="neu-btn neu-btn-accent"
            onClick={handleConfirm}
            disabled={stats.uploadableCount === 0}
          >
            <Upload size={16} />
            Start Upload ({stats.uploadableCount} &middot; {formatBytes(stats.uploadableSize)})
          </button>
        </div>
      </div>
    </div>
  );
};
