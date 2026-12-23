import bigInt from 'big-integer';
import { Buffer } from 'buffer';
import { Api, Logger, TelegramClient, password as tgPassword, sessions, utils } from 'telegram';
import { LogLevel } from 'telegram/extensions/Logger';
import type { EntityLike } from 'telegram/define';
import type {
  ChatMessageItem,
  CloudFileItem,
  DialogKind,
  DialogSummary,
  FileCategory,
  ResolvedContactPeer,
  StoredAuth,
  TelegramUserInfo,
} from '../types';
import { categorizeFile, extractFloodWaitSeconds } from '../utils/format';

const LARGE_FILE_THRESHOLD = 10 * 1024 * 1024; // 10 MB
const MAX_CACHED_MESSAGES = 800;
const THUMB_CONCURRENCY = 4;

type ProgressCallbackFn = {
  (progress: number): void;
  isCanceled?: boolean;
};

type DownloadProgressFn = {
  (received: bigInt.BigInteger, total: bigInt.BigInteger): void;
  isCanceled?: boolean;
};

class ConcurrencyQueue {
  private running = 0;
  private queue: Array<() => void> = [];

  constructor(private readonly limit: number) {}

  async run<T>(task: () => Promise<T>): Promise<T> {
    if (this.running >= this.limit) {
      await new Promise<void>((resolve) => this.queue.push(resolve));
    }
    this.running += 1;
    try {
      return await task();
    } finally {
      this.running -= 1;
      const next = this.queue.shift();
      if (next) next();
    }
  }
}

function createAbortError(): Error {
  const err = new Error('Cancelled');
  err.name = 'AbortError';
  return err;
}

export function isAbortError(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false;
  const record = err as Record<string, unknown>;
  const name = String(record.name ?? '');
  const msg = String(record.message ?? '').toUpperCase();
  return name === 'AbortError' || msg.includes('USER_CANCELED') || msg.includes('CANCELLED');
}

function isFileRefExpired(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false;
  const record = err as Record<string, unknown>;
  const msg = String(record.errorMessage ?? record.message ?? '').toUpperCase();
  return msg.includes('FILE_REFERENCE_EXPIRED') || msg.includes('FILE_REFERENCE_');
}

function toNumber(val: unknown): number {
  if (typeof val === 'number') return Number.isFinite(val) ? val : 0;
  if (bigInt.isInstance(val)) return val.toJSNumber();
  const parsed = Number(val);
  return Number.isFinite(parsed) ? parsed : 0;
}

function randomBigInt64(): bigInt.BigInteger {
  const bytes = new Uint8Array(8);
  crypto.getRandomValues(bytes);
  let hex = '';
  for (let i = 0; i < bytes.length; i += 1) {
    hex += bytes[i].toString(16).padStart(2, '0');
  }
  return bigInt(hex, 16);
}

function sleep(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(createAbortError());
      return;
    }
    const timer = window.setTimeout(() => {
      signal?.removeEventListener('abort', onAbort);
      resolve();
    }, ms);
    const onAbort = () => {
      window.clearTimeout(timer);
      reject(createAbortError());
    };
    signal?.addEventListener('abort', onAbort, { once: true });
  });
}

function toUint8Array(data: Uint8Array): Uint8Array<ArrayBuffer> {
  const copy = new Uint8Array(data.byteLength);
  copy.set(data);
  return copy;
}

function mapUser(user: Api.User): TelegramUserInfo {
  const firstName = user.firstName ?? '';
  const lastName = user.lastName ?? '';
  const username = user.username ?? '';
  const phone = user.phone ?? '';
  const displayName = [firstName, lastName].filter(Boolean).join(' ').trim() || username || phone || 'Telegram User';
  return {
    id: user.id.toString(),
    firstName,
    lastName,
    username,
    phone,
    displayName,
    isPremium: Boolean(user.premium),
  };
}

function getPhotoBytesSize(photo: Api.Photo): number {
  let best = 0;
  for (const s of photo.sizes ?? []) {
    if (s instanceof Api.PhotoSize) {
      if (s.size > best) best = s.size;
    } else if (s instanceof Api.PhotoSizeProgressive) {
      const last = s.sizes[s.sizes.length - 1] ?? 0;
      if (last > best) best = last;
    } else if (s instanceof Api.PhotoCachedSize) {
      if (s.bytes.length > best) best = s.bytes.length;
    }
  }
  return best;
}

function getPhotoDimensions(photo: Api.Photo): { width?: number; height?: number } {
  let width = 0;
  let height = 0;
  for (const s of photo.sizes ?? []) {
    if (
      s instanceof Api.PhotoSize ||
      s instanceof Api.PhotoSizeProgressive ||
      s instanceof Api.PhotoCachedSize
    ) {
      if (s.w * s.h > width * height) {
        width = s.w;
        height = s.h;
      }
    }
  }
  return width > 0 && height > 0 ? { width, height } : {};
}

function pickThumbnailSize(sizes: Api.TypePhotoSize[] | undefined): Api.TypePhotoSize | undefined {
  if (!sizes || sizes.length === 0) return undefined;
  const preferred = ['m', 'x', 's'];
  for (const type of preferred) {
    const match = sizes.find(
      (s) =>
        (s instanceof Api.PhotoSize ||
          s instanceof Api.PhotoSizeProgressive ||
          s instanceof Api.PhotoCachedSize) &&
        s.type === type,
    );
    if (match) return match;
  }
  return sizes.find(
    (s) =>
      s instanceof Api.PhotoSize ||
      s instanceof Api.PhotoSizeProgressive ||
      s instanceof Api.PhotoCachedSize,
  );
}

function buildFilterForCategory(category?: FileCategory): Api.TypeMessagesFilter | undefined {
  switch (category) {
    case 'images':
      return new Api.InputMessagesFilterPhotos();
    case 'videos':
      return new Api.InputMessagesFilterVideo();
    case 'audio':
      return new Api.InputMessagesFilterMusic();
    case 'docs':
      return new Api.InputMessagesFilterDocument();
    default:
      return undefined;
  }
}

