import React, { useEffect } from 'react';
import type { ContactItem, ToastKind } from '../types';
import { ContactChatPanel } from './ContactChatPanel';

interface ContactChatModalProps {
  contact: ContactItem;
  onClose: () => void;
  onToast: (kind: ToastKind, text: string) => void;
}

export const ContactChatModal: React.FC<ContactChatModalProps> = ({
  contact,
  onClose,
  onToast,
}) => {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  return (
    <div
      className="modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label={`Chat with ${contact.name}`}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="modal-card contact-chat-dialog">
        <ContactChatPanel
          contact={contact}
          variant="modal"
          onClose={onClose}
          onToast={onToast}
        />
      </div>
    </div>
  );
};
