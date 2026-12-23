import type { FileCategory } from '../types';

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const exp = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const val = bytes / Math.pow(1024, exp);
  return exp === 0 ? `${Math.round(bytes)} B` : `${val.toFixed(val >= 100 ? 0 : 1)} ${units[exp]}`;
}

export function formatDuration(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds <= 0) return '0:00';
  const total = Math.floor(seconds);
  const hrs = Math.floor(total / 3600);
  const mins = Math.floor((total % 3600) / 60);
  const secs = total % 60;
  if (hrs > 0) {
    return `${hrs}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }
  return `${mins}:${String(secs).padStart(2, '0')}`;
}

export function formatDate(unixSeconds: number): string {
  if (!unixSeconds || unixSeconds <= 0) return '';
  const date = new Date(unixSeconds * 1000);
  const now = new Date();
  const sameYear = date.getFullYear() === now.getFullYear();
  return date.toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    ...(sameYear ? {} : { year: 'numeric' }),
  });
}

export function formatDateTime(unixSeconds: number): string {
  if (!unixSeconds || unixSeconds <= 0) return '';
  return new Date(unixSeconds * 1000).toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function formatDialogTime(unixSeconds: number): string {
  if (!unixSeconds || unixSeconds <= 0) return '';
  const date = new Date(unixSeconds * 1000);
  const now = new Date();
  const diffMs = now.getTime() - date.getTime();
  if (diffMs < 24 * 60 * 60 * 1000 && date.getDate() === now.getDate()) {
    return date.toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' });
  }
  if (diffMs < 7 * 24 * 60 * 60 * 1000) {
    return date.toLocaleDateString(undefined, { weekday: 'short' });
  }
  return formatDate(unixSeconds);
}

export function getFileExtension(name: string): string {
  const dot = name.lastIndexOf('.');
  if (dot <= 0 || dot === name.length - 1) return '';
  return name.slice(dot + 1).toLowerCase();
}

export function categorizeFile(
  mimeType: string,
  fileName: string,
  isPhoto = false,
): Exclude<FileCategory, 'all'> {
  if (isPhoto) return 'images';
  const mime = mimeType.toLowerCase();
  const ext = getFileExtension(fileName);

  if (mime.startsWith('image/') || ['jpg', 'jpeg', 'png', 'webp', 'gif', 'heic', 'svg', 'bmp'].includes(ext)) {
    return 'images';
  }
  if (
    mime.startsWith('video/') ||
    ['mp4', 'mkv', 'webm', 'mov', '3gp', 'ts', 'm4v', 'avi', 'flv', 'wmv'].includes(ext)
  ) {
    return 'videos';
  }
  if (
    mime.startsWith('audio/') ||
    ['mp3', 'ogg', 'oga', 'opus', 'm4a', 'flac', 'wav', 'aac', 'amr', 'wma'].includes(ext)
  ) {
    return 'audio';
  }
  if (
    mime.includes('pdf') ||
    mime.includes('document') ||
    mime.includes('msword') ||
    mime.includes('sheet') ||
    mime.includes('excel') ||
    mime.includes('presentation') ||
    mime.includes('powerpoint') ||
    mime.includes('zip') ||
    mime.includes('rar') ||
    mime.includes('7z') ||
    mime.includes('tar') ||
    mime.includes('gzip') ||
    mime.includes('android.package-archive') ||
    mime.startsWith('text/') ||
    mime.includes('json') ||
    [
      'pdf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'txt', 'md', 'csv',
      'zip', 'rar', '7z', 'tar', 'gz', 'bz2', 'apk', 'xapk', 'json', 'xml', 'epub',
    ].includes(ext)
  ) {
    return 'docs';
  }
  return 'other';
}

export function getInitials(title: string): string {
  const cleaned = title.trim();
  if (!cleaned) return '?';
  const words = cleaned
    .split(/\s+/)
    .map((part) => part.replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, ''))
    .filter(Boolean);
  if (words.length === 0) return cleaned.slice(0, 2).toUpperCase();
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase();
  return `${words[0][0]}${words[1][0]}`.toUpperCase();
}

export function extractFloodWaitSeconds(err: unknown): number | null {
  if (!err || typeof err !== 'object') return null;
  const record = err as Record<string, unknown>;
  if (typeof record.seconds === 'number' && record.seconds > 0) {
    return Math.ceil(record.seconds);
  }
  const msg = String(record.errorMessage ?? record.message ?? '');
  const match = msg.match(/FLOOD_(?:PREMIUM_)?WAIT_(\d+)/i);
  if (match) {
    const parsed = Number.parseInt(match[1], 10);
    return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
  }
  return null;
}

export function formatTelegramError(err: unknown): string {
  const flood = extractFloodWaitSeconds(err);
  if (flood !== null) {
    return `Too many attempts. Please wait ${formatDuration(flood)} before trying again.`;
  }
  const raw =
    err && typeof err === 'object'
      ? String((err as Record<string, unknown>).errorMessage ?? (err as Record<string, unknown>).message ?? err)
      : String(err ?? 'Unknown error');

  const upper = raw.toUpperCase();
  if (upper.includes('API_ID_INVALID') || upper.includes('API_ID_PUBLISHED_FLOOD')) {
    return 'Invalid API ID or API Hash. Double-check both values on my.telegram.org.';
  }
  if (upper.includes('PHONE_NUMBER_INVALID')) {
    return 'Invalid phone number. Include your country code (for example +8801XXXXXXXXX).';
  }
  if (upper.includes('PHONE_NUMBER_BANNED')) {
    return 'This phone number is banned on Telegram.';
  }
  if (upper.includes('PHONE_CODE_INVALID')) {
    return 'Wrong verification code. Please check the code sent to your Telegram app.';
  }
  if (upper.includes('PHONE_CODE_EXPIRED')) {
    return 'Verification code expired. Request a new code and try again.';
  }
  if (upper.includes('PASSWORD_HASH_INVALID')) {
    return 'Incorrect 2FA password. Please try again.';
  }
  if (upper.includes('AUTH_KEY_UNREGISTERED') || upper.includes('SESSION_REVOKED')) {
    return 'Your Telegram session expired. Please sign in again.';
  }
  if (upper.includes('ABORT') || upper.includes('CANCELLED')) {
    return 'Cancelled.';
  }
  if (upper.includes('WEBSOCKET') || upper.includes('NETWORK') || upper.includes('TIMEOUT')) {
    return 'Could not connect to Telegram servers. Check your internet connection or VPN and retry.';
  }
  return raw.replace(/^Error:\s*/i, '').trim() || 'Something went wrong with Telegram.';
}