function extensionFromMime(mime: string): string {
  const map: Record<string, string> = {
    'image/jpeg': 'jpg',
    'image/png': 'png',
    'image/webp': 'webp',
    'image/gif': 'gif',
    'video/mp4': 'mp4',
    'video/webm': 'webm',
    'video/x-matroska': 'mkv',
    'video/quicktime': 'mov',
    'audio/mpeg': 'mp3',
    'audio/mp4': 'm4a',
    'audio/ogg': 'ogg',
    'audio/opus': 'opus',
    'audio/flac': 'flac',
    'audio/wav': 'wav',
    'audio/aac': 'aac',
    'application/pdf': 'pdf',
    'application/zip': 'zip',
    'text/plain': 'txt',
    'text/vcard': 'vcf',
    'text/x-vcard': 'vcf',
  };
  return map[mime.toLowerCase()] ?? '';
}

function mapMessageToFile(msg: Api.Message, chatId: string, chatTitle: string): CloudFileItem | null {
  const media = msg.media;
  if (!media) return null;

  const caption = (msg.message ?? '').trim();
  const key = `${chatId}:${msg.id}`;

  if (media instanceof Api.MessageMediaPhoto && media.photo instanceof Api.Photo) {
    const photo = media.photo;
    const dims = getPhotoDimensions(photo);
    const hasThumb = Boolean(pickThumbnailSize(photo.sizes));
    return {
      key,
      chatId,
      chatTitle,
      messageId: msg.id,
      name: `Photo_${msg.id}.jpg`,
      caption,
      mimeType: 'image/jpeg',
      size: getPhotoBytesSize(photo),
      date: msg.date,
      category: 'images',
      width: dims.width,
      height: dims.height,
      hasThumbnail: hasThumb,
      isPhoto: true,
    };
  }

  if (media instanceof Api.MessageMediaDocument && media.document instanceof Api.Document) {
    const doc = media.document;
    const mimeType = doc.mimeType || 'application/octet-stream';

    // Skip stickers (animated/static)
    const isSticker = doc.attributes.some((a) => a instanceof Api.DocumentAttributeSticker);
    if (isSticker) return null;

    let fileName = '';
    let durationSec: number | undefined;
    let width: number | undefined;
    let height: number | undefined;
    let isVoice = false;
    let audioTitle = '';
    let audioPerformer = '';

    for (const attr of doc.attributes) {
      if (attr instanceof Api.DocumentAttributeFilename && attr.fileName) {
        fileName = attr.fileName;
      } else if (attr instanceof Api.DocumentAttributeVideo) {
        durationSec = toNumber(attr.duration);
        width = attr.w;
        height = attr.h;
      } else if (attr instanceof Api.DocumentAttributeAudio) {
        durationSec = toNumber(attr.duration);
        isVoice = Boolean(attr.voice);
        audioTitle = attr.title ?? '';
        audioPerformer = attr.performer ?? '';
      }
    }

    if (!fileName) {
      const ext = extensionFromMime(mimeType);
      if (isVoice) {
        fileName = `Voice_${msg.id}.${ext || 'ogg'}`;
      } else if (audioTitle) {
        const label = audioPerformer ? `${audioPerformer} - ${audioTitle}` : audioTitle;
        fileName = ext ? `${label}.${ext}` : label;
      } else {
        fileName = ext ? `File_${msg.id}.${ext}` : `File_${msg.id}`;
      }
    }

    const category = categorizeFile(mimeType, fileName, false);
    const hasThumbnail = Boolean(pickThumbnailSize(doc.thumbs));

    return {
      key,
      chatId,
      chatTitle,
      messageId: msg.id,
      name: fileName,
      caption,
      mimeType,
      size: toNumber(doc.size),
      date: msg.date,
      category,
      durationSec,
      width,
      height,
      hasThumbnail,
      isPhoto: false,
      isVoice,
    };
  }

  return null;
}

async function probeMediaMetadata(
  file: File,
): Promise<{ duration?: number; width?: number; height?: number }> {
  const isVideo = file.type.startsWith('video/');
  const isAudio = file.type.startsWith('audio/');
  if (!isVideo && !isAudio) return {};

  const url = URL.createObjectURL(file);
  try {
    return await new Promise((resolve) => {
      const el = document.createElement(isVideo ? 'video' : 'audio');
      el.preload = 'metadata';
      const timer = window.setTimeout(() => {
        el.src = '';
        resolve({});
      }, 2500);
      el.onloadedmetadata = () => {
        window.clearTimeout(timer);
        const duration = Number.isFinite(el.duration) ? Math.round(el.duration) : undefined;
        if (el instanceof HTMLVideoElement && el.videoWidth > 0 && el.videoHeight > 0) {
          resolve({ duration, width: el.videoWidth, height: el.videoHeight });
        } else {
          resolve({ duration });
        }
      };
      el.onerror = () => {
        window.clearTimeout(timer);
        resolve({});
      };
      el.src = url;
    });
  } finally {
    URL.revokeObjectURL(url);
  }
}

function summarizeLastMessage(msg?: Api.Message): string {
  if (!msg) return '';
  if (msg.message && msg.message.trim()) return msg.message.trim();
  const media = msg.media;
  if (media instanceof Api.MessageMediaPhoto) return 'Photo';
  if (media instanceof Api.MessageMediaDocument && media.document instanceof Api.Document) {
    const fn = media.document.attributes.find(
      (a): a is Api.DocumentAttributeFilename => a instanceof Api.DocumentAttributeFilename,
    );
    if (fn?.fileName) return fn.fileName;
    if (media.document.mimeType?.startsWith('video/')) return 'Video';
    if (media.document.mimeType?.startsWith('audio/')) return 'Audio';
    return 'Document';
  }
  return '';
}

class TelegramService {
  private client: TelegramClient | null = null;
  private currentUser: TelegramUserInfo | null = null;
  private pendingApiId = 0;
  private pendingApiHash = '';

  private entityMap = new Map<string, EntityLike>();
  private dialogTitleMap = new Map<string, string>();
  private messageCache = new Map<string, Api.Message>();

  private avatarCache = new Map<string, string | null>();
  private avatarInflight = new Map<string, Promise<string | null>>();

  private thumbCache = new Map<string, string | null>();
  private thumbInflight = new Map<string, Promise<string | null>>();

  private managedUrls = new Set<string>();
  private mediaQueue = new ConcurrencyQueue(THUMB_CONCURRENCY);
  private floodSurfaceCount = 0;
  private savedFloodThreshold = 15;

