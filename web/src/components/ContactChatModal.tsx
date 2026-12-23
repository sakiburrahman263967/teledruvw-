import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  ExternalLink,
  Loader2,
  MessageSquare,
  Phone,
  RefreshCw,
  Send,
  X,
} from 'lucide-react';
import type { ChatMessageItem, ContactItem, ResolvedContactPeer, ToastKind } from '../types';
import { telegramService } from '../services/telegramService';
import { formatDialogTime, formatTelegramError, getInitials } from '../utils/format';
import { buildTelegramUrl, buildWhatsAppUrl } from '../utils/vcard';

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
  const [peer, setPeer] = useState<ResolvedContactPeer | null>(null);
  const [messages, setMessages] = useState<ChatMessageItem[]>([]);
  const [draft, setDraft] = useState('');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [sending, setSending] = useState(false);
  const [notFound, setNotFound] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const bottomRef = useRef<HTMLDivElement | null>(null);
  const pollRef = useRef<number | null>(null);

  const scrollToBottom = useCallback(() => {
    window.requestAnimationFrame(() => {
      bottomRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
    });
  }, []);

  const loadMessages = useCallback(
    async (chatId: string, silent = false) => {
      if (!silent) setRefreshing(true);
      try {
        const list = await telegramService.getChatMessages(chatId, 60);
        setMessages((prev) => {
          const changed =
            prev.length !== list.length ||
            prev[prev.length - 1]?.id !== list[list.length - 1]?.id;
          if (changed) {
            scrollToBottom();
            return list;
          }
          return prev;
        });
        setError(null);
      } catch (err) {
        if (!silent) {
          setError(formatTelegramError(err));
        }
      } finally {
        if (!silent) setRefreshing(false);
      }
    },
    [scrollToBottom],
  );

  const initChat = useCallback(async () => {
    setLoading(true);
    setError(null);
    setNotFound(false);
    try {
      const resolved = await telegramService.resolveContactUser(contact.phone, contact.note);
      if (!resolved) {
        setNotFound(true);
        setPeer(null);
        setMessages([]);
        return;
      }
      setPeer(resolved);
      const list = await telegramService.getChatMessages(resolved.userId, 60);
      setMessages(list);
      scrollToBottom();
    } catch (err) {
      setError(formatTelegramError(err));
    } finally {
      setLoading(false);
    }
  }, [contact.note, contact.phone, scrollToBottom]);

  useEffect(() => {
    void initChat();
  }, [initChat]);

  useEffect(() => {
    if (!peer) return undefined;
    pollRef.current = window.setInterval(() => {
      void loadMessages(peer.userId, true);
    }, 5500);
    return () => {
      if (pollRef.current !== null) {
        window.clearInterval(pollRef.current);
        pollRef.current = null;
      }
    };
  }, [loadMessages, peer]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const handleSend = async () => {
    if (!peer || sending) return;
    const text = draft.trim();
    if (!text) return;
    setSending(true);
    try {
      const sent = await telegramService.sendTextMessage(peer.userId, text);
      setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
      setDraft('');
      scrollToBottom();
    } catch (err) {
      onToast('error', `Failed to send: ${formatTelegramError(err)}`);
    } finally {
      setSending(false);
    }
  };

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
      <div className="modal-panel contact-chat-dialog">
        <div className="contact-chat-header">
          <div
            className="avatar"
            style={{
              width: 44,
              height: 44,
              fontSize: '0.95rem',
              background: contact.isFavorite
                ? 'linear-gradient(135deg, #f59e0b, var(--water-primary))'
                : undefined,
            }}
          >
            {getInitials(contact.name)}
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div className="truncate" style={{ fontWeight: 700, fontSize: '1rem' }}>
              {contact.name}
            </div>
            <div className="truncate" style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
              {peer?.username ? `@${peer.username} · ` : ''}
              {contact.phone}
            </div>
          </div>
          {peer && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={() => void loadMessages(peer.userId, false)}
              disabled={refreshing}
              aria-label="Refresh messages"
              title="Refresh messages"
            >
              <RefreshCw size={16} className={refreshing ? 'spin' : undefined} />
            </button>
          )}
          <a
            href={`tel:${encodeURIComponent(contact.phone)}`}
            className="neu-icon-btn"
            style={{ color: '#1e9e89' }}
            aria-label={`Call ${contact.name}`}
            title="Call"
          >
            <Phone size={16} />
          </a>
          <a
            href={buildTelegramUrl(contact.phone)}
            target="_blank"
            rel="noopener noreferrer"
            className="neu-icon-btn"
            style={{ color: '#26a5e4' }}
            aria-label="Open in Telegram app"
            title="Open in Telegram app"
          >
            <ExternalLink size={16} />
          </a>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={onClose}
            aria-label="Close chat"
          >
            <X size={18} />
          </button>
        </div>

        <div className="contact-chat-messages">
          {loading ? (
            <div className="contacts-status-card neu-pressed" style={{ margin: 'auto' }}>
              <Loader2 size={28} className="spin" style={{ color: 'var(--water-primary)' }} />
              <div style={{ fontWeight: 600 }}>Opening Telegram chat…</div>
            </div>
          ) : notFound ? (
            <div className="contacts-status-card neu-pressed" style={{ margin: 'auto' }}>
              <AlertTriangle size={28} style={{ color: '#f59e0b' }} />
              <div style={{ fontWeight: 700 }}>Not found on Telegram</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)', maxWidth: 320 }}>
                Could not find a Telegram account linked to {contact.phone}. You can send an SMS or WhatsApp message instead.
              </div>
              <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', justifyContent: 'center' }}>
                <a
                  href={`sms:${encodeURIComponent(contact.phone)}`}
                  className="neu-btn"
                  style={{ textDecoration: 'none' }}
                >
                  <MessageSquare size={15} />
                  SMS
                </a>
                <a
                  href={buildWhatsAppUrl(contact.phone)}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="neu-btn neu-btn-accent"
                  style={{ textDecoration: 'none' }}
                >
                  <MessageSquare size={15} />
                  WhatsApp
                </a>
              </div>
            </div>
          ) : error && messages.length === 0 ? (
            <div className="contacts-status-card neu-pressed" style={{ margin: 'auto' }}>
              <AlertTriangle size={28} style={{ color: 'var(--danger)' }} />
              <div style={{ fontWeight: 700 }}>Could not load chat</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)' }}>{error}</div>
              <button
                type="button"
                className="neu-btn neu-btn-accent"
                onClick={() => void initChat()}
              >
                <RefreshCw size={15} />
                Retry
              </button>
            </div>
          ) : messages.length === 0 ? (
            <div className="contacts-status-card neu-pressed" style={{ margin: 'auto' }}>
              <Send size={26} style={{ color: 'var(--water-primary)' }} />
              <div style={{ fontWeight: 700 }}>Start a conversation</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)' }}>
                Send your first Telegram message to {contact.name} below.
              </div>
            </div>
          ) : (
            messages.map((msg) => (
              <div key={msg.id} className={`chat-bubble ${msg.out ? 'outgoing' : 'incoming'}`}>
                {msg.mediaLabel && <span className="chat-media-pill">{msg.mediaLabel}</span>}
                {msg.text && <span>{msg.text}</span>}
                <span className="chat-bubble-meta">{formatDialogTime(msg.date)}</span>
              </div>
            ))
          )}
          <div ref={bottomRef} />
        </div>

        <form
          className="contact-chat-composer"
          onSubmit={(e) => {
            e.preventDefault();
            void handleSend();
          }}
        >
          <div className="neu-pressed" style={{ flex: 1, display: 'flex', borderRadius: 16 }}>
            <textarea
              className="contact-chat-input"
              rows={1}
              placeholder={
                notFound
                  ? 'Telegram account not available'
                  : `Message ${contact.name}…`
              }
              value={draft}
              disabled={!peer || loading || notFound || sending}
              onChange={(e) => setDraft(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  void handleSend();
                }
              }}
            />
          </div>
          <button
            type="submit"
            className="neu-btn neu-btn-accent"
            style={{ minWidth: 48, minHeight: 48, padding: '0 16px', borderRadius: 16 }}
            disabled={!peer || loading || notFound || sending || !draft.trim()}
            aria-label="Send message"
          >
            {sending ? <Loader2 size={18} className="spin" /> : <Send size={18} />}
          </button>
        </form>
      </div>
    </div>
  );
};
