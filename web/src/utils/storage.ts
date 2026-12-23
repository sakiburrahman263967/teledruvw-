import type { ContactItem, FavoriteFileRecord, StoredAuth, ThemeMode } from '../types';

const KEY_AUTH = 'teledruvw_auth_v1';
const KEY_THEME = 'teledruvw_theme';
const KEY_REDUCE_MOTION = 'teledruvw_reduce_motion';
const KEY_MY_FOLDERS_PREFIX = 'teledruvw_my_folders_v1_';
const KEY_FAVORITES_PREFIX = 'teledruvw_favorites_v1_';
const KEY_CONTACTS_PREFIX = 'teledruvw_contacts_v1_';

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
  try {
    const raw = localStorage.getItem(`${KEY_CONTACTS_PREFIX}${userId}`);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) {
      return parsed.filter(
        (item): item is ContactItem =>
          Boolean(item) &&
          typeof item === 'object' &&
          typeof (item as ContactItem).id === 'string' &&
          typeof (item as ContactItem).name === 'string' &&
          typeof (item as ContactItem).phone === 'string',
      );
    }
    return [];
  } catch {
    return [];
  }
}

export function saveContacts(userId: string, items: ContactItem[]): void {
  try {
    localStorage.setItem(`${KEY_CONTACTS_PREFIX}${userId}`, JSON.stringify(items));
  } catch {
    // ignore
  }
}
