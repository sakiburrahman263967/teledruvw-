import type { ScannedFolderBatch, ScannedFolderFile } from '../types';
import { categorizeFile } from './format';

// Telegram MTProto saveBigFilePart allows up to 4000 parts (8000 Premium) of 512 KiB.
export const TELEGRAM_MAX_BYTES_STANDARD = 2000 * 1024 * 1024;
export const TELEGRAM_MAX_BYTES_PREMIUM = 4000 * 1024 * 1024;

const HIDDEN_EXACT_NAMES = new Set(['.ds_store', 'thumbs.db', 'desktop.ini', '__macosx']);

interface WebKitFileSystemEntry {
  isFile: boolean;
  isDirectory: boolean;
  name: string;
  fullPath: string;
}

interface WebKitFileEntry extends WebKitFileSystemEntry {
  isFile: true;
  file: (success: (file: File) => void, error?: (err: DOMException) => void) => void;
}

interface WebKitDirectoryReader {
  readEntries: (
    success: (entries: WebKitFileSystemEntry[]) => void,
    error?: (err: DOMException) => void,
  ) => void;
}

interface WebKitDirectoryEntry extends WebKitFileSystemEntry {
  isDirectory: true;
  createReader: () => WebKitDirectoryReader;
}

type DataTransferItemWithEntry = DataTransferItem & {
  webkitGetAsEntry?: () => WebKitFileSystemEntry | null;
};

type FileWithRelativePath = File & {
  webkitRelativePath?: string;
};

function makeScanId(index: number): string {
  return `sf_${Date.now().toString(36)}_${index}_${Math.random().toString(36).slice(2, 6)}`;
}

export function getTelegramMaxFileBytes(isPremium?: boolean): number {
  return isPremium ? TELEGRAM_MAX_BYTES_PREMIUM : TELEGRAM_MAX_BYTES_STANDARD;
}

export function supportsDirectoryPicker(): boolean {
  if (typeof document === 'undefined') return false;
  try {
    const input = document.createElement('input');
    return 'webkitdirectory' in input || 'directory' in input;
  } catch {
    return false;
  }
}

export function normalizeRelativePath(raw: string, fallbackName: string): string {
  const cleaned = raw.replace(/\\/g, '/').replace(/^\/+/, '').trim();
  return cleaned || fallbackName;
}

export function isHiddenRelativePath(relativePath: string, fileName: string): boolean {
  const segments = relativePath.split('/').filter(Boolean);
  for (const seg of segments) {
    const lower = seg.toLowerCase();
    if (seg.startsWith('.') || HIDDEN_EXACT_NAMES.has(lower)) {
      return true;
    }
  }
  const lowerName = fileName.toLowerCase();
  return fileName.startsWith('.') || HIDDEN_EXACT_NAMES.has(lowerName);
}

export function isNetworkError(err: unknown): boolean {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) {
    return true;
  }
  if (!err || typeof err !== 'object') return false;
  const record = err as Record<string, unknown>;
  const msg = String(record.errorMessage ?? record.message ?? err).toUpperCase();
  return (
    msg.includes('NETWORK') ||
    msg.includes('WEBSOCKET') ||
    msg.includes('TIMEOUT') ||
    msg.includes('TIMED OUT') ||
    msg.includes('DISCONNECT') ||
    msg.includes('CONNECTION') ||
    msg.includes('ECONN') ||
    msg.includes('FAILED TO FETCH') ||
    msg.includes('SOCKET') ||
    msg.includes('NOT CONNECTED')
  );
}

function readAllDirectoryEntries(reader: WebKitDirectoryReader): Promise<WebKitFileSystemEntry[]> {
  return new Promise((resolve, reject) => {
    const all: WebKitFileSystemEntry[] = [];
    const readBatch = () => {
      reader.readEntries(
        (batch) => {
          if (batch.length === 0) {
            resolve(all);
          } else {
            all.push(...batch);
            readBatch();
          }
        },
        (err) => reject(err),
      );
    };
    readBatch();
  });
}

function entryToFile(entry: WebKitFileEntry): Promise<File> {
  return new Promise((resolve, reject) => {
    entry.file(resolve, reject);
  });
}