  private async withSurfacedFloodWait<T>(enabled: boolean, fn: () => Promise<T>): Promise<T> {
    if (!enabled || !this.client) return fn();
    const client = this.client;
    if (this.floodSurfaceCount === 0) {
      this.savedFloodThreshold = client.floodSleepThreshold;
      client.floodSleepThreshold = 0;
    }
    this.floodSurfaceCount += 1;
    try {
      return await fn();
    } finally {
      this.floodSurfaceCount = Math.max(0, this.floodSurfaceCount - 1);
      if (this.floodSurfaceCount === 0 && this.client === client) {
        client.floodSleepThreshold = this.savedFloodThreshold;
      }
    }
  }

  private createClient(apiId: number, apiHash: string, sessionString: string): TelegramClient {
    const stringSession = new sessions.StringSession(sessionString);
    return new TelegramClient(stringSession, apiId, apiHash, {
      connectionRetries: 5,
      useWSS: true,
      autoReconnect: true,
      floodSleepThreshold: 0,
      baseLogger: new Logger(LogLevel.ERROR),
      deviceModel: 'Teledruvw Web',
      systemVersion: 'Browser',
      appVersion: '1.0.29',
    });
  }

  private async resetClient(): Promise<void> {
    if (this.client) {
      try {
        await this.client.disconnect();
      } catch {
        // ignore disconnect errors
      }
      this.client = null;
    }
    this.currentUser = null;
    this.entityMap.clear();
    this.dialogTitleMap.clear();
    this.messageCache.clear();
    this.avatarInflight.clear();
    this.thumbInflight.clear();
    this.revokeAllObjectUrls();
  }

  revokeAllObjectUrls(): void {
    for (const url of this.managedUrls) {
      URL.revokeObjectURL(url);
    }
    this.managedUrls.clear();
    this.avatarCache.clear();
    this.thumbCache.clear();
  }

  private cacheMessage(key: string, msg: Api.Message): void {
    if (this.messageCache.has(key)) {
      this.messageCache.delete(key);
    }
    this.messageCache.set(key, msg);
    while (this.messageCache.size > MAX_CACHED_MESSAGES) {
      const oldestKey = this.messageCache.keys().next().value;
      if (!oldestKey) break;
      this.messageCache.delete(oldestKey);
    }
  }

  private requireClient(): TelegramClient {
    if (!this.client) {
      throw new Error('Not connected to Telegram. Please sign in again.');
    }
    return this.client;
  }

  getSessionString(): string {
    const client = this.requireClient();
    return (client.session as sessions.StringSession).save();
  }

  async restoreSession(auth: StoredAuth): Promise<TelegramUserInfo> {
    await this.resetClient();
    const client = this.createClient(auth.apiId, auth.apiHash, auth.sessionString);
    await client.connect();
    const authorized = await client.checkAuthorization();
    if (!authorized) {
      await client.disconnect();
      throw new Error('SESSION_REVOKED');
    }
    client.floodSleepThreshold = 15;
    const me = await client.getMe();
    const userInfo = mapUser(me);
    this.client = client;
    this.currentUser = userInfo;
    this.entityMap.set(userInfo.id, me);
    this.dialogTitleMap.set(userInfo.id, 'Saved Messages');
    return userInfo;
  }

  async sendLoginCode(
    apiId: number,
    apiHash: string,
    phoneNumber: string,
    forceSMS = false,
  ): Promise<{ phoneCodeHash: string; isCodeViaApp: boolean }> {
    const needNewClient =
      !this.client ||
      this.pendingApiId !== apiId ||
      this.pendingApiHash !== apiHash ||
      !this.client.connected;

    if (needNewClient) {
      await this.resetClient();
      const client = this.createClient(apiId, apiHash, '');
      await client.connect();
      this.client = client;
      this.pendingApiId = apiId;
      this.pendingApiHash = apiHash;
    }

    const client = this.requireClient();
    const result = await client.sendCode({ apiId, apiHash }, phoneNumber.trim(), forceSMS);
    return result;
  }

  async signInWithCode(
    phoneNumber: string,
    phoneCodeHash: string,
    phoneCode: string,
  ): Promise<
    | { status: 'authorized'; user: TelegramUserInfo; sessionString: string }
    | { status: 'password_required'; hint?: string }
  > {
    const client = this.requireClient();
    try {
      const auth = await client.invoke(
        new Api.auth.SignIn({
          phoneNumber: phoneNumber.trim(),
          phoneCodeHash,
          phoneCode: phoneCode.trim(),
        }),
      );
      if (auth instanceof Api.auth.AuthorizationSignUpRequired) {
        throw new Error(
          'This phone number is not registered on Telegram. Please create an account in the official Telegram app first.',
        );
      }
      client.floodSleepThreshold = 15;
      const me = await client.getMe();
      const userInfo = mapUser(me);
      this.currentUser = userInfo;
      this.entityMap.set(userInfo.id, me);
      this.dialogTitleMap.set(userInfo.id, 'Saved Messages');
      return {
        status: 'authorized',
        user: userInfo,
        sessionString: this.getSessionString(),
      };
    } catch (err) {
      const msg =
        err && typeof err === 'object'
          ? String((err as Record<string, unknown>).errorMessage ?? (err as Record<string, unknown>).message ?? '')
          : '';
      if (msg.includes('SESSION_PASSWORD_NEEDED')) {
        let hint: string | undefined;
        try {
          const pwd = await client.invoke(new Api.account.GetPassword());
          hint = pwd.hint || undefined;
        } catch {
          // ignore hint lookup failure
        }
        return { status: 'password_required', hint };
      }
      throw err;
    }
  }

  async signInWithPassword(
    plainPassword: string,
  ): Promise<{ user: TelegramUserInfo; sessionString: string }> {
    const client = this.requireClient();
    const pwdInfo = await client.invoke(new Api.account.GetPassword());
    const srpCheck = await tgPassword.computeCheck(pwdInfo, plainPassword);
    await client.invoke(new Api.auth.CheckPassword({ password: srpCheck }));
    client.floodSleepThreshold = 15;
    const me = await client.getMe();
    const userInfo = mapUser(me);
    this.currentUser = userInfo;
    this.entityMap.set(userInfo.id, me);
    this.dialogTitleMap.set(userInfo.id, 'Saved Messages');
    return {
      user: userInfo,
      sessionString: this.getSessionString(),
    };
  }

