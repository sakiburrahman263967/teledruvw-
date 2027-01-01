import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Camera,
  Check,
  Copy,
  ExternalLink,
  Image as ImageIcon,
  Loader2,
  MonitorUp,
  Phone,
  PhoneCall,
  Send,
  ShieldCheck,
  Video,
  X,
} from 'lucide-react';
import type { ContactItem, ToastKind } from '../types';
import { buildTelegramUrl } from '../utils/vcard';

export type CallStudioTab = 'call' | 'screen' | 'camera';

interface CallStudioModalProps {
  contact: ContactItem;
  initialTab?: CallStudioTab;
  canSendInChat: boolean;
  onSendInviteLink: (message: string) => Promise<void>;
  onSendCapturedFile: (file: File, caption: string) => Promise<void>;
  onStartScreenRecording: () => void;
  onClose: () => void;
  onToast: (kind: ToastKind, text: string) => void;
}

function makeRoomUrl(contactName: string): string {
  const slug = contactName
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '')
    .slice(0, 14) || 'call';
  const rand = Math.random().toString(36).slice(2, 8);
  const stamp = Date.now().toString(36).slice(-4);
  return `https://meet.jit.si/Teledruvw-${slug}-${stamp}${rand}`;
}

export const CallStudioModal: React.FC<CallStudioModalProps> = ({
  contact,
  initialTab = 'call',
  canSendInChat,
  onSendInviteLink,
  onSendCapturedFile,
  onStartScreenRecording,
  onClose,
  onToast,
}) => {
  const [tab, setTab] = useState<CallStudioTab>(initialTab);
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const [cameraActive, setCameraActive] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const camStreamRef = useRef<MediaStream | null>(null);

  const baseRoomUrl = useMemo(() => makeRoomUrl(contact.name), [contact.name]);

  const stopCamera = useCallback(() => {
    if (camStreamRef.current) {
      camStreamRef.current.getTracks().forEach((t) => t.stop());
      camStreamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    setCameraActive(false);
  }, []);

  useEffect(() => {
    return () => stopCamera();
  }, [stopCamera]);

  useEffect(() => {
    if (tab !== 'camera') stopCamera();
  }, [stopCamera, tab]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        stopCamera();
        onClose();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose, stopCamera]);

  const handleCopyLink = async () => {
    try {
      await navigator.clipboard.writeText(baseRoomUrl);
      setCopied(true);
      onToast('success', 'Call room link copied.');
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      onToast('error', 'Could not copy link to clipboard.');
    }
  };

  const handleStartLiveRoom = async (mode: 'video' | 'audio' | 'screen') => {
    const url =
      mode === 'audio'
        ? `${baseRoomUrl}#config.startWithVideoMuted=true`
        : `${baseRoomUrl}#config.startWithVideoMuted=false`;
    const label =
      mode === 'video'
        ? 'Video call'
        : mode === 'screen'
          ? 'Screen share call'
          : 'Voice call';

    setBusyAction(mode);
    try {
      window.open(url, '_blank', 'noopener,noreferrer');
      if (canSendInChat) {
        const icon = mode === 'video' ? '📹' : mode === 'screen' ? '🖥️' : '📞';
        await onSendInviteLink(`${icon} ${label} invite — join here:\n${baseRoomUrl}`);
        onToast('success', `${label} opened & invite sent to ${contact.name}.`);
      } else {
        onToast('info', `${label} room opened. Share the link with ${contact.name}.`);
      }
      onClose();
    } catch {
      onToast('error', 'Could not send call invite in chat, but room link was opened.');
    } finally {
      setBusyAction(null);
    }
  };

  const handleCaptureScreenSnapshot = async () => {
    if (!navigator.mediaDevices?.getDisplayMedia) {
      onToast('error', 'Screen capture is not supported in this browser.');
      return;
    }
    if (!canSendInChat) {
      onToast('error', 'This contact is not available on Telegram chat.');
      return;
    }
    setBusyAction('snapshot');
    let stream: MediaStream | null = null;
    try {
      stream = await navigator.mediaDevices.getDisplayMedia({ video: true, audio: false });
      const video = document.createElement('video');
      video.srcObject = stream;
      video.muted = true;
      await video.play();
      await new Promise((res) => window.setTimeout(res, 180));
      const canvas = document.createElement('canvas');
      canvas.width = video.videoWidth || 1280;
      canvas.height = video.videoHeight || 720;
      const ctx = canvas.getContext('2d');
      if (!ctx) throw new Error('Canvas unavailable');
      ctx.drawImage(video, 0, 0, canvas.width, canvas.height);

      const blob = await new Promise<Blob | null>((resolve) =>
        canvas.toBlob(resolve, 'image/png'),
      );
      if (!blob) throw new Error('Could not capture frame');
      const file = new File([blob], `screen_${Date.now()}.png`, { type: 'image/png' });
      stream.getTracks().forEach((t) => t.stop());
      stream = null;

      await onSendCapturedFile(file, 'Screen snapshot');
      onToast('success', `Screen snapshot sent to ${contact.name}.`);
      onClose();
    } catch (err) {
      if (err instanceof DOMException && err.name === 'NotAllowedError') {
        onToast('info', 'Screen share cancelled.');
      } else {
        onToast('error', 'Could not capture screen snapshot.');
      }
    } finally {
      stream?.getTracks().forEach((t) => t.stop());
      setBusyAction(null);
    }
  };

  const handleStartCamera = async () => {
    setCameraError(null);
    if (!navigator.mediaDevices?.getUserMedia) {
      setCameraError('Camera access is not supported in this browser.');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
      camStreamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play();
      }
      setCameraActive(true);
    } catch {
      setCameraError('Camera permission denied. Allow camera access and try again.');
    }
  };

  const handleSnapCameraPhoto = async () => {
    if (!videoRef.current || !cameraActive) return;
    if (!canSendInChat) {
      onToast('error', 'This contact is not available on Telegram chat.');
      return;
    }
    setBusyAction('snap');
    try {
      const video = videoRef.current;
      const canvas = document.createElement('canvas');
      canvas.width = video.videoWidth || 1280;
      canvas.height = video.videoHeight || 720;
      const ctx = canvas.getContext('2d');
      if (!ctx) throw new Error('Canvas unavailable');
      ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
      const blob = await new Promise<Blob | null>((resolve) =>
        canvas.toBlob(resolve, 'image/jpeg', 0.9),
      );
      if (!blob) throw new Error('Failed to capture photo');
      const file = new File([blob], `camera_${Date.now()}.jpg`, { type: 'image/jpeg' });
      await onSendCapturedFile(file, 'Camera photo');
      stopCamera();
      onToast('success', `Photo sent to ${contact.name}.`);
      onClose();
    } catch {
      onToast('error', 'Failed to send camera photo.');
    } finally {
      setBusyAction(null);
    }
  };

  const canDisplayMedia = typeof navigator !== 'undefined' && Boolean(navigator.mediaDevices?.getDisplayMedia);

  return (
    <div
      className="modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label={`Call and share with ${contact.name}`}
      onClick={(e) => {
        if (e.target === e.currentTarget) {
          stopCamera();
          onClose();
        }
      }}
    >
      <div className="modal-card call-studio-card" onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
          <div style={{ minWidth: 0 }}>
            <h2 style={{ margin: 0, fontSize: '1.12rem', fontWeight: 700 }} className="truncate">
              Call &amp; Share · {contact.name}
            </h2>
            <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
              Live WebRTC rooms, screen share &amp; camera capture
            </div>
          </div>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => {
              stopCamera();
              onClose();
            }}
            aria-label="Close call options"
          >
            <X size={18} />
          </button>
        </div>

        <div className="chat-seg-tabs" role="tablist" aria-label="Call and share options">
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'call'}
            className={`chat-seg-tab${tab === 'call' ? ' active' : ''}`}
            onClick={() => setTab('call')}
          >
            <Video size={15} />
            Call
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'screen'}
            className={`chat-seg-tab${tab === 'screen' ? ' active' : ''}`}
            onClick={() => setTab('screen')}
          >
            <MonitorUp size={15} />
            Screen
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'camera'}
            className={`chat-seg-tab${tab === 'camera' ? ' active' : ''}`}
            onClick={() => setTab('camera')}
          >
            <Camera size={15} />
            Camera
          </button>
        </div>

        {tab === 'call' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <button
              type="button"
              className="neu-btn neu-btn-accent call-studio-big-btn"
              disabled={Boolean(busyAction)}
              onClick={() => void handleStartLiveRoom('video')}
            >
              {busyAction === 'video' ? <Loader2 size={18} className="spin" /> : <Video size={18} />}
              <span>
                {canSendInChat ? 'Start Video Call & Send Invite' : 'Start Video Call Room'}
              </span>
            </button>

            <button
              type="button"
              className="neu-btn call-studio-big-btn"
              disabled={Boolean(busyAction)}
              onClick={() => void handleStartLiveRoom('audio')}
            >
              {busyAction === 'audio' ? <Loader2 size={18} className="spin" /> : <PhoneCall size={18} />}
              <span>
                {canSendInChat ? 'Start Audio Call & Send Invite' : 'Start Audio Call Room'}
              </span>
            </button>

            <div className="neu-pressed call-room-link-box">
              <div className="truncate" style={{ flex: 1, fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                {baseRoomUrl}
              </div>
              <button
                type="button"
                className="neu-icon-btn"
                style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
                onClick={() => void handleCopyLink()}
                aria-label="Copy call room link"
                title="Copy link"
              >
                {copied ? <Check size={15} color="var(--success)" /> : <Copy size={15} />}
              </button>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
              <a
                href={buildTelegramUrl(contact.phone)}
                target="_blank"
                rel="noopener noreferrer"
                className="neu-btn"
                style={{ textDecoration: 'none', color: '#26a5e4' }}
              >
                <ExternalLink size={15} />
                Telegram App
              </a>
              <a
                href={`tel:${encodeURIComponent(contact.phone)}`}
                className="neu-btn"
                style={{ textDecoration: 'none', color: 'var(--success)' }}
              >
                <Phone size={15} />
                Phone Call
              </a>
            </div>

            <div className="call-studio-note">
              <ShieldCheck size={15} style={{ color: 'var(--water-primary)', flexShrink: 0, marginTop: 1 }} />
              <span>
                Live 2-way video, audio &amp; screen share open in a real WebRTC room (<strong>meet.jit.si</strong>) with zero account needed. For native encrypted Telegram calls, tap <strong>Telegram App</strong>.
              </span>
            </div>
          </div>
        )}

        {tab === 'screen' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <button
              type="button"
              className="neu-btn neu-btn-accent call-studio-big-btn"
              disabled={Boolean(busyAction)}
              onClick={() => void handleStartLiveRoom('screen')}
            >
              {busyAction === 'screen' ? <Loader2 size={18} className="spin" /> : <MonitorUp size={18} />}
              <span>
                {canSendInChat ? 'Start Live Screen Share Call' : 'Open Screen Share Room'}
              </span>
            </button>

            <button
              type="button"
              className="neu-btn call-studio-big-btn"
              disabled={!canDisplayMedia || !canSendInChat || Boolean(busyAction)}
              onClick={() => void handleCaptureScreenSnapshot()}
            >
              {busyAction === 'snapshot' ? <Loader2 size={18} className="spin" /> : <ImageIcon size={18} />}
              <span>Capture &amp; Send Screenshot</span>
            </button>

            <button
              type="button"
              className="neu-btn call-studio-big-btn"
              disabled={!canDisplayMedia || !canSendInChat || Boolean(busyAction)}
              onClick={() => {
                onClose();
                onStartScreenRecording();
              }}
            >
              <Send size={18} />
              <span>Record &amp; Send Screen Clip</span>
            </button>

            {!canDisplayMedia && (
              <div className="call-studio-note">
                Screen capture/recording isn&apos;t supported in this mobile browser. Use <strong>Start Live Screen Share Call</strong> above or the native Telegram app.
              </div>
            )}
          </div>
        )}

        {tab === 'camera' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div className="call-camera-preview neu-pressed">
              <video
                ref={videoRef}
                muted
                playsInline
                style={{
                  width: '100%',
                  height: '100%',
                  objectFit: 'cover',
                  display: cameraActive ? 'block' : 'none',
                  borderRadius: 16,
                }}
              />
              {!cameraActive && (
                <div style={{ textAlign: 'center', padding: 18, color: 'var(--text-secondary)', fontSize: '0.86rem' }}>
                  <Camera size={30} style={{ color: 'var(--water-primary)', marginBottom: 6 }} />
                  <div>{cameraError || 'Turn on your camera to snap and send a photo directly in chat.'}</div>
                </div>
              )}
            </div>

            {!cameraActive ? (
              <button
                type="button"
                className="neu-btn neu-btn-accent call-studio-big-btn"
                onClick={() => void handleStartCamera()}
              >
                <Camera size={18} />
                Start Camera Preview
              </button>
            ) : (
              <div style={{ display: 'flex', gap: 10 }}>
                <button
                  type="button"
                  className="neu-btn"
                  style={{ flex: 1 }}
                  onClick={stopCamera}
                >
                  Stop
                </button>
                <button
                  type="button"
                  className="neu-btn neu-btn-accent"
                  style={{ flex: 2 }}
                  disabled={!canSendInChat || Boolean(busyAction)}
                  onClick={() => void handleSnapCameraPhoto()}
                >
                  {busyAction === 'snap' ? <Loader2 size={17} className="spin" /> : <Send size={17} />}
                  Snap &amp; Send
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};
