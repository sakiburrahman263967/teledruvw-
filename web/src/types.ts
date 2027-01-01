export type ThemeMode = 'light' | 'dark';

export type NavSection = 'my-folders' | 'all-groups' | 'saved' | 'favorites' | 'contacts' | 'drive' | 'search';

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
  isPremium?: boolean;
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

export type FolderStructureMode = 'caption-path' | 'group-per-folder';

export interface ScannedFolderFile {
  id: string;
  file: File;
  name: string;
  relativePath: string;
  topLevelFolder: string;
  size: number;
  mimeType: string;
  category: Exclude<FileCategory, 'all'>;
  isHidden: boolean;
  isEmpty: boolean;
}

export interface ScannedFolderBatch {
  rootLabel: string;
  topLevelFolders: string[];
  hasDirectory: boolean;
  files: ScannedFolderFile[];
  scannedAt: number;
}

export interface FolderUploadConfig {
  destinationChatId: string;
  destinationChatTitle: string;
  structureMode: FolderStructureMode;
  skipHidden: boolean;
  concurrency: 1 | 2 | 3;
}

export type FolderUploadItemStatus =
  | 'pending'
  | 'uploading'
  | 'done'
  | 'failed'
  | 'skipped'
  | 'cancelled';

export interface FolderUploadItem {
  id: string;
  file: File;
  name: string;
  relativePath: string;
  topLevelFolder: string;
  size: number;
  status: FolderUploadItemStatus;
  loaded: number;
  total: number;
  destinationChatId?: string;
  destinationChatTitle?: string;
  reason?: string;
}

export type FolderQueueState =
  | 'idle'
  | 'running'
  | 'paused'
  | 'flood-wait'
  | 'network-paused'
  | 'done'
  | 'cancelled';

export type DuplicateDecision = 'skip' | 'upload';

export interface DuplicatePromptState {
  fileName: string;
  relativePath: string;
  destinationTitle: string;
  fileSize: number;
}

export interface FolderUploadSummary {
  label: string;
  uploaded: number;
  skipped: number;
  failed: number;
  cancelled: number;
  totalBytesUploaded: number;
  createdGroups: string[];
  issues: Array<{ relativePath: string; status: 'failed' | 'skipped'; reason: string }>;
}

export interface ContactItem {
  id: string;
  name: string;
  phone: string;
  normalizedPhone: string;
  email: string;
  address: string;
  note: string;
  isFavorite: boolean;
  createdAt: number;
  updatedAt: number;
}

export interface ResolvedContactPeer {
  userId: string;
  displayName: string;
  username: string;
  phone: string;
}

export type ChatMediaKind = 'photo' | 'video' | 'audio' | 'voice' | 'file' | 'contact' | 'location' | 'sticker';

export interface ChatMessageItem {
  id: number;
  chatId: string;
  text: string;
  date: number; // unix seconds
  out: boolean;
  mediaLabel?: string;
  mediaKind?: ChatMediaKind;
  mediaName?: string;
  mediaSize?: number;
  durationSec?: number;
}