async function walkEntry(
  entry: WebKitFileSystemEntry,
  parentPrefix: string,
  out: Array<{ file: File; relativePath: string }>,
): Promise<void> {
  const currentPath = parentPrefix ? `${parentPrefix}/${entry.name}` : entry.name;
  if (entry.isFile) {
    try {
      const file = await entryToFile(entry as WebKitFileEntry);
      out.push({ file, relativePath: normalizeRelativePath(currentPath, file.name) });
    } catch {
      // Skip unreadable file entry without aborting entire directory scan
    }
    return;
  }
  if (entry.isDirectory) {
    const reader = (entry as WebKitDirectoryEntry).createReader();
    const children = await readAllDirectoryEntries(reader);
    children.sort((a, b) => a.name.localeCompare(b.name));
    for (const child of children) {
      await walkEntry(child, currentPath, out);
    }
  }
}

function buildBatch(
  rawFiles: Array<{ file: File; relativePath: string }>,
  hasDirectoryHint: boolean,
): ScannedFolderBatch {
  const topFoldersSet = new Set<string>();
  const files: ScannedFolderFile[] = rawFiles.map(({ file, relativePath }, index) => {
    const normalized = normalizeRelativePath(relativePath, file.name);
    const parts = normalized.split('/').filter(Boolean);
    const topLevelFolder = parts.length > 1 ? parts[0] : '';
    if (topLevelFolder) {
      topFoldersSet.add(topLevelFolder);
    }
    const mimeType = file.type || 'application/octet-stream';
    return {
      id: makeScanId(index),
      file,
      name: file.name,
      relativePath: normalized,
      topLevelFolder,
      size: file.size,
      mimeType,
      category: categorizeFile(mimeType, file.name, false),
      isHidden: isHiddenRelativePath(normalized, file.name),
      isEmpty: file.size === 0,
    };
  });

  files.sort((a, b) => a.relativePath.localeCompare(b.relativePath));

  const topLevelFolders = Array.from(topFoldersSet);
  const hasDirectory = hasDirectoryHint || topLevelFolders.length > 0;

  let rootLabel = 'Selected files';
  if (topLevelFolders.length === 1) {
    rootLabel = topLevelFolders[0];
  } else if (topLevelFolders.length > 1) {
    rootLabel = `${topLevelFolders.length} folders`;
  } else if (files.length === 1) {
    rootLabel = files[0].name;
  } else if (files.length > 1) {
    rootLabel = `${files.length} files`;
  }

  return {
    rootLabel,
    topLevelFolders,
    hasDirectory,
    files,
    scannedAt: Date.now(),
  };
}

export async function scanDataTransfer(dt: DataTransfer): Promise<ScannedFolderBatch> {
  // Capture DataTransfer entries & fallback files synchronously before awaiting
  const entries: WebKitFileSystemEntry[] = [];
  let hasDirectoryEntry = false;

  if (dt.items && dt.items.length > 0) {
    for (let i = 0; i < dt.items.length; i += 1) {
      const item = dt.items[i] as DataTransferItemWithEntry;
      if (typeof item.webkitGetAsEntry === 'function') {
        const entry = item.webkitGetAsEntry();
        if (entry) {
          if (entry.isDirectory) hasDirectoryEntry = true;
          entries.push(entry);
        }
      }
    }
  }

  const fallbackFiles = Array.from(dt.files ?? []);

  if (entries.length > 0) {
    const collected: Array<{ file: File; relativePath: string }> = [];
    for (const entry of entries) {
      await walkEntry(entry, '', collected);
    }
    return buildBatch(collected, hasDirectoryEntry);
  }

  return scanFileList(fallbackFiles);
}

export function scanFileList(fileList: FileList | File[]): ScannedFolderBatch {
  const arr = Array.from(fileList);
  const raw = arr.map((f) => {
    const rel = (f as FileWithRelativePath).webkitRelativePath || f.name;
    return { file: f, relativePath: normalizeRelativePath(rel, f.name) };
  });
  return buildBatch(raw, raw.some((r) => r.relativePath.includes('/')));
}

export function dataTransferContainsDirectory(dt: DataTransfer | null): boolean {
  if (!dt || !dt.items) return false;
  for (let i = 0; i < dt.items.length; i += 1) {
    const item = dt.items[i] as DataTransferItemWithEntry;
    if (typeof item.webkitGetAsEntry === 'function') {
      const entry = item.webkitGetAsEntry();
      if (entry?.isDirectory) return true;
    }
  }
  return false;
}