  async logout(): Promise<void> {
    if (this.client) {
      try {
        await this.client.invoke(new Api.auth.LogOut());
      } catch {
        // still disconnect and clear local state
      }
    }
    await this.resetClient();
  }

  async getDialogs(limit = 150): Promise<DialogSummary[]> {
    const client = this.requireClient();
    const dialogs = await client.getDialogs({ limit });
    const myId = this.currentUser?.id ?? '';
    const summaries: DialogSummary[] = [];
    let hasSaved = false;

    for (const d of dialogs) {
      if (!d.id) continue;
      const id = d.id.toString();
      const entity = d.entity;
      const isSelf = id === myId || (entity instanceof Api.User && Boolean(entity.self));

      let kind: DialogKind = 'user';
      if (isSelf) {
        kind = 'saved';
        hasSaved = true;
      } else if (d.isChannel && !d.isGroup) {
        kind = 'channel';
      } else if (d.isGroup) {
        kind = 'group';
      }

      const title = isSelf ? 'Saved Messages' : (d.title || d.name || 'Untitled').trim();
      const username =
        entity instanceof Api.User || entity instanceof Api.Channel
          ? entity.username || undefined
          : undefined;

      if (entity) {
        this.entityMap.set(id, entity);
      } else if (d.inputEntity) {
        this.entityMap.set(id, d.inputEntity);
      }
      this.dialogTitleMap.set(id, title);

      summaries.push({
        id,
        title,
        kind,
        lastMessage: summarizeLastMessage(d.message),
        lastDate: d.date || 0,
        unreadCount: d.unreadCount || 0,
        isPinned: Boolean(d.pinned),
        isArchived: Boolean(d.archived),
        username,
      });
    }

    if (!hasSaved && myId) {
      summaries.unshift({
        id: myId,
        title: 'Saved Messages',
        kind: 'saved',
        lastMessage: 'Your private Telegram cloud',
        lastDate: Math.floor(Date.now() / 1000),
        unreadCount: 0,
        isPinned: true,
        isArchived: false,
      });
      this.dialogTitleMap.set(myId, 'Saved Messages');
    }

    return summaries;
  }

  async createFolder(
    title: string,
    isChannel: boolean,
    surfaceFloodWait = false,
  ): Promise<DialogSummary> {
    const client = this.requireClient();
    const cleaned = title.trim();
    if (!cleaned) {
      throw new Error('Folder name cannot be empty.');
    }

    const updates = await this.withSurfacedFloodWait(surfaceFloodWait, () =>
      client.invoke(
        new Api.channels.CreateChannel({
          title: cleaned,
          about: 'Teledruvw personal cloud folder',
          broadcast: isChannel,
          megagroup: !isChannel,
        }),
      ),
    );

    let createdChannel: Api.Channel | undefined;
    if (updates instanceof Api.Updates || updates instanceof Api.UpdatesCombined) {
      createdChannel = updates.chats.find(
        (c): c is Api.Channel => c instanceof Api.Channel,
      );
    }

    if (!createdChannel) {
      throw new Error('Folder was created, please refresh your list.');
    }

    const markedId = utils.getPeerId(createdChannel, true);
    this.entityMap.set(markedId, createdChannel);
    this.dialogTitleMap.set(markedId, createdChannel.title);

    return {
      id: markedId,
      title: createdChannel.title,
      kind: isChannel ? 'channel' : 'group',
      lastMessage: 'Empty folder',
      lastDate: Math.floor(Date.now() / 1000),
      unreadCount: 0,
      isPinned: false,
      isArchived: false,
      username: createdChannel.username || undefined,
    };
  }

  private async resolveEntity(chatId: string): Promise<EntityLike> {
    const cached = this.entityMap.get(chatId);
    if (cached) return cached;
    if (this.currentUser && chatId === this.currentUser.id) return 'me';
    const client = this.requireClient();
    const peer = utils.getPeer(bigInt(chatId));
    const entity = await client.getInputEntity(peer);
    this.entityMap.set(chatId, entity);
    return entity;
  }

  async getDialogAvatarUrl(chatId: string): Promise<string | null> {
    if (this.avatarCache.has(chatId)) {
      return this.avatarCache.get(chatId) ?? null;
    }
    const existing = this.avatarInflight.get(chatId);
    if (existing) return existing;

    const promise = this.mediaQueue
      .run(async () => {
        try {
          const client = this.requireClient();
          const entity = await this.resolveEntity(chatId);
          const buf = await client.downloadProfilePhoto(entity, { isBig: false });
          if (buf && buf instanceof Uint8Array && buf.byteLength > 0) {
            const url = URL.createObjectURL(new Blob([toUint8Array(buf)], { type: 'image/jpeg' }));
            this.managedUrls.add(url);
            this.avatarCache.set(chatId, url);
            return url;
          }
          this.avatarCache.set(chatId, null);
          return null;
        } catch {
          this.avatarCache.set(chatId, null);
          return null;
        }
      })
      .finally(() => {
        this.avatarInflight.delete(chatId);
      });

    this.avatarInflight.set(chatId, promise);
    return promise;
  }

  async getMessages(
    chatId: string,
    chatTitle: string,
    opts: { limit?: number; offsetId?: number; search?: string; category?: FileCategory } = {},
  ): Promise<{ items: CloudFileItem[]; hasMore: boolean; nextOffsetId: number }> {
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);
    const batchLimit = opts.limit ?? 60;
    const trimmedSearch = (opts.search ?? '').trim();

    const filter = buildFilterForCategory(opts.category);
    const list = await client.getMessages(entity, {
      limit: batchLimit,
      offsetId: opts.offsetId ?? 0,
      ...(trimmedSearch ? { search: trimmedSearch } : {}),
      ...(filter ? { filter } : {}),
    });

    const items: CloudFileItem[] = [];
    let minId = opts.offsetId ?? 0;

    for (const msg of list) {
      if (!(msg instanceof Api.Message)) continue;
      if (minId === 0 || msg.id < minId) {
        minId = msg.id;
      }
      const mapped = mapMessageToFile(msg, chatId, chatTitle);
      if (mapped) {
        this.cacheMessage(mapped.key, msg);
        items.push(mapped);
      }
    }

