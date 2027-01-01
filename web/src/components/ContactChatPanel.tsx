import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCheck,
  FileText,
  Film,
  Image as ImageIcon,
  Loader2,
  MapPin,
  Maximize2,
  MessageSquare,
  Mic,
  Minimize2,
  MonitorUp,
  Music,
  Paperclip,
  Phone,
  PictureInPicture2,
  RefreshCw,
  Send,
  Trash2,
  User as UserIcon,
  Video,
  X,
} from 'lucide-react';
import type { ChatMessageItem, CloudFileItem, ContactItem, ResolvedContactPeer, ToastKind } from '../types';
import { telegramService } from '../services/telegramService';
import {
  formatBytes,
  formatDuration,
  formatTelegramError,
  getInitials,
} from '../utils/format';
import { buildWhatsAppUrl } from '../utils/vcard';
import { CallStudioModal, type CallStudioTab } from './CallStudioModal';

export type ContactChatVariant = 'inline' | 'docked' | 'modal';

export interface ContactChatPanelProps {
  contact: ContactItem;
  variant?: ContactChatVariant;
  minimized?: boolean;
  onToggleMinimize?: () => void;
  onFloatToDock?: () => void;
  onExpandFromDock?: () => void;
  onClose?: () => void;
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

function pickSupportedVideoMime(): string {
  if (typeof MediaRecorder === 'undefined' || !MediaRecorder.isTypeSupported) {
    return '';
  }
  const candidates = [
    'video/webm;codecs=vp9,opus',
    'video/webm;codecs=vp8,opus',
    'video/webm',
    'video/mp4',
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

function renderTextWithLinks(text: string): React.ReactNode {
  const urlRegex = /(https?:\/\/[^\s]+)/g;
  const parts = text.split(urlRegex);
  return parts.map((part, idx) => {
    if (part.startsWith('http://') || part.startsWith('https://')) {
      return (
        <a
          key={idx}
          href={part}
          target="_blank"
          rel="noopener noreferrer"
          className="chat-inline-link"
        >
          {part}
        </a>
      );
    }
    return <React.Fragment key={idx}>{part}</React.Fragment>;
  });
}

function cloudFileToChatMsg(uploaded: CloudFileItem, caption: string, fallbackFile: File): ChatMessageItem {
  const kind: ChatMessageItem['mediaKind'] = uploaded.isPhoto
    ? 'photo'
    : uploaded.category === 'videos'
      ? 'video'
      : uploaded.isVoice
        ? 'voice'
        : uploaded.category === 'audio'
          ? 'audio'
          : 'file';
  return {
    id: uploaded.messageId,
    chatId: uploaded.chatId,
    text: caption || uploaded.caption || '',
    date: uploaded.date || Math.floor(Date.now() / 1000),
    out: true,
    mediaKind: kind,
    mediaName: uploaded.name || fallbackFile.name,
    mediaSize: uploaded.size || fallbackFile.size,
    durationSec: uploaded.durationSec,
  };
}

export const ContactChatPanel: React.FC<ContactChatPanelProps> = ({
  contact,
  variant = 'inline',
  minimized = false,
  onToggleMinimize,
  onFloatToDock,
  onExpandFromDock,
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

  const [isRecordingVoice, setIsRecordingVoice] = useState(false);
  const [isRecordingScreen, setIsRecordingScreen] = useState(false);
  const [recordSec, setRecordSec] = useState(0);
  const [callStudioTab, setCallStudioTab] = useState<CallStudioTab | null>(null);

  const bottomRef = useRef<HTMLDivElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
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
    setIsRecordingVoice(false);
    setIsRecordingScreen(false);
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
    setPeer(null);
    setMessages([]);
    try {
      const resolved = await telegramService.resolveContactUser(contact.phone, contact.note);
      if (!resolved) {
        setNotFound(true);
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
  }, [contact.id, contact.note, contact.phone, scrollToBottom]);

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
    if (!peer || minimized) return undefined;
    pollRef.current = window.setInterval(() => {
      void loadMessages(peer.userId, true);
    }, 5500);
    return () => {
      if (pollRef.current !== null) {
        window.clearInterval(pollRef.current);
        pollRef.current = null;
      }
    };
  }, [loadMessages, minimized, peer]);

  const sendTextDirect = useCallback(
    async (text: string) => {
      if (!peer) throw new Error('Telegram contact not resolved');
      const sent = await telegramService.sendTextMessage(peer.userId, text);
      setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
      scrollToBottom();
    },
    [peer, scrollToBottom],
  );

  const sendMediaFileDirect = useCallback(
    async (file: File, caption = '') => {
      if (!peer) throw new Error('Telegram contact not resolved');
      setSending(true);
      try {
        const uploaded = await telegramService.uploadFile(
          peer.userId,
          contact.name,
          file,
          undefined,
          undefined,
          caption ? { caption } : undefined,
        );
        if (uploaded) {
          const msg = cloudFileToChatMsg(uploaded, caption, file);
          setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
          scrollToBottom();
        } else {
          await loadMessages(peer.userId, true);
        }
      } finally {
        setSending(false);
      }
    },
    [contact.name, loadMessages, peer, scrollToBottom],
  );

  const handleSendText = async () => {
    if (!peer || sending) return;
    const text = draft.trim();
    if (!text) return;
    setSending(true);
    try {
      await sendTextDirect(text);
      setDraft('');
    } catch (err) {
      onToast('error', `Failed to send: ${formatTelegramError(err)}`);
    } finally {
      setSending(false);
    }
  };

  const handleAttachFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !peer) return;
    try {
      await sendMediaFileDirect(file);
      onToast('success', `Sent ${file.name}`);
    } catch (err) {
      onToast('error', `Upload failed: ${formatTelegramError(err)}`);
    }
  };

