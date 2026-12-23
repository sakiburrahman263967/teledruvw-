import type { ContactItem, FavoriteFileRecord, StoredAuth, ThemeMode } from '../types';
import { normalizePhone } from './vcard';

const KEY_AUTH = 'teledruvw_auth_v1';
const KEY_THEME = 'teledruvw_theme';
const KEY_REDUCE_MOTION = 'teledruvw_reduce_motion';
const KEY_MY_FOLDERS_PREFIX = 'teledruvw_my_folders_v1_';
const KEY_FAVORITES_PREFIX = 'teledruvw_favorites_v1_';
const KEY_CONTACTS_PREFIX = 'teledruvw_contacts_v1_';
const KEY_CONTACTS_SYNC_PREFIX = 'teledruvw_contacts_sync_v1_';

export interface ContactsSyncMeta {
  syncedAt: number;
  fileName: string;
  backupMessageId: number;
}

function normalizeUserKey(userId: string): string {
  return String(userId ?? '').trim();
}

export function loadStoredAuth(): StoredAuth | null {
  try {
    const raw = localStorage.getItem(KEY_AUTH);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredAuth>;
    if (
      typeof parsed.apiId === 'number' &&
      parsed.apiId > 0 &&
      typeof parsed.apiHash === 'string' &&
      parsed.apiHash.trim().length >= 8 &&
      typeof parsed.sessionString === 'string' &&
      parsed.sessionString.trim().length > 0
    ) {
      return {
        apiId: parsed.apiId,
        apiHash: parsed.apiHash.trim(),
        sessionString: parsed.sessionString.trim(),
      };
    }
    return null;
  } catch {
    return null;
  }
}

export function saveStoredAuth(auth: StoredAuth): void {
  localStorage.setItem(KEY_AUTH, JSON.stringify(auth));
}

export function clearStoredAuth(): void {
  localStorage.removeItem(KEY_AUTH);
}

export function loadTheme(): ThemeMode {
  try {
    const saved = localStorage.getItem(KEY_THEME);
    if (saved === 'light' || saved === 'dark') return saved;
    return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
  } catch {
    return 'light';
  }
}

export function saveTheme(mode: ThemeMode): void {
  try {
    localStorage.setItem(KEY_THEME, mode);
    document.documentElement.setAttribute('data-theme', mode);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', mode === 'dark' ? '#2B2F36' : '#E0E5EC');
  } catch {
    // ignore storage quota errors
  }
}

export function loadReduceMotion(): boolean {
  try {
    const saved = localStorage.getItem(KEY_REDUCE_MOTION);
    if (saved !== null) return saved === '1';
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  } catch {
    return false;
  }
}

export function saveReduceMotion(reduce: boolean): void {
  try {
    localStorage.setItem(KEY_REDUCE_MOTION, reduce ? '1' : '0');
  } catch {
    // ignore
  }
}

export function loadMyFolderIds(userId: string): string[] {
  try {
    const raw = localStorage.getItem(`${KEY_MY_FOLDERS_PREFIX}${userId}`);
    if (!raw) return [userId]; // Saved Messages pinned by default
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) {
      return parsed.filter((id): id is string => typeof id === 'string');
    }
    return [userId];
  } catch {
    return [userId];
  }
}

export function saveMyFolderIds(userId: string, ids: string[]): void {
  try {
    localStorage.setItem(`${KEY_MY_FOLDERS_PREFIX}${userId}`, JSON.stringify(Array.from(new Set(ids))));
  } catch {
    // ignore
  }
}

export function loadFavorites(userId: string): FavoriteFileRecord[] {
  try {
    const raw = localStorage.getItem(`${KEY_FAVORITES_PREFIX}${userId}`);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) {
      return parsed.filter(
        (item): item is FavoriteFileRecord =>
          Boolean(item) &&
          typeof item === 'object' &&
          typeof (item as FavoriteFileRecord).key === 'string' &&
          typeof (item as FavoriteFileRecord).chatId === 'string' &&
          typeof (item as FavoriteFileRecord).messageId === 'number',
      );
    }
    return [];
  } catch {
    return [];
  }
}

export function saveFavorites(userId: string, items: FavoriteFileRecord[]): void {
  try {
    localStorage.setItem(`${KEY_FAVORITES_PREFIX}${userId}`, JSON.stringify(items));
  } catch {
    // ignore
  }
}

export function loadContacts(userId: string): ContactItem[] {
  const key = normalizeUserKey(userId);
  if (!key) return [];
  try {
    const raw = localStorage.getItem(`${KEY_CONTACTS_PREFIX}${key}`);
    if (!raw) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];

    const now = Date.now();
    const out: ContactItem[] = [];
    for (let i = 0; i < parsed.length; i += 1) {
      const entry = parsed[i];
      if (!entry || typeof entry !== 'object') continue;
      const obj = entry as Partial<ContactItem>;
      const phone = typeof obj.phone === 'string' ? obj.phone.trim() : '';
      if (!phone) continue;
      const name = typeof obj.name === 'string' && obj.name.trim() ? obj.name.trim() : phone;
      const norm =
        typeof obj.normalizedPhone === 'string' && obj.normalizedPhone.trim()
          ? obj.normalizedPhone.trim()
          : normalizePhone(phone);
      const id =
        typeof obj.id === 'string' && obj.id.trim()
          ? obj.id.trim()
          : `ct_legacy_${norm || i}`;
      out.push({
        id,
        name,
        phone,
        normalizedPhone: norm,
        email: typeof obj.email === 'string' ? obj.email : '',
        address: typeof obj.address === 'string' ? obj.address : '',
        note: typeof obj.note === 'string' ? obj.note : '',
        isFavorite: Boolean(obj.isFavorite),
        createdAt: typeof obj.createdAt === 'number' && Number.isFinite(obj.createdAt) ? obj.createdAt : now,
        updatedAt: typeof obj.updatedAt === 'number' && Number.isFinite(obj.updatedAt) ? obj.updatedAt : now,
      });
    }
    return out;
  } catch (err) {
    console.warn('[Teledruvw] Failed to parse saved contacts from localStorage:', err);
    return [];
  }
}

export function saveContacts(userId: string, items: ContactItem[]): boolean {
  const key = normalizeUserKey(userId);
  if (!key) return false;
  try {
    localStorage.setItem(`${KEY_CONTACTS_PREFIX}${key}`, JSON.stringify(items));
    return true;
  } catch (err) {
    console.warn('[Teledruvw] Failed to save contacts to localStorage:', err);
    return false;
  }
}

export function loadContactsSyncMeta(userId: string): ContactsSyncMeta | null {
  const key = normalizeUserKey(userId);
  if (!key) return null;
  try {
    const raw = localStorage.getItem(`${KEY_CONTACTS_SYNC_PREFIX}${key}`);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<ContactsSyncMeta>;
    if (typeof parsed.syncedAt === 'number' && typeof parsed.fileName === 'string') {
      return {
        syncedAt: parsed.syncedAt,
        fileName: parsed.fileName,
        backupMessageId: typeof parsed.backupMessageId === 'number' ? parsed.backupMessageId : 0,
      };
    }
    return null;
  } catch {
    return null;
  }
}

export function saveContactsSyncMeta(userId: string, meta: ContactsSyncMeta): void {
  const key = normalizeUserKey(userId);
  if (!key) return;
  try {
    localStorage.setItem(`${KEY_CONTACTS_SYNC_PREFIX}${key}`, JSON.stringify(meta));
  } catch {
    // ignore
  }
}