    const hasMore = list.length >= batchLimit && minId > 1;
    return { items, hasMore, nextOffsetId: minId };
  }

  async findLatestContactsBackup(savedChatId: string): Promise<CloudFileItem | null> {
    const isBackupCandidate = (item: CloudFileItem): boolean => {
      const name = item.name.toLowerCase();
      const mime = item.mimeType.toLowerCase();
      const caption = item.caption.toLowerCase();
      return (
        name.endsWith('.vcf') ||
        mime.includes('vcard') ||
        name.includes('teledruvw_contacts') ||
        caption.includes('teledruvw contacts backup')
      );
    };

    const byKey = new Map<string, CloudFileItem>();
    const collect = (items: CloudFileItem[]) => {
      for (const item of items) {
        if (isBackupCandidate(item)) {
          byKey.set(item.key, item);
        }
      }
    };

    // 1. Scan recent documents without search filter (avoids underscore tokenization issues)
    const recentDocs = await this.getMessages(savedChatId, 'Saved Messages', {
      limit: 100,
      category: 'docs',
    });
    collect(recentDocs.items);

    // 2. Also search by backup prefix in case it is older than the latest 100 docs
    if (byKey.size === 0) {
      const searchedDocs = await this.getMessages(savedChatId, 'Saved Messages', {
        limit: 40,
        category: 'docs',
        search: 'teledruvw_contacts',
      });
      collect(searchedDocs.items);
    }

    // 3. Broad fallback search without document filter
    if (byKey.size === 0) {
      const broad = await this.getMessages(savedChatId, 'Saved Messages', {
        limit: 40,
        search: 'teledruvw_contacts',
      });
      collect(broad.items);
    }

    if (byKey.size === 0) return null;

    return [...byKey.values()].sort((a, b) => {
      if (b.date !== a.date) return b.date - a.date;
      return b.messageId - a.messageId;
    })[0];
  }

  async getTelegramContacts(): Promise<{
    contacts: Array<{
      name: string;
      phone: string;
      email: string;
      address: string;
      note: string;
      isFavorite?: boolean;
    }>;
    totalReturned: number;
    skippedHiddenPhone: number;
  }> {
    const client = this.requireClient();
    const result = await client.invoke(new Api.contacts.GetContacts({ hash: bigInt.zero }));
    if (!(result instanceof Api.contacts.Contacts)) {
      return { contacts: [], totalReturned: 0, skippedHiddenPhone: 0 };
    }

    const contacts: Array<{
      name: string;
      phone: string;
      email: string;
      address: string;
      note: string;
      isFavorite?: boolean;
    }> = [];
    let totalReturned = 0;
    let skippedHiddenPhone = 0;

    for (const userObj of result.users) {
      if (!(userObj instanceof Api.User)) continue;
      if (userObj.self || userObj.deleted || userObj.bot) continue;
      totalReturned += 1;

      const rawPhone = (userObj.phone ?? '').trim();
      const digits = rawPhone.replace(/\D/g, '');
      if (digits.length < 6) {
        skippedHiddenPhone += 1;
        continue;
      }

      const fullName = [userObj.firstName, userObj.lastName]
        .filter((part): part is string => Boolean(part && part.trim()))
        .join(' ')
        .trim();
      const username = (userObj.username ?? '').trim();
      const phone = rawPhone.startsWith('+') ? rawPhone : `+${digits}`;

      contacts.push({
        name: fullName || (username ? `@${username}` : phone),
        phone,
        email: '',
        address: '',
        note: username ? `@${username}` : '',
      });
    }

    return { contacts, totalReturned, skippedHiddenPhone };
  }

  async resolveContactUser(
    phone: string,
    noteOrUsername?: string,
  ): Promise<ResolvedContactPeer | null> {
    const client = this.requireClient();
    const targetDigits = phone.replace(/\D/g, '');
    const matchTail = targetDigits.length >= 10 ? targetDigits.slice(-10) : targetDigits;

    const extractPeer = (userObj: Api.User): ResolvedContactPeer => {
      const idStr = userObj.id.toString();
      this.entityMap.set(idStr, userObj);
      const displayName =
        [userObj.firstName, userObj.lastName]
          .filter((p): p is string => Boolean(p && p.trim()))
          .join(' ')
          .trim() ||
        userObj.username ||
        phone;
      const rawPhone = (userObj.phone ?? '').trim();
      return {
        userId: idStr,
        displayName,
        username: (userObj.username ?? '').trim(),
        phone: rawPhone ? (rawPhone.startsWith('+') ? rawPhone : `+${rawPhone}`) : phone,
      };
    };

    // 1. Fast match from the user's Telegram contacts list
    try {
      const result = await client.invoke(new Api.contacts.GetContacts({ hash: bigInt.zero }));
      if (result instanceof Api.contacts.Contacts && matchTail.length >= 6) {
        for (const u of result.users) {
          if (!(u instanceof Api.User) || u.deleted || u.bot || u.self) continue;
          const uDigits = (u.phone ?? '').replace(/\D/g, '');
          const uTail = uDigits.length >= 10 ? uDigits.slice(-10) : uDigits;
          if (uDigits && (uDigits === targetDigits || (uTail.length >= 10 && uTail === matchTail))) {
            return extractPeer(u);
          }
        }
      }
    } catch {
      // continue to fallback resolution
    }

    // 2. Try ResolvePhone
    if (targetDigits.length >= 6) {
      try {
        const resolved = await client.invoke(new Api.contacts.ResolvePhone({ phone: targetDigits }));
        if (resolved instanceof Api.contacts.ResolvedPeer) {
          const userObj = resolved.users.find(
            (u): u is Api.User => u instanceof Api.User && !u.deleted,
          );
          if (userObj) return extractPeer(userObj);
        }
      } catch {
        // user may hide phone from resolution or not be registered
      }
    }

    // 3. Fallback: Resolve @username from note if available
    const usernameMatch = (noteOrUsername ?? '').match(/@([a-zA-Z0-9_]{4,32})/);
    if (usernameMatch) {
      try {
        const resolved = await client.invoke(
          new Api.contacts.ResolveUsername({ username: usernameMatch[1] }),
        );
        if (resolved instanceof Api.contacts.ResolvedPeer) {
          const userObj = resolved.users.find(
            (u): u is Api.User => u instanceof Api.User && !u.deleted,
          );
          if (userObj) return extractPeer(userObj);
        }
      } catch {
        // ignore
      }
    }

    return null;
  }

  private mapChatMessage(msg: Api.Message, chatId: string): ChatMessageItem | null {
    const text = (msg.message ?? '').trim();
    let mediaLabel: string | undefined;
    let mediaKind: ChatMessageItem['mediaKind'];
    let mediaName: string | undefined;
    let mediaSize: number | undefined;
    let durationSec: number | undefined;

    if (msg.media instanceof Api.MessageMediaPhoto) {
      mediaKind = 'photo';
      mediaLabel = 'Photo';
      if (msg.media.photo instanceof Api.Photo) {
        mediaSize = getPhotoBytesSize(msg.media.photo);
      }
    } else if (msg.media instanceof Api.MessageMediaDocument && msg.media.document instanceof Api.Document) {
      const doc = msg.media.document;
      const mime = (doc.mimeType ?? '').toLowerCase();
      mediaSize = toNumber(doc.size);

      let isVoice = false;
      let isSticker = false;
      for (const attr of doc.attributes) {
        if (attr instanceof Api.DocumentAttributeFilename && attr.fileName) {
          mediaName = attr.fileName;
        } else if (attr instanceof Api.DocumentAttributeAudio) {
          durationSec = toNumber(attr.duration);
          isVoice = Boolean(attr.voice);
          if (!mediaName && attr.title) {
            mediaName = attr.performer ? `${attr.performer} - ${attr.title}` : attr.title;
          }
        } else if (attr instanceof Api.DocumentAttributeVideo) {
          durationSec = toNumber(attr.duration);
        } else if (attr instanceof Api.DocumentAttributeSticker) {
          isSticker = true;
          mediaLabel = attr.alt ? `${attr.alt} Sticker` : 'Sticker';
        }
      }

      if (isSticker) {
        mediaKind = 'sticker';
      } else if (isVoice) {
        mediaKind = 'voice';
        mediaLabel = 'Voice message';
      } else if (mime.startsWith('video/')) {
        mediaKind = 'video';
        mediaLabel = mediaName || 'Video';
      } else if (mime.startsWith('audio/')) {
        mediaKind = 'audio';
        mediaLabel = mediaName || 'Audio';
      } else {
        mediaKind = 'file';
        mediaLabel = mediaName || 'Document';
      }
    } else if (msg.media instanceof Api.MessageMediaContact) {
      mediaKind = 'contact';
      mediaName = [msg.media.firstName, msg.media.lastName].filter(Boolean).join(' ').trim() || msg.media.phoneNumber;
      mediaLabel = mediaName;
    } else if (msg.media instanceof Api.MessageMediaGeo || msg.media instanceof Api.MessageMediaGeoLive) {
      mediaKind = 'location';
      mediaLabel = 'Location';
    } else if (msg.media) {
      mediaKind = 'file';
      mediaLabel = 'Attachment';
    }

    if (!text && !mediaLabel) return null;
    return {
      id: msg.id,
      chatId,
      text,
      date: msg.date,
      out: Boolean(msg.out),
      mediaLabel,
      mediaKind,
      mediaName,
      mediaSize,
      durationSec,
    };
  }

  async getChatMessages(chatId: string, limit = 60): Promise<ChatMessageItem[]> {
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);
    const list = await client.getMessages(entity, { limit });
    const items: ChatMessageItem[] = [];
    for (const msg of list) {
      if (!(msg instanceof Api.Message)) continue;
      const mapped = this.mapChatMessage(msg, chatId);
      if (mapped) items.push(mapped);
    }
    return items.reverse();
  }

  async sendTextMessage(chatId: string, text: string): Promise<ChatMessageItem> {
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);
    const sent = await client.sendMessage(entity, { message: text });
    const mapped = this.mapChatMessage(sent, chatId);
    return (
      mapped ?? {
        id: sent.id,
        chatId,
        text,
        date: sent.date || Math.floor(Date.now() / 1000),
        out: true,
      }
    );
  }

  async sendVoiceMessage(
    chatId: string,
    audioBlob: Blob,
    durationSec: number,
  ): Promise<ChatMessageItem> {
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);

    const mimeType = audioBlob.type || 'audio/ogg';
    const ext = mimeType.includes('ogg')
      ? 'ogg'
      : mimeType.includes('mp4') || mimeType.includes('m4a')
        ? 'm4a'
        : 'webm';
    const fileName = `voice_${Date.now()}.${ext}`;
    const total = audioBlob.size;
    if (total <= 0) {
      throw new Error('Recorded voice message is empty.');
    }

    const arrayBuf = await audioBlob.arrayBuffer();
    const bytes = new Uint8Array(arrayBuf);
    const partSize = Math.min(512 * 1024, Math.max(64 * 1024, utils.getAppropriatedPartSize(bigInt(total)) * 1024));
    const partCount = Math.ceil(total / partSize);
    const fileId = randomBigInt64();

    for (let partIndex = 0; partIndex < partCount; partIndex += 1) {
      const start = partIndex * partSize;
      const end = Math.min(start + partSize, total);
      const chunk = bytes.subarray(start, end);
      await client.invoke(
        new Api.upload.SaveFilePart({
          fileId,
          filePart: partIndex,
          bytes: Buffer.from(chunk),
        }),
      );
    }

    const inputFile = new Api.InputFile({
      id: fileId,
      parts: partCount,
      name: fileName,
      md5Checksum: '',
    });

    const safeDuration = Math.max(1, Math.round(durationSec));
    const media = new Api.InputMediaUploadedDocument({
      file: inputFile,
      mimeType: ext === 'ogg' ? 'audio/ogg' : mimeType,
      attributes: [
        new Api.DocumentAttributeAudio({
          duration: safeDuration,
          voice: true,
        }),
        new Api.DocumentAttributeFilename({ fileName }),
      ],
    });

    const sent = await client.sendFile(entity, {
      file: media,
      voiceNote: true,
    });

    if (sent instanceof Api.Message) {
      const mapped = this.mapChatMessage(sent, chatId);
      if (mapped) return mapped;
    }

    return {
      id: sent.id,
      chatId,
      text: '',
      date: Math.floor(Date.now() / 1000),
      out: true,
      mediaKind: 'voice',
      mediaLabel: 'Voice message',
      mediaName: fileName,
      mediaSize: total,
      durationSec: safeDuration,
    };
  }

  async searchGlobal(query: string, limit = 60): Promise<CloudFileItem[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];
    const client = this.requireClient();

    const res = await client.invoke(
      new Api.messages.SearchGlobal({
        q: trimmed,
        filter: new Api.InputMessagesFilterEmpty(),
        minDate: 0,
        maxDate: 0,
        offsetRate: 0,
        offsetPeer: new Api.InputPeerEmpty(),
        offsetId: 0,
        limit,
      }),
    );

    const titles = new Map<string, string>(this.dialogTitleMap);
    const myId = this.currentUser?.id ?? '';

    if ('chats' in res && Array.isArray(res.chats)) {
      for (const chat of res.chats) {
        const id = utils.getPeerId(chat, true);
        this.entityMap.set(id, chat);
        if ('title' in chat && chat.title) {
          titles.set(id, chat.title);
          this.dialogTitleMap.set(id, chat.title);
        }
      }
    }
    if ('users' in res && Array.isArray(res.users)) {
      for (const user of res.users) {
        if (user instanceof Api.User) {
          const id = utils.getPeerId(user, true);
          this.entityMap.set(id, user);
          const label = id === myId ? 'Saved Messages' : mapUser(user).displayName;
          titles.set(id, label);
          this.dialogTitleMap.set(id, label);
        }
      }
    }

    const items: CloudFileItem[] = [];
    const messages = 'messages' in res && Array.isArray(res.messages) ? res.messages : [];
    for (const raw of messages) {
      if (!(raw instanceof Api.Message)) continue;
      const peerId = raw.peerId ? utils.getPeerId(raw.peerId, true) : '';
      if (!peerId) continue;
      const title = titles.get(peerId) ?? 'Telegram Chat';
      const mapped = mapMessageToFile(raw, peerId, title);
      if (mapped) {
        this.cacheMessage(mapped.key, raw);
        items.push(mapped);
      }
    }

    return items;
  }

  private async getMessage(
    chatId: string,
    messageId: number,
    forceRefresh = false,
  ): Promise<Api.Message | null> {
    const key = `${chatId}:${messageId}`;
    if (!forceRefresh) {
      const cached = this.messageCache.get(key);
      if (cached) return cached;
    }
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);
    const list = await client.getMessages(entity, { ids: [messageId] });
    const msg = list[0];
    if (msg instanceof Api.Message) {
      this.cacheMessage(key, msg);
      return msg;
    }
    return null;
  }

  async getThumbnailUrl(item: CloudFileItem): Promise<string | null> {
    if (!item.hasThumbnail) return null;
    if (this.thumbCache.has(item.key)) {
      return this.thumbCache.get(item.key) ?? null;
    }
    const inflight = this.thumbInflight.get(item.key);
    if (inflight) return inflight;

    const promise = this.mediaQueue
      .run(async () => {
        try {
          const client = this.requireClient();
          const msg = await this.getMessage(item.chatId, item.messageId);
          if (!msg || !msg.media) {
            this.thumbCache.set(item.key, null);
            return null;
          }

          let sizes: Api.TypePhotoSize[] | undefined;
          if (msg.media instanceof Api.MessageMediaPhoto && msg.media.photo instanceof Api.Photo) {
            sizes = msg.media.photo.sizes;
          } else if (
            msg.media instanceof Api.MessageMediaDocument &&
            msg.media.document instanceof Api.Document
          ) {
            sizes = msg.media.document.thumbs;
          }

          const thumb = pickThumbnailSize(sizes);
          if (!thumb) {
            this.thumbCache.set(item.key, null);
            return null;
          }

          const data = await client.downloadMedia(msg, { thumb });
          if (data && data instanceof Uint8Array && data.byteLength > 0) {
            const url = URL.createObjectURL(new Blob([toUint8Array(data)], { type: 'image/jpeg' }));
            this.managedUrls.add(url);
            this.thumbCache.set(item.key, url);
            return url;
          }
          this.thumbCache.set(item.key, null);
          return null;
        } catch {
          return null;
        }
      })
      .finally(() => {
        this.thumbInflight.delete(item.key);
      });

    this.thumbInflight.set(item.key, promise);
    return promise;
  }

  async downloadFileBlob(
    item: CloudFileItem,
    onProgress?: (loaded: number, total: number) => void,
    signal?: AbortSignal,
  ): Promise<{ blob: Blob; url: string }> {
    const attempt = async (forceRefresh: boolean): Promise<{ blob: Blob; url: string }> => {
      if (signal?.aborted) throw createAbortError();
      const client = this.requireClient();
      const msg = await this.getMessage(item.chatId, item.messageId, forceRefresh);
      if (!msg || !msg.media) {
        throw new Error('File message could not be found in this chat.');
      }

      const total = item.size > 0 ? item.size : 0;

      if (item.isPhoto || msg.media instanceof Api.MessageMediaPhoto) {
        const progressCb: DownloadProgressFn = (received, full) => {
          if (signal?.aborted) {
            progressCb.isCanceled = true;
            return;
          }
          const loadedNum = toNumber(received);
          const totalNum = toNumber(full) || total;
          onProgress?.(loadedNum, totalNum);
        };
        const onAbort = () => {
          progressCb.isCanceled = true;
        };
        signal?.addEventListener('abort', onAbort, { once: true });
        try {
          const data = await client.downloadMedia(msg, { progressCallback: progressCb });
          if (signal?.aborted) throw createAbortError();
          if (!(data instanceof Uint8Array)) {
            throw new Error('Failed to download photo.');
          }
          const blob = new Blob([toUint8Array(data)], { type: item.mimeType || 'image/jpeg' });
          onProgress?.(blob.size, blob.size);
          return { blob, url: URL.createObjectURL(blob) };
        } finally {
          signal?.removeEventListener('abort', onAbort);
        }
      }

      // Chunked download via iterDownload for documents so cancellation stops promptly
      const requestSize = total > 8 * 1024 * 1024 ? 512 * 1024 : 256 * 1024;
      const iter = client.iterDownload({
        file: msg.media,
        requestSize,
        ...(total > 0 ? { fileSize: bigInt(total) } : {}),
      });

      const chunks: Uint8Array<ArrayBuffer>[] = [];
      let loaded = 0;

      try {
        for await (const chunk of iter) {
          if (signal?.aborted) {
            await iter.close().catch(() => undefined);
            throw createAbortError();
          }
          if (chunk && chunk.byteLength > 0) {
            const copy = toUint8Array(chunk);
            chunks.push(copy);
            loaded += copy.byteLength;
            onProgress?.(loaded, total || loaded);
          }
        }
      } catch (err) {
        await iter.close().catch(() => undefined);
        if (signal?.aborted || isAbortError(err)) throw createAbortError();
        throw err;
      }

      if (signal?.aborted) throw createAbortError();
      const blob = new Blob(chunks, { type: item.mimeType || 'application/octet-stream' });
      onProgress?.(blob.size, blob.size);
      return { blob, url: URL.createObjectURL(blob) };
    };

    try {
      return await attempt(false);
    } catch (err) {
      if (isFileRefExpired(err) && !signal?.aborted) {
        return await attempt(true);
      }
      throw err;
    }
  }

  async fetchExistingFileNames(
    chatId: string,
    maxMessages = 1000,
    signal?: AbortSignal,
  ): Promise<Set<string>> {
    const names = new Set<string>();
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);
    const title = this.dialogTitleMap.get(chatId) ?? '';
    let offsetId = 0;
    let scanned = 0;

    while (scanned < maxMessages) {
      if (signal?.aborted) throw createAbortError();
      const batch = await client.getMessages(entity, {
        limit: Math.min(100, maxMessages - scanned),
        offsetId,
      });
      if (batch.length === 0) break;
      let minId = offsetId;
      for (const msg of batch) {
        if (!(msg instanceof Api.Message)) continue;
        if (minId === 0 || msg.id < minId) minId = msg.id;
        const mapped = mapMessageToFile(msg, chatId, title);
        if (mapped) {
          names.add(mapped.name.toLowerCase());
        }
      }
      scanned += batch.length;
      if (batch.length < 100 || minId <= 1 || minId === offsetId) break;
      offsetId = minId;
    }

    return names;
  }

  async uploadFile(
    chatId: string,
    chatTitle: string,
    file: File,
    onProgress?: (loaded: number, total: number) => void,
    signal?: AbortSignal,
    options?: { caption?: string; surfaceFloodWait?: boolean },
  ): Promise<CloudFileItem | null> {
    if (signal?.aborted) throw createAbortError();
    const client = this.requireClient();
    const entity = await this.resolveEntity(chatId);
    const surfaceFloodWait = Boolean(options?.surfaceFloodWait);

    if (file.size === 0) {
      throw new Error(`Cannot upload empty file "${file.name}".`);
    }

    const total = file.size;
    const isLarge = total > LARGE_FILE_THRESHOLD;
    const partSize = utils.getAppropriatedPartSize(bigInt(total)) * 1024;
    const partCount = Math.ceil(total / partSize);
    const fileId = randomBigInt64();

    onProgress?.(0, total);

    const progressCb: ProgressCallbackFn = () => {
      if (signal?.aborted) progressCb.isCanceled = true;
    };

    let uploaded = 0;
    for (let partIndex = 0; partIndex < partCount; partIndex += 1) {
      if (signal?.aborted || progressCb.isCanceled) {
        throw createAbortError();
      }
      const start = partIndex * partSize;
      const end = Math.min(start + partSize, total);
      const arrayBuffer = await file.slice(start, end).arrayBuffer();
      const bytes = Buffer.from(new Uint8Array(arrayBuffer));

      while (true) {
        if (signal?.aborted) throw createAbortError();
        try {
          const request = isLarge
            ? new Api.upload.SaveBigFilePart({
                fileId,
                filePart: partIndex,
                fileTotalParts: partCount,
                bytes,
              })
            : new Api.upload.SaveFilePart({
                fileId,
                filePart: partIndex,
                bytes,
              });
          await this.withSurfacedFloodWait(surfaceFloodWait, () => client.invoke(request));
          break;
        } catch (err) {
          const waitSec = extractFloodWaitSeconds(err);
          if (!surfaceFloodWait && waitSec !== null && waitSec <= 20) {
            await sleep(waitSec * 1000, signal);
            continue;
          }
          throw err;
        }
      }

      uploaded += end - start;
      onProgress?.(uploaded, total);
    }

    if (signal?.aborted) throw createAbortError();

    const inputFile: Api.TypeInputFile = isLarge
      ? new Api.InputFileBig({ id: fileId, parts: partCount, name: file.name })
      : new Api.InputFile({ id: fileId, parts: partCount, name: file.name, md5Checksum: '' });

    const mimeType = file.type || 'application/octet-stream';
    const meta = await probeMediaMetadata(file);
    const attributes: Api.TypeDocumentAttribute[] = [
      new Api.DocumentAttributeFilename({ fileName: file.name }),
    ];

    if (mimeType.startsWith('video/')) {
      attributes.push(
        new Api.DocumentAttributeVideo({
          duration: meta.duration ?? 0,
          w: meta.width ?? 0,
          h: meta.height ?? 0,
          supportsStreaming: mimeType === 'video/mp4' || mimeType === 'video/webm',
        }),
      );
    } else if (mimeType.startsWith('audio/')) {
      attributes.push(
        new Api.DocumentAttributeAudio({
          duration: meta.duration ?? 0,
          title: file.name.replace(/\.[^/.]+$/, ''),
        }),
      );
    }

    const media = new Api.InputMediaUploadedDocument({
      file: inputFile,
      mimeType,
      attributes,
    });

    const rawCaption = (options?.caption ?? '').trim();
    const maxCaption = this.currentUser?.isPremium ? 2048 : 1024;
    const caption =
      rawCaption.length > maxCaption ? `${rawCaption.slice(0, maxCaption - 1)}…` : rawCaption;

    const sendProgress: ProgressCallbackFn = (progress) => {
      if (signal?.aborted) {
        sendProgress.isCanceled = true;
        return;
      }
      if (progress >= 1) onProgress?.(total, total);
    };

    const sent = await this.withSurfacedFloodWait(surfaceFloodWait, () =>
      client.sendFile(entity, {
        file: media,
        progressCallback: sendProgress,
        ...(caption ? { caption, formattingEntities: [] } : {}),
      }),
    );
    if (sent instanceof Api.Message) {
      const mapped = mapMessageToFile(sent, chatId, chatTitle);
      if (mapped) {
        this.cacheMessage(mapped.key, sent);
        return mapped;
      }
    }
    return null;
  }
}

export const telegramService = new TelegramService();