  const handleStartVoiceRecording = async () => {
    if (!peer || sending || isRecordingVoice || isRecordingScreen) return;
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
        if (ev.data && ev.data.size > 0) chunksRef.current.push(ev.data);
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
          .finally(() => setSending(false));
      };

      recorder.start(250);
      setIsRecordingVoice(true);
      setRecordSec(0);
      recTimerRef.current = window.setInterval(() => {
        setRecordSec(Math.floor((Date.now() - recStartedAtRef.current) / 1000));
      }, 300);
    } catch {
      cleanupRecordingResources();
      onToast('error', 'Microphone permission denied. Allow mic access to send voice messages.');
    }
  };

  const handleStartScreenRecording = async () => {
    if (!peer || sending || isRecordingVoice || isRecordingScreen) return;
    if (!navigator.mediaDevices?.getDisplayMedia || typeof MediaRecorder === 'undefined') {
      onToast('error', 'Screen recording is not supported in this browser.');
      return;
    }
    try {
      const displayStream = await navigator.mediaDevices.getDisplayMedia({
        video: true,
        audio: true,
      });
      const mimeType = pickSupportedVideoMime();
      const recorder = mimeType
        ? new MediaRecorder(displayStream, { mimeType })
        : new MediaRecorder(displayStream);

      displayStream.getVideoTracks()[0]?.addEventListener('ended', () => {
        if (recorderRef.current && recorderRef.current.state !== 'inactive') {
          discardRecordingRef.current = false;
          recorderRef.current.stop();
        }
      });

      streamRef.current = displayStream;
      recorderRef.current = recorder;
      chunksRef.current = [];
      discardRecordingRef.current = false;
      recStartedAtRef.current = Date.now();

      recorder.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) chunksRef.current.push(ev.data);
      };

      recorder.onstop = () => {
        const shouldDiscard = discardRecordingRef.current;
        const type = recorder.mimeType || mimeType || 'video/webm';
        const ext = type.includes('mp4') ? 'mp4' : 'webm';
        const blob = new Blob(chunksRef.current, { type });
        cleanupRecordingResources();

        if (shouldDiscard || blob.size === 0 || !peer) return;
        const file = new File([blob], `screen_clip_${Date.now()}.${ext}`, { type });
        void sendMediaFileDirect(file, 'Screen recording')
          .then(() => onToast('success', 'Screen recording sent!'))
          .catch((err) => onToast('error', `Screen clip failed: ${formatTelegramError(err)}`));
      };

      recorder.start(400);
      setIsRecordingScreen(true);
      setRecordSec(0);
      recTimerRef.current = window.setInterval(() => {
        setRecordSec(Math.floor((Date.now() - recStartedAtRef.current) / 1000));
      }, 300);
    } catch (err) {
      cleanupRecordingResources();
      if (!(err instanceof DOMException && err.name === 'NotAllowedError')) {
        onToast('error', 'Could not start screen recording.');
      }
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

  const handleStopAndSendRecording = () => {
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

  const isRecordingAny = isRecordingVoice || isRecordingScreen;

  // Compact minimized pill when docked in corner
  if (variant === 'docked' && minimized) {
    return (
      <div className="floating-chat-pill neu-raised" role="region" aria-label={`Minimized chat with ${contact.name}`}>
        <button
          type="button"
          className="floating-chat-pill-main"
          onClick={onToggleMinimize}
        >
          <div
            className="avatar"
            style={{
              width: 34,
              height: 34,
              fontSize: '0.78rem',
              flexShrink: 0,
              background: contact.isFavorite
                ? 'linear-gradient(135deg, #f59e0b, var(--water-primary))'
                : undefined,
            }}
          >
            {getInitials(contact.name)}
          </div>
          <div style={{ minWidth: 0, textAlign: 'left', flex: 1 }}>
            <div className="truncate" style={{ fontWeight: 700, fontSize: '0.86rem' }}>
              {contact.name}
            </div>
            <div style={{ fontSize: '0.7rem', color: 'var(--water-primary)', fontWeight: 600 }}>
              {isRecordingScreen
                ? `Sharing ${formatDuration(recordSec)}`
                : isRecordingVoice
                  ? `Recording ${formatDuration(recordSec)}`
                  : 'Tap to open chat'}
            </div>
          </div>
        </button>
        <button
          type="button"
          className="neu-icon-btn"
          style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
          onClick={onToggleMinimize}
          aria-label="Expand chat"
          title="Expand"
        >
          <Maximize2 size={14} />
        </button>
        {onClose && (
          <button
            type="button"
            className="neu-icon-btn"
            style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
            onClick={onClose}
            aria-label="Close floating chat"
            title="Close"
          >
            <X size={15} />
          </button>
        )}
      </div>
    );
  }

  return (
    <div
      className={`contact-chat-shell variant-${variant}`}
      aria-label={`Chat with ${contact.name}`}
    >
      <input
        ref={fileInputRef}
        type="file"
        style={{ display: 'none' }}
        onChange={(e) => void handleAttachFile(e)}
      />

      <div className="contact-chat-header">
        <div
          className="avatar"
          style={{
            width: 38,
            height: 38,
            fontSize: '0.86rem',
            flexShrink: 0,
            background: contact.isFavorite
              ? 'linear-gradient(135deg, #f59e0b, var(--water-primary))'
              : undefined,
          }}
        >
          {getInitials(contact.name)}
        </div>
        <div style={{ flex: 1, minWidth: 0 }}>
          <div className="truncate" style={{ fontWeight: 700, fontSize: '0.92rem', color: 'var(--text-primary)' }}>
            {contact.name}
          </div>
          <div className="truncate" style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>
            {peer?.username ? `@${peer.username}` : contact.phone}
          </div>
        </div>
        <div className="contact-chat-header-actions">
          <button
            type="button"
            className="neu-icon-btn"
            style={{ color: 'var(--water-primary)' }}
            onClick={() => setCallStudioTab('call')}
            aria-label="Video call"
            title="Video call"
          >
            <Video size={15} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            style={{ color: 'var(--water-primary)' }}
            onClick={() => setCallStudioTab('screen')}
            aria-label="Share screen"
            title="Screen share"
          >
            <MonitorUp size={15} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            style={{ color: 'var(--success)' }}
            onClick={() => setCallStudioTab('call')}
            aria-label="Voice call options"
            title="Voice / Call"
          >
            <Phone size={15} />
          </button>
          {peer && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={() => void loadMessages(peer.userId, false)}
              disabled={refreshing}
              aria-label="Refresh messages"
              title="Refresh"
            >
              <RefreshCw size={14} className={refreshing ? 'spin' : undefined} />
            </button>
          )}
          {onFloatToDock && variant === 'inline' && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onFloatToDock}
              aria-label="Float chat while browsing"
              title="Keep chat open while browsing other tabs"
            >
              <PictureInPicture2 size={15} />
            </button>
          )}
          {variant === 'docked' && onToggleMinimize && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onToggleMinimize}
              aria-label="Minimize chat"
              title="Minimize"
            >
              <Minimize2 size={14} />
            </button>
          )}
          {variant === 'docked' && onExpandFromDock && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onExpandFromDock}
              aria-label="Open in Contacts"
              title="Open in Contacts"
            >
              <Maximize2 size={14} />
            </button>
          )}
          {onClose && variant !== 'inline' && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onClose}
              aria-label="Close chat"
              title="Close"
            >
              <X size={16} />
            </button>
          )}
        </div>
      </div>

      <div className="contact-chat-messages">
        {loading ? (
          <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto', padding: '26px 18px' }}>
            <Loader2 size={24} className="spin" style={{ color: 'var(--water-primary)' }} />
            <div style={{ fontWeight: 700, fontSize: '0.9rem' }}>Opening chat…</div>
          </div>
        ) : notFound ? (
          <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto', padding: '22px 16px' }}>
            <AlertTriangle size={24} style={{ color: 'var(--warning)' }} />
            <div style={{ fontWeight: 700, fontSize: '0.94rem' }}>Not on Telegram</div>
            <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
              No Telegram account found for {contact.phone}.
            </div>
            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', justifyContent: 'center' }}>
              <a href={`sms:${encodeURIComponent(contact.phone)}`} className="neu-btn" style={{ textDecoration: 'none', minHeight: 38, fontSize: '0.8rem' }}>
                <MessageSquare size={14} />
                SMS
              </a>
              <a
                href={buildWhatsAppUrl(contact.phone)}
                target="_blank"
                rel="noopener noreferrer"
                className="neu-btn neu-btn-accent"
                style={{ textDecoration: 'none', minHeight: 38, fontSize: '0.8rem' }}
              >
                <MessageSquare size={14} />
                WhatsApp
              </a>
            </div>
          </div>
        ) : error && messages.length === 0 ? (
          <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto', padding: '22px 16px' }}>
            <AlertTriangle size={24} style={{ color: 'var(--danger)' }} />
            <div style={{ fontWeight: 700, fontSize: '0.92rem' }}>Could not load chat</div>
            <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>{error}</div>
            <button type="button" className="neu-btn neu-btn-accent" style={{ minHeight: 38 }} onClick={() => void initChat()}>
              <RefreshCw size={14} />
              Retry
            </button>
          </div>
        ) : messages.length === 0 ? (
          <div className="contacts-status-card neu-raised-sm" style={{ margin: 'auto', padding: '22px 16px' }}>
            <Send size={22} style={{ color: 'var(--water-primary)' }} />
            <div style={{ fontWeight: 700, fontSize: '0.92rem' }}>No messages yet</div>
            <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
              Send a message, voice note, or start a video/screen share call.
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
                      <div className="truncate" style={{ fontWeight: 600, fontSize: '0.8rem' }}>
                        {entry.msg.mediaName || entry.msg.mediaLabel || 'Attachment'}
                      </div>
                      <div style={{ fontSize: '0.68rem', opacity: 0.78 }}>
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
                {entry.msg.text && <span>{renderTextWithLinks(entry.msg.text)}</span>}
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
          if (isRecordingAny) {
            handleStopAndSendRecording();
          } else {
            void handleSendText();
          }
        }}
      >
        {isRecordingAny ? (
          <>
            <button
              type="button"
              className="neu-icon-btn"
              style={{ color: 'var(--danger)', flexShrink: 0, width: 42, height: 42, minWidth: 42, minHeight: 42 }}
              onClick={handleCancelRecording}
              aria-label="Cancel recording"
              title="Cancel"
            >
              <Trash2 size={16} />
            </button>
            <div className="chat-recording-bar" role="status" aria-live="polite">
              <span className="chat-rec-dot" />
              <span className="truncate">
                {isRecordingScreen ? 'Screen' : 'Voice'} {formatDuration(recordSec)}
              </span>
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
              style={{ minWidth: 44, minHeight: 44, padding: '0 13px', borderRadius: 22, flexShrink: 0 }}
              aria-label={isRecordingScreen ? 'Stop and send screen recording' : 'Send voice message'}
              title="Send"
            >
              <Send size={16} />
            </button>
          </>
        ) : (
          <>
            <button
              type="button"
              className="neu-icon-btn"
              style={{ flexShrink: 0, width: 42, height: 42, minWidth: 42, minHeight: 42 }}
              disabled={!peer || loading || notFound || sending}
              onClick={() => fileInputRef.current?.click()}
              aria-label="Attach file"
              title="Attach photo, video, or file"
            >
              <Paperclip size={16} />
            </button>
            <div className="contact-chat-input-wrap">
              <textarea
                className="contact-chat-input"
                rows={1}
                placeholder={notFound ? 'Unavailable' : `Message ${contact.name}…`}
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
                style={{ minWidth: 44, minHeight: 44, padding: '0 13px', borderRadius: 22, flexShrink: 0 }}
                disabled={!peer || loading || notFound || sending}
                aria-label="Send message"
                title="Send message"
              >
                {sending ? <Loader2 size={16} className="spin" /> : <Send size={16} />}
              </button>
            ) : (
              <button
                type="button"
                className="neu-btn neu-btn-accent"
                style={{ minWidth: 44, minHeight: 44, padding: '0 13px', borderRadius: 22, flexShrink: 0 }}
                disabled={!peer || loading || notFound || sending}
                onClick={() => void handleStartVoiceRecording()}
                aria-label="Record voice message"
                title="Record voice message"
              >
                {sending ? <Loader2 size={16} className="spin" /> : <Mic size={17} />}
              </button>
            )}
          </>
        )}
      </form>

      {callStudioTab && (
        <CallStudioModal
          contact={contact}
          initialTab={callStudioTab}
          canSendInChat={Boolean(peer && !notFound)}
          onSendInviteLink={sendTextDirect}
          onSendCapturedFile={sendMediaFileDirect}
          onStartScreenRecording={() => void handleStartScreenRecording()}
          onClose={() => setCallStudioTab(null)}
          onToast={onToast}
        />
      )}
    </div>
  );
};
