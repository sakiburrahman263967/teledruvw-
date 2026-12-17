export type ThemeMode = 'light' | 'dark';

export type NavSection = 'my-folders' | 'all-groups' | 'saved' | 'favorites' | 'search';

export type FileCategory = 'all' | 'images' | 'videos' | 'audio' | 'docs' | 'other';

export type ViewMode = 'grid' | 'list';

export type LoginStep = 'credentials' | 'phone' | 'code' | 'password';

export interface StoredAuth {
  apiId: number;
  apiHash: string;
  sessionString: string;
}

export interface TelegramUserInfo {
  id: string;
  firstName: string;
  lastName: string;
  username: string;
  phone: string;
  displayName: string;
}

export type DialogKind = 'saved' | 'channel' | 'group' | 'user';

export interface DialogSummary {
  id: string;
  title: string;
  kind: DialogKind;
  lastMessage: string;
  lastDate: number; // unix seconds
  unreadCount: number;
  isPinned: boolean;
  isArchived: boolean;
  username?: string;
}

export interface CloudFileItem {
  key: string; // `${chatId}:${messageId}`
  chatId: string;
  chatTitle: string;
  messageId: number;
  name: string;
  caption: string;
  mimeType: string;
  size: number;
  date: number; // unix seconds
  category: Exclude<FileCategory, 'all'>;
  durationSec?: number;
  width?: number;
  height?: number;
  hasThumbnail: boolean;
  isPhoto: boolean;
  isVoice?: boolean;
}

export interface FavoriteFileRecord {
  key: string;
  chatId: string;
  chatTitle: string;
  messageId: number;
  name: string;
  caption: string;
  mimeType: string;
  size: number;
  date: number;
  category: Exclude<FileCategory, 'all'>;
  durationSec?: number;
  hasThumbnail: boolean;
  isPhoto: boolean;
  isVoice?: boolean;
  starredAt: number;
}

export type TransferDirection = 'upload' | 'download';

export type TransferStatus = 'active' | 'done' | 'error' | 'cancelled';

export interface TransferItem {
  id: string;
  name: string;
  direction: TransferDirection;
  loaded: number;
  total: number;
  status: TransferStatus;
  error?: string;
  abortController: AbortController;
}

export type ToastKind = 'info' | 'success' | 'error';

export interface ToastMessage {
  id: string;
  kind: ToastKind;
  text: string;
}

export interface AudioPlayerState {
  current: CloudFileItem | null;
  playlist: CloudFileItem[];
  index: number;
}
