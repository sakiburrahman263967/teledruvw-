import React from 'react';
import { AlertCircle, CheckCircle2, Info, X } from 'lucide-react';
import type { ToastMessage } from '../types';

interface ToastContainerProps {
  toasts: ToastMessage[];
  onDismiss: (id: string) => void;
}

export const ToastContainer: React.FC<ToastContainerProps> = ({ toasts, onDismiss }) => {
  if (toasts.length === 0) return null;

  return (
    <div className="toast-stack" role="status" aria-live="polite">
      {toasts.map((toast) => {
        const iconColor =
          toast.kind === 'error'
            ? 'var(--danger)'
            : toast.kind === 'success'
              ? 'var(--success)'
              : 'var(--water-primary)';
        const Icon =
          toast.kind === 'error'
            ? AlertCircle
            : toast.kind === 'success'
              ? CheckCircle2
              : Info;
        return (
          <div key={toast.id} className="toast-item">
            <Icon size={18} style={{ color: iconColor, flexShrink: 0 }} />
            <span style={{ flex: 1, lineHeight: 1.35 }}>{toast.text}</span>
            <button
              type="button"
              onClick={() => onDismiss(toast.id)}
              aria-label="Dismiss notification"
              style={{
                border: 'none',
                background: 'transparent',
                cursor: 'pointer',
                padding: 4,
                display: 'inline-flex',
                color: 'var(--text-secondary)',
              }}
            >
              <X size={16} />
            </button>
          </div>
        );
      })}
    </div>
  );
};
