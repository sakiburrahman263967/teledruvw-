import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCheck,
  ExternalLink,
  FileText,
  Film,
  Image as ImageIcon,
  Loader2,
  MapPin,
  MessageSquare,
  Mic,
  Music,
  Phone,
  RefreshCw,
  Send,
  Trash2,
  User as UserIcon,
  X,
} from 'lucide-react';
import type { ChatMessageItem, ContactItem, ResolvedContactPeer, ToastKind } from '../types';
import { telegramService } from '../services/telegramService';
import {
  formatBytes,
  formatDuration,
  formatTelegramError,
  getInitials,
} from '../utils/format';
import { buildTelegramUrl, buildWhatsAppUrl } from '../utils/vcard';

interface ContactChatModalProps {
  contact: ContactItem;
  onClose: () => void;
  onToast: (kind: ToastKind, text: string) => void;
}

function formatMessageTime(unixSeconds: number): string {
  if (!unixSeconds || unixSeconds <= 0) return '';
  return new Date(unixSeconds * 1000).toLocaleTimeString(undefined, {
    hour: 'numeric',
    minute: '2-digit',
  });
}

function getDateKey(unixSeconds: number): string {
  const d = new Date(unixSeconds * 1000);
  return `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;
}

function formatDateDivider(unixSeconds: number): string {
  const date = new Date(unixSeconds * 1000);
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const target = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
  const diffDays = Math.round((today - target) / (24 * 60 * 60 * 1000));
  if (diffDays === 0) return 'Today';
  if (diffDays === 1) return 'Yesterday';
  return date.toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    ...(date.getFullYear() !== now.getFullYear() ? { year: 'numeric' } : {}),
  });
}

function pickSupportedAudioMime(): string {
  if (typeof MediaRecorder === 'undefined' || !MediaRecorder.isTypeSupported) {
    return '';
  }
  const candidates = [
    'audio/ogg;codecs=opus',
    'audio/webm;codecs=opus',
    'audio/webm',
    'audio/mp4',
  ];
  return candidates.find((mime) => MediaRecorder.isTypeSupported(mime)) ?? '';
}

function renderAttachmentIcon(kind: ChatMessageItem['mediaKind']) {
  switch (kind) {
    case 'photo':
      return <ImageIcon size={17} />;
    case 'video':
      return <Film size={17} />;
    case 'audio':
      return <Music size={17} />;
    case 'voice':
      return <Mic size={17} />;
    case 'contact':
      return <UserIcon size={17} />;
    case 'location':
      return <MapPin size={17} />;
    default:
      return <FileText size={17} />;
  }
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

  const [isRecording, setIsRecording] = useState(false);
  const [recordSec, setRecordSec] = useState(0);

  const bottomRef = useRef<HTMLDivElement | null>(null);
  const pollRef = useRef<number | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const recTimerRef = useRef<number | null>(null);
  const recStartedAtRef = useRef<number>(0);
  const discardRecordingRef = useRef(false);

  const scrollToBottom = useCallback(() => {
    window.requestAnimationFrame(() => {
      bottomRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
    });
  }, []);

  const cleanupRecordingResources = useCallback(() => {
    if (recTimerRef.current !== null) {
      window.clearInterval(recTimerRef.current);
      recTimerRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    recorderRef.current = null;
    chunksRef.current = [];
    setIsRecording(false);
    setRecordSec(0);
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
        if (!silent) setError(formatTelegramError(err));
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
    return () => {
      discardRecordingRef.current = true;
      if (recorderRef.current && recorderRef.current.state !== 'inactive') {
        recorderRef.current.stop();
      }
      cleanupRecordingResources();
    };
  }, [cleanupRecordingResources, initChat]);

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

  const handleSendText = async () => {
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

  const handleStartRecording = async () => {
    if (!peer || sending || isRecording) return;
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      onToast('error', 'Voice recording is not supported in this browser.');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mimeType = pickSupportedAudioMime();
      const recorder = mimeType
        ? new MediaRecorder(stream, { mimeType })
        : new MediaRecorder(stream);

      streamRef.current = stream;
      recorderRef.current = recorder;
      chunksRef.current = [];
      discardRecordingRef.current = false;
      recStartedAtRef.current = Date.now();

      recorder.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) {
          chunksRef.current.push(ev.data);
        }
      };

      recorder.onstop = () => {
        const shouldDiscard = discardRecordingRef.current;
        const durationSec = Math.max(1, (Date.now() - recStartedAtRef.current) / 1000);
        const type = recorder.mimeType || mimeType || 'audio/webm';
        const blob = new Blob(chunksRef.current, { type });
        cleanupRecordingResources();

        if (shouldDiscard || blob.size === 0 || !peer) return;
        setSending(true);
        void telegramService
          .sendVoiceMessage(peer.userId, blob, durationSec)
          .then((sent) => {
            setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
            scrollToBottom();
          })
          .catch((err) => {
            onToast('error', `Voice send failed: ${formatTelegramError(err)}`);
          })
          .finally(() => {
            setSending(false);
          });
      };

      recorder.start(250);
      setIsRecording(true);
      setRecordSec(0);
      recTimerRef.current = window.setInterval(() => {
        setRecordSec(Math.floor((Date.now() - recStartedAtRef.current) / 1000));
      }, 300);
    } catch {
      cleanupRecordingResources();
      onToast('error', 'Microphone permission denied. Please allow mic access to send voice messages.');
    }
  };

  const handleCancelRecording = () => {
    discardRecordingRef.current = true;
    if (recorderRef.current && recorderRef.current.state !== 'inactive') {
      recorderRef.current.stop();
    } else {
      cleanupRecordingResources();
    }
  };

  const handleSendRecording = () => {
    discardRecordingRef.current = false;
    if (recorderRef.current && recorderRef.current.state !== 'inactive') {
      recorderRef.current.stop();
    } else {
      cleanupRecordingResources();
    }
  };

  const groupedItems = useMemo(() => {
    const out: Array<{ type: 'date'; key: string; label: string } | { type: 'msg'; msg: ChatMessageItem }> = [];
    let lastKey = '';
    for (const msg of messages) {
      const key = getDateKey(msg.date);
      if (key !== lastKey) {
        out.push({ type: 'date', key: `d_${key}_${msg.id}`, label: formatDateDivider(msg.date) });
        lastKey = key;
      }
      out.push({ type: 'msg', msg });
    }
    return out;
  }, [messages]);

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
        <div className="contact-chat-header">
          <div
            className="avatar"
            style={{
              width: 44,
              height: 44,
              fontSize: '0.96rem',
              flexShrink: 0,
              background: contact.isFavorite
                ? 'linear-gradient(135deg, #f59e0b, var(--water-primary))'
                : undefined,
            }}
          >
            {getInitials(contact.name)}
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div className="truncate" style={{ fontWeight: 700, fontSize: '1rem', color: 'var(--text-primary)' }}>
              {contact.name}
            </div>
            <div className="truncate" style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
              {peer?.username ? `@${peer.username} · ` : ''}
              {contact.phone}
            </div>
          </div>
          <div className="contact-chat-header-actions">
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
              style={{ color: 'var(--success)' }}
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
              title="Close"
            >
              <X size={17} />
            </button>
          </div>
        </div>

        <div className="contact-chat-messages">
          {loading ? (
            <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto' }}>
              <Loader2 size={28} className="spin" style={{ color: 'var(--water-primary)' }} />
              <div style={{ fontWeight: 700, fontSize: '0.96rem' }}>Opening Telegram chat…</div>
            </div>
          ) : notFound ? (
            <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto' }}>
              <AlertTriangle size={28} style={{ color: 'var(--warning)' }} />
              <div style={{ fontWeight: 700 }}>Not found on Telegram</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)', maxWidth: 320 }}>
                Could not find a Telegram account linked to {contact.phone}. Use SMS or WhatsApp instead.
              </div>
              <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', justifyContent: 'center' }}>
                <a href={`sms:${encodeURIComponent(contact.phone)}`} className="neu-btn" style={{ textDecoration: 'none' }}>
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
            <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto' }}>
              <AlertTriangle size={28} style={{ color: 'var(--danger)' }} />
              <div style={{ fontWeight: 700 }}>Could not load chat</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)' }}>{error}</div>
              <button type="button" className="neu-btn neu-btn-accent" onClick={() => void initChat()}>
                <RefreshCw size={15} />
                Retry
              </button>
            </div>
          ) : messages.length === 0 ? (
            <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto' }}>
              <Send size={26} style={{ color: 'var(--water-primary)' }} />
              <div style={{ fontWeight: 700 }}>No messages yet</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)' }}>
                Send a text or hold the mic button to record a voice message.
              </div>
            </div>
          ) : (
            groupedItems.map((entry) =>
              entry.type === 'date' ? (
                <div key={entry.key} className="chat-date-pill">
                  {entry.label}
                </div>
              ) : (
                <div
                  key={entry.msg.id}
                  className={`chat-bubble ${entry.msg.out ? 'outgoing' : 'incoming'}`}
                >
                  {entry.msg.mediaKind && (
                    <div className="chat-attachment-card">
                      <div className="chat-attachment-icon">
                        {renderAttachmentIcon(entry.msg.mediaKind)}
                      </div>
                      <div style={{ minWidth: 0, flex: 1 }}>
                        <div className="truncate" style={{ fontWeight: 600, fontSize: '0.84rem' }}>
                          {entry.msg.mediaName || entry.msg.mediaLabel || 'Attachment'}
                        </div>
                        <div style={{ fontSize: '0.72rem', opacity: 0.78 }}>
                          {entry.msg.mediaKind === 'voice' && entry.msg.durationSec
                            ? formatDuration(entry.msg.durationSec)
                            : entry.msg.mediaSize
                              ? formatBytes(entry.msg.mediaSize)
                              : entry.msg.mediaKind === 'photo'
                                ? 'Image'
                                : entry.msg.mediaKind === 'video'
                                  ? 'Video'
                                  : 'Attachment'}
                        </div>
                      </div>
                    </div>
                  )}
                  {entry.msg.text && <span>{entry.msg.text}</span>}
                  <span className="chat-bubble-meta">
                    {formatMessageTime(entry.msg.date)}
                    {entry.msg.out && <CheckCheck size={13} />}
                  </span>
                </div>
              ),
            )
          )}
          <div ref={bottomRef} />
        </div>

        <form
          className="contact-chat-composer"
          onSubmit={(e) => {
            e.preventDefault();
            if (isRecording) {
              handleSendRecording();
            } else {
              void handleSendText();
            }
          }}
        >
          {isRecording ? (
            <>
              <button
                type="button"
                className="neu-icon-btn"
                style={{ color: 'var(--danger)', flexShrink: 0 }}
                onClick={handleCancelRecording}
                aria-label="Cancel voice recording"
                title="Cancel recording"
              >
                <Trash2 size={18} />
              </button>
              <div className="chat-recording-bar" role="status" aria-live="polite">
                <span className="chat-rec-dot" />
                <span>Recording {formatDuration(recordSec)}</span>
                <div className="chat-wave-bars" aria-hidden="true">
                  <span />
                  <span />
                  <span />
                  <span />
                  <span />
                </div>
              </div>
              <button
                type="submit"
                className="neu-btn neu-btn-accent"
                style={{ minWidth: 48, minHeight: 48, padding: '0 15px', borderRadius: 24, flexShrink: 0 }}
                aria-label="Send voice message"
                title="Send voice message"
              >
                <Send size={18} />
              </button>
            </>
          ) : (
            <>
              <div className="contact-chat-input-wrap">
                <textarea
                  className="contact-chat-input"
                  rows={1}
                  placeholder={notFound ? 'Telegram account not available' : `Message ${contact.name}…`}
                  value={draft}
                  disabled={!peer || loading || notFound || sending}
                  onChange={(e) => setDraft(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && !e.shiftKey) {
                      e.preventDefault();
                      void handleSendText();
                    }
                  }}
                />
              </div>
              {draft.trim() ? (
                <button
                  type="submit"
                  className="neu-btn neu-btn-accent"
                  style={{ minWidth: 48, minHeight: 48, padding: '0 15px', borderRadius: 24, flexShrink: 0 }}
                  disabled={!peer || loading || notFound || sending}
                  aria-label="Send message"
                  title="Send message"
                >
                  {sending ? <Loader2 size={18} className="spin" /> : <Send size={18} />}
                </button>
              ) : (
                <button
                  type="button"
                  className="neu-btn neu-btn-accent"
                  style={{ minWidth: 48, minHeight: 48, padding: '0 15px', borderRadius: 24, flexShrink: 0 }}
                  disabled={!peer || loading || notFound || sending}
                  onClick={() => void handleStartRecording()}
                  aria-label="Record voice message"
                  title="Record voice message"
                >
                  {sending ? <Loader2 size={18} className="spin" /> : <Mic size={19} />}
                </button>
              )}
            </>
          )}
        </form>
      </div>
    </div>
  );
};
