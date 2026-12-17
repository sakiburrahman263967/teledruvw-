import React, { useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  RotateCcw,
  SkipForward,
  Upload,
  X,
} from 'lucide-react';
import type { DuplicateDecision, DuplicatePromptState, FolderUploadSummary } from '../types';
import { formatBytes } from '../utils/format';

interface DuplicatePromptModalProps {
  prompt: DuplicatePromptState;
  onDecide: (decision: DuplicateDecision, applyToAll: boolean) => void;
}

export const DuplicatePromptModal: React.FC<DuplicatePromptModalProps> = ({
  prompt,
  onDecide,
}) => {
  const [applyToAll, setApplyToAll] = useState(false);

  return (
    <div
      className="modal-backdrop"
      style={{ zIndex: 80 }}
      role="dialog"
      aria-modal="true"
      aria-label="Duplicate file found"
    >
      <div className="modal-card" style={{ maxWidth: 440, display: 'flex', flexDirection: 'column', gap: 14 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <Copy size={20} style={{ color: 'var(--warning)' }} />
          <h2 style={{ margin: 0, fontSize: '1.08rem', fontWeight: 700 }}>File already exists</h2>
        </div>

        <p style={{ margin: 0, fontSize: '0.86rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
          A file named <strong style={{ color: 'var(--text-primary)' }}>{prompt.fileName}</strong> already exists in{' '}
          <strong style={{ color: 'var(--text-primary)' }}>{prompt.destinationTitle}</strong>.
        </p>

        <div className="neu-pressed" style={{ padding: '10px 12px', fontSize: '0.78rem' }}>
          <div className="mono truncate" title={prompt.relativePath} style={{ fontWeight: 600 }}>
            {prompt.relativePath}
          </div>
          <div style={{ color: 'var(--text-secondary)', marginTop: 2 }}>{formatBytes(prompt.fileSize)}</div>
        </div>

        <label
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 8,
            fontSize: '0.84rem',
            cursor: 'pointer',
            userSelect: 'none',
          }}
        >
          <input
            type="checkbox"
            checked={applyToAll}
            onChange={(e) => setApplyToAll(e.target.checked)}
            style={{ width: 17, height: 17, accentColor: 'var(--water-primary)', cursor: 'pointer' }}
          />
          <span>Apply to all remaining duplicates in this upload</span>
        </label>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10 }}>
          <button type="button" className="neu-btn" onClick={() => onDecide('skip', applyToAll)}>
            <SkipForward size={15} /> Skip
          </button>
          <button type="button" className="neu-btn neu-btn-accent" onClick={() => onDecide('upload', applyToAll)}>
            <Upload size={15} /> Upload anyway
          </button>
        </div>
      </div>
    </div>
  );
};

interface FolderUploadCompleteModalProps {
  summary: FolderUploadSummary;
  onRetryFailed: () => void;
  onClose: () => void;
}

export const FolderUploadCompleteModal: React.FC<FolderUploadCompleteModalProps> = ({
  summary,
  onRetryFailed,
  onClose,
}) => {
  const hasFailures = summary.failed > 0;

  return (
    <div
      className="modal-backdrop"
      style={{ zIndex: 75 }}
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Folder upload complete"
    >
      <div
        className="modal-card"
        style={{ maxWidth: 480, display: 'flex', flexDirection: 'column', gap: 14 }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            {hasFailures ? (
              <AlertTriangle size={22} style={{ color: 'var(--warning)' }} />
            ) : (
              <CheckCircle2 size={22} style={{ color: 'var(--success)' }} />
            )}
            <h2 style={{ margin: 0, fontSize: '1.1rem', fontWeight: 700 }}>
              {hasFailures ? 'Folder upload finished with errors' : 'Folder upload complete'}
            </h2>
          </div>
          <button type="button" className="neu-icon-btn" onClick={onClose} aria-label="Close">
            <X size={18} />
          </button>
        </div>

        <div style={{ fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
          <strong style={{ color: 'var(--text-primary)' }}>{summary.label}</strong> &middot;{' '}
          {formatBytes(summary.totalBytesUploaded)} uploaded
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10, textAlign: 'center' }}>
          <div className="neu-pressed" style={{ padding: '12px 8px' }}>
            <div style={{ fontSize: '1.35rem', fontWeight: 700, color: 'var(--success)' }}>{summary.uploaded}</div>
            <div style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', fontWeight: 600 }}>Uploaded</div>
          </div>
          <div className="neu-pressed" style={{ padding: '12px 8px' }}>
            <div style={{ fontSize: '1.35rem', fontWeight: 700, color: 'var(--warning)' }}>{summary.skipped}</div>
            <div style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', fontWeight: 600 }}>Skipped</div>
          </div>
          <div className="neu-pressed" style={{ padding: '12px 8px' }}>
            <div style={{ fontSize: '1.35rem', fontWeight: 700, color: hasFailures ? 'var(--danger)' : 'var(--text-secondary)' }}>
              {summary.failed}
            </div>
            <div style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', fontWeight: 600 }}>Failed</div>
          </div>
        </div>

        {summary.createdGroups.length > 0 && (
          <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.4 }}>
            Created groups: <strong style={{ color: 'var(--text-primary)' }}>{summary.createdGroups.join(', ')}</strong>
          </div>
        )}

        {summary.issues.length > 0 && (
          <div className="neu-pressed" style={{ padding: '10px 12px', maxHeight: 160, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ fontSize: '0.74rem', fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-secondary)' }}>
              Details ({summary.issues.length})
            </div>
            {summary.issues.map((issue, idx) => (
              <div key={`${issue.relativePath}_${idx}`} style={{ fontSize: '0.76rem', lineHeight: 1.35 }}>
                <div className="mono truncate" style={{ fontWeight: 600 }} title={issue.relativePath}>
                  {issue.relativePath}
                </div>
                <div style={{ color: issue.status === 'failed' ? 'var(--danger)' : 'var(--text-secondary)' }}>
                  {issue.reason}
                </div>
              </div>
            ))}
          </div>
        )}

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10 }}>
          {hasFailures && (
            <button type="button" className="neu-btn" onClick={onRetryFailed}>
              <RotateCcw size={15} /> Retry failed ({summary.failed})
            </button>
          )}
          <button type="button" className="neu-btn neu-btn-accent" onClick={onClose}>
            Done
          </button>
        </div>
      </div>
    </div>
  );
};
