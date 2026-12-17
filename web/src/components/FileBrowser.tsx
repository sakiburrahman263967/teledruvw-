import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  Download,
  File,
  FileText,
  FolderOpen,
  FolderUp,
  Film,
  Image as ImageIcon,
  LayoutGrid,
  List,
  Loader2,
  Mic,
  Music,
  Play,
  RefreshCw,
  Search,
  Star,
  Upload,
  Volume2,
  X,
} from 'lucide-react';
import { telegramService } from '../services/telegramService';
import type { CloudFileItem, FileCategory, ScannedFolderBatch, ViewMode } from '../types';
import {
  dataTransferContainsDirectory,
  scanDataTransfer,
  scanFileList,
  supportsDirectoryPicker,
} from '../utils/folderScan';
import { formatBytes, formatDate, formatDuration } from '../utils/format';

interface LazyThumbProps {
  item: CloudFileItem;
  size?: 'grid' | 'row';
}

const CategoryIcon: React.FC<{ item: CloudFileItem; size: number }> = ({ item, size }) => {
  if (item.category === 'images') return <ImageIcon size={size} style={{ color: 'var(--water-primary)' }} />;
  if (item.category === 'videos') return <Film size={size} style={{ color: '#e59842' }} />;
  if (item.category === 'audio') {
    return item.isVoice ? (
      <Mic size={size} style={{ color: '#26b89f' }} />
    ) : (
      <Music size={size} style={{ color: '#26b89f' }} />
    );
  }
  if (item.category === 'docs') return <FileText size={size} style={{ color: '#8b5cf6' }} />;
  return <File size={size} style={{ color: 'var(--text-secondary)' }} />;
};

const LazyThumb: React.FC<LazyThumbProps> = React.memo(({ item, size = 'grid' }) => {
  const [url, setUrl] = useState<string | null>(null);
  const [visible, setVisible] = useState(false);
  const ref = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el || !item.hasThumbnail) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          setVisible(true);
          observer.disconnect();
        }
      },
      { rootMargin: '180px' },
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, [item.hasThumbnail]);

  useEffect(() => {
    if (!visible || !item.hasThumbnail) return;
    let cancelled = false;
    void telegramService.getThumbnailUrl(item).then((res) => {
      if (!cancelled && res) setUrl(res);
    });
    return () => {
      cancelled = true;
    };
  }, [visible, item]);

  const cls = size === 'grid' ? 'file-thumb' : 'file-row-thumb';

  return (
    <div ref={ref} className={cls}>
      {url ? <img src={url} alt="" loading="lazy" /> : <CategoryIcon item={item} size={size === 'grid' ? 36 : 22} />}
      {item.category === 'videos' && (
        <span
          style={{
            position: 'absolute',
            inset: 0,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            background: url ? 'rgba(0,0,0,0.22)' : 'transparent',
            pointerEvents: 'none',
          }}
        >
          <span
            style={{
              width: size === 'grid' ? 40 : 24,
              height: size === 'grid' ? 40 : 24,
              borderRadius: '50%',
              background: 'rgba(15, 23, 35, 0.72)',
              color: '#fff',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <Play size={size === 'grid' ? 18 : 11} fill="#fff" style={{ marginLeft: 2 }} />
          </span>
        </span>
      )}
      {size === 'grid' && item.durationSec !== undefined && item.durationSec > 0 && (
        <span
          className="mono"
          style={{
            position: 'absolute',
            right: 7,
            bottom: 7,
            padding: '2px 7px',
            borderRadius: 8,
            background: 'rgba(15, 23, 35, 0.78)',
            color: '#fff',
            fontSize: '0.7rem',
            fontWeight: 500,
          }}
        >
          {formatDuration(item.durationSec)}
        </span>
      )}
    </div>
  );
});

LazyThumb.displayName = 'LazyThumb';

const FILTER_CHIPS: Array<{ id: FileCategory; label: string }> = [
  { id: 'all', label: 'All' },
  { id: 'images', label: 'Images' },
  { id: 'videos', label: 'Videos' },
  { id: 'audio', label: 'Audio' },
  { id: 'docs', label: 'Docs' },
];

interface FileBrowserProps {
  mode: 'chat' | 'favorites' | 'search';
  title: string;
  subtitle?: string;
  items: CloudFileItem[];
  loading: boolean;
  loadingMore?: boolean;
  hasMore?: boolean;
  category: FileCategory;
  searchQuery: string;
  favoriteKeys: Set<string>;
  activeAudioKey: string | null;
  canUpload: boolean;
  showBackOnMobile: boolean;
  mobileHidden: boolean;
  hasSelection: boolean;
  onBack: () => void;
  onCategoryChange: (cat: FileCategory) => void;
  onSearchChange: (q: string) => void;
  onSearchSubmit: () => void;
  onRefresh: () => void;
  onLoadMore: () => void;
  onUploadFiles: (files: FileList | File[]) => void;
  onUploadFolder?: (batch: ScannedFolderBatch) => void;
  onOpenFile: (item: CloudFileItem, allVisible: CloudFileItem[]) => void;
  onDownloadFile: (item: CloudFileItem) => void;
  onToggleFavorite: (item: CloudFileItem) => void;
}

export const FileBrowser: React.FC<FileBrowserProps> = ({
  mode,
  title,
  subtitle,
  items,
  loading,
  loadingMore = false,
  hasMore = false,
  category,
  searchQuery,
  favoriteKeys,
  activeAudioKey,
  canUpload,
  showBackOnMobile,
  mobileHidden,
  hasSelection,
  onBack,
  onCategoryChange,
  onSearchChange,
  onSearchSubmit,
  onRefresh,
  onLoadMore,
  onUploadFiles,
  onUploadFolder,
  onOpenFile,
  onDownloadFile,
  onToggleFavorite,
}) => {
  const [viewMode, setViewMode] = useState<ViewMode>('grid');
  const [dragOver, setDragOver] = useState(false);
  const [scanningFolder, setScanningFolder] = useState(false);
  const dragCounter = useRef(0);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const folderInputRef = useRef<HTMLInputElement | null>(null);
  const folderPickerSupported = useMemo(() => supportsDirectoryPicker(), []);

  useEffect(() => {
    const el = folderInputRef.current;
    if (!el || !folderPickerSupported) return;
    el.setAttribute('webkitdirectory', '');
    el.setAttribute('directory', '');
  }, [folderPickerSupported]);

  const visibleItems = useMemo(() => {
    let list = items;
    if (mode !== 'chat') {
      if (category !== 'all') {
        list = list.filter((it) => (category === 'docs' ? it.category === 'docs' || it.category === 'other' : it.category === category));
      }
      if (mode === 'favorites' && searchQuery.trim()) {
        const q = searchQuery.trim().toLowerCase();
        list = list.filter(
          (it) =>
            it.name.toLowerCase().includes(q) ||
            it.caption.toLowerCase().includes(q) ||
            it.chatTitle.toLowerCase().includes(q),
        );
      }
    } else if (category === 'images' || category === 'videos' || category === 'audio' || category === 'docs') {
      // Server-side filtered, also guard locally against mismatched extensions
      list = list.filter((it) =>
        category === 'docs' ? it.category === 'docs' || it.category === 'other' : it.category === category,
      );
    }
    return list;
  }, [items, category, mode, searchQuery]);

  const handleDragEnter = (e: React.DragEvent) => {
    if (!canUpload) return;
    e.preventDefault();
    dragCounter.current += 1;
    setDragOver(true);
  };

  const handleDragOver = (e: React.DragEvent) => {
    if (!canUpload) return;
    e.preventDefault();
  };

  const handleDragLeave = (e: React.DragEvent) => {
    if (!canUpload) return;
    e.preventDefault();
    dragCounter.current = Math.max(0, dragCounter.current - 1);
    if (dragCounter.current === 0) setDragOver(false);
  };

  const handleDrop = (e: React.DragEvent) => {
    if (!canUpload) return;
    e.preventDefault();
    dragCounter.current = 0;
    setDragOver(false);

    const dt = e.dataTransfer;
    if (!dt) return;

    const hasDir = dataTransferContainsDirectory(dt);
    const droppedFiles = Array.from(dt.files ?? []);

    if (hasDir && onUploadFolder) {
      setScanningFolder(true);
      const scanPromise = scanDataTransfer(dt);
      void scanPromise
        .then((batch) => {
          onUploadFolder(batch);
        })
        .catch(() => {
          if (droppedFiles.length > 0) {
            onUploadFolder(scanFileList(droppedFiles));
          }
        })
        .finally(() => {
          setScanningFolder(false);
        });
      return;
    }

    if (droppedFiles.length > 0) {
      onUploadFiles(droppedFiles);
    }
  };

  if (mode === 'chat' && !hasSelection) {
    return (
      <section
        className={`neu-raised pane${mobileHidden ? ' mobile-hidden' : ''}`}
        style={{ alignItems: 'center', justifyContent: 'center', textAlign: 'center' }}
      >
        <div className="neu-pressed" style={{ padding: '28px 32px', maxWidth: 360 }}>
          <FolderOpen size={40} style={{ color: 'var(--water-primary)', marginBottom: 12 }} />
          <h2 style={{ margin: '0 0 6px', fontSize: '1.08rem', fontWeight: 700 }}>
            Select a folder
          </h2>
          <p style={{ margin: 0, fontSize: '0.86rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
            Pick a folder from the left to browse, stream, upload, or download files stored on Telegram.
          </p>
        </div>
      </section>
    );
  }

  return (
    <section
      className={`neu-raised pane${mobileHidden ? ' mobile-hidden' : ''}`}
      style={{ position: 'relative' }}
      onDragEnter={handleDragEnter}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
    >
      {dragOver && canUpload && (
        <div className="drop-overlay">
          <Upload size={42} style={{ color: 'var(--water-primary)' }} />
          <div style={{ fontSize: '1.1rem', fontWeight: 700 }}>Drop folder or files to upload</div>
          <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)' }}>
            Uploading straight to {title}
          </div>
        </div>
      )}

      {scanningFolder && (
        <div className="drop-overlay" style={{ pointerEvents: 'auto' }}>
          <Loader2 size={38} className="spin" style={{ color: 'var(--water-primary)' }} />
          <div style={{ fontSize: '1.05rem', fontWeight: 700 }}>Scanning folder...</div>
          <div style={{ fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
            Collecting files and subfolders
          </div>
        </div>
      )}

      <input
        ref={fileInputRef}
        type="file"
        multiple
        style={{ display: 'none' }}
        onChange={(e) => {
          if (e.target.files && e.target.files.length > 0) {
            onUploadFiles(e.target.files);
          }
          e.target.value = '';
        }}
      />

      <input
        ref={folderInputRef}
        type="file"
        multiple
        style={{ display: 'none' }}
        onChange={(e) => {
          if (e.target.files && e.target.files.length > 0 && onUploadFolder) {
            onUploadFolder(scanFileList(e.target.files));
          }
          e.target.value = '';
        }}
      />

      {/* Header */}
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
          {showBackOnMobile && (
            <button
              type="button"
              className="neu-icon-btn mobile-only"
              onClick={onBack}
              aria-label="Back to folders"
            >
              <ArrowLeft size={18} />
            </button>
          )}
          <div style={{ minWidth: 0 }}>
            <h1 className="truncate" style={{ margin: 0, fontSize: '1.18rem', fontWeight: 700 }}>
              {title}
            </h1>
            {subtitle && (
              <div className="truncate" style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                {subtitle}
              </div>
            )}
          </div>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0, flexWrap: 'wrap', justifyContent: 'flex-end' }}>
          {canUpload && (
            <>
              {onUploadFolder && (
                folderPickerSupported ? (
                  <button
                    type="button"
                    className="neu-btn"
                    onClick={() => folderInputRef.current?.click()}
                    disabled={scanningFolder}
                    title="Upload an entire folder with subfolders"
                    style={{ minHeight: 40, padding: '0 13px', fontSize: '0.84rem' }}
                  >
                    <FolderUp size={16} />
                    <span>Upload Folder</span>
                  </button>
                ) : (
                  <span
                    title="Folder picker is not supported on this browser. Use Upload to select multiple files."
                    style={{ display: 'inline-flex' }}
                  >
                    <button
                      type="button"
                      className="neu-btn"
                      disabled
                      aria-disabled="true"
                      style={{ minHeight: 40, padding: '0 13px', fontSize: '0.84rem' }}
                    >
                      <FolderUp size={16} />
                      <span>Upload Folder</span>
                    </button>
                  </span>
                )
              )}
              <button
                type="button"
                className="neu-btn neu-btn-accent"
                onClick={() => fileInputRef.current?.click()}
                style={{ minHeight: 40, padding: '0 14px', fontSize: '0.84rem' }}
              >
                <Upload size={16} />
                <span>Upload</span>
              </button>
            </>
          )}
          {mode !== 'favorites' && (
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onRefresh}
              disabled={loading}
              title="Refresh"
              aria-label="Refresh files"
            >
              <RefreshCw size={17} className={loading ? 'spin' : undefined} />
            </button>
          )}
          <button
            type="button"
            className="neu-icon-btn"
            onClick={() => setViewMode((m) => (m === 'grid' ? 'list' : 'grid'))}
            title={viewMode === 'grid' ? 'Switch to list view' : 'Switch to grid view'}
            aria-label={viewMode === 'grid' ? 'Switch to list view' : 'Switch to grid view'}
          >
            {viewMode === 'grid' ? <List size={18} /> : <LayoutGrid size={18} />}
          </button>
        </div>
      </div>

      {/* Search + filter chips */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            onSearchSubmit();
          }}
          style={{ display: 'flex', gap: 8 }}
        >
          <div className="neu-input-wrap" style={{ flex: 1, minHeight: 42 }}>
            <Search size={16} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
            <input
              className="neu-input"
              type="text"
              placeholder={
                mode === 'search'
                  ? 'Search files across all Telegram chats...'
                  : mode === 'favorites'
                    ? 'Filter starred files...'
                    : `Search inside ${title}...`
              }
              value={searchQuery}
              onChange={(e) => onSearchChange(e.target.value)}
              style={{ padding: '7px 0', fontSize: '0.88rem' }}
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => onSearchChange('')}
                aria-label="Clear search"
                style={{ border: 'none', background: 'transparent', cursor: 'pointer', color: 'var(--text-secondary)', display: 'inline-flex', padding: 2 }}
              >
                <X size={15} />
              </button>
            )}
          </div>
          {mode !== 'favorites' && (
            <button type="submit" className="neu-btn" style={{ minHeight: 42, padding: '0 14px' }}>
              Search
            </button>
          )}
        </form>

        <div style={{ display: 'flex', gap: 8, overflowX: 'auto', paddingBottom: 4 }}>
          {FILTER_CHIPS.map((chip) => (
            <button
              key={chip.id}
              type="button"
              className={`neu-chip${category === chip.id ? ' active' : ''}`}
              onClick={() => onCategoryChange(chip.id)}
            >
              {chip.label}
            </button>
          ))}
        </div>
      </div>

      {/* File Grid / List */}
      <div className="pane-scroll">
        {loading && visibleItems.length === 0 ? (
          <div className="file-grid">
            {Array.from({ length: 8 }).map((_, i) => (
              <div key={i} className="skeleton" style={{ height: 210 }} />
            ))}
          </div>
        ) : visibleItems.length === 0 ? (
          <div
            className="neu-pressed"
            style={{ padding: '32px 24px', textAlign: 'center', margin: '18px auto', maxWidth: 420 }}
          >
            <div style={{ fontWeight: 700, fontSize: '1rem', marginBottom: 6 }}>
              {mode === 'search' && !searchQuery.trim()
                ? 'Search your entire Telegram cloud'
                : mode === 'favorites'
                  ? 'No starred files yet'
                  : 'No files found'}
            </div>
            <p style={{ margin: 0, fontSize: '0.85rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
              {mode === 'search' && !searchQuery.trim()
                ? 'Type a filename, caption, or keyword and press Search to look across all your chats and folders.'
                : mode === 'favorites'
                  ? 'Tap the star button on any photo, video, audio track, or document to bookmark it here.'
                  : canUpload
                    ? 'Drag & drop files right onto this window or click Upload to store them in Telegram.'
                    : 'Try another filter chip or search term.'}
            </p>
            {canUpload && !searchQuery.trim() && category === 'all' && (
              <button
                type="button"
                className="neu-btn neu-btn-accent"
                onClick={() => fileInputRef.current?.click()}
                style={{ marginTop: 14 }}
              >
                <Upload size={16} /> Upload files
              </button>
            )}
          </div>
        ) : viewMode === 'grid' ? (
          <div className="file-grid">
            {visibleItems.map((item) => {
              const starred = favoriteKeys.has(item.key);
              const isPlayingAudio = activeAudioKey === item.key;
              return (
                <div
                  key={item.key}
                  className={`file-card${isPlayingAudio ? ' active-audio' : ''}`}
                  role="button"
                  tabIndex={0}
                  onClick={() => onOpenFile(item, visibleItems)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      onOpenFile(item, visibleItems);
                    }
                  }}
                >
                  <LazyThumb item={item} size="grid" />
                  <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0 }}>
                    {isPlayingAudio && <Volume2 size={14} style={{ color: 'var(--water-primary)', flexShrink: 0 }} />}
                    <div className="truncate" style={{ fontWeight: 600, fontSize: '0.86rem' }} title={item.name}>
                      {item.name}
                    </div>
                  </div>
                  <div style={{ fontSize: '0.73rem', color: 'var(--text-secondary)', marginTop: 3 }} className="truncate">
                    {formatBytes(item.size)} &middot; {formatDate(item.date)}
                  </div>
                  {mode !== 'chat' && (
                    <div style={{ fontSize: '0.71rem', color: 'var(--water-primary)', marginTop: 2 }} className="truncate">
                      {item.chatTitle}
                    </div>
                  )}
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'flex-end', gap: 6, marginTop: 8 }}>
                    <button
                      type="button"
                      className={`neu-icon-btn${starred ? ' active' : ''}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleFavorite(item);
                      }}
                      title={starred ? 'Remove from Favorites' : 'Add to Favorites'}
                      aria-label={starred ? `Unstar ${item.name}` : `Star ${item.name}`}
                      style={{ width: 32, height: 32, minWidth: 32, minHeight: 32 }}
                    >
                      <Star size={14} fill={starred ? 'currentColor' : 'none'} />
                    </button>
                    <button
                      type="button"
                      className="neu-icon-btn"
                      onClick={(e) => {
                        e.stopPropagation();
                        onDownloadFile(item);
                      }}
                      title="Download"
                      aria-label={`Download ${item.name}`}
                      style={{ width: 32, height: 32, minWidth: 32, minHeight: 32 }}
                    >
                      <Download size={14} />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
            {visibleItems.map((item) => {
              const starred = favoriteKeys.has(item.key);
              const isPlayingAudio = activeAudioKey === item.key;
              return (
                <div
                  key={item.key}
                  className="file-row"
                  style={isPlayingAudio ? { borderColor: 'var(--water-primary)', borderWidth: 1.5 } : undefined}
                  role="button"
                  tabIndex={0}
                  onClick={() => onOpenFile(item, visibleItems)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      onOpenFile(item, visibleItems);
                    }
                  }}
                >
                  <LazyThumb item={item} size="row" />
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                      {isPlayingAudio && <Volume2 size={14} style={{ color: 'var(--water-primary)', flexShrink: 0 }} />}
                      <span className="truncate" style={{ fontWeight: 600, fontSize: '0.9rem' }} title={item.name}>
                        {item.name}
                      </span>
                    </div>
                    <div className="truncate" style={{ fontSize: '0.76rem', color: 'var(--text-secondary)', marginTop: 2 }}>
                      {formatBytes(item.size)}
                      {item.durationSec ? ` · ${formatDuration(item.durationSec)}` : ''}
                      {item.date ? ` · ${formatDate(item.date)}` : ''}
                      {mode !== 'chat' ? ` · ${item.chatTitle}` : ''}
                    </div>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0 }}>
                    <button
                      type="button"
                      className={`neu-icon-btn${starred ? ' active' : ''}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleFavorite(item);
                      }}
                      aria-label={starred ? `Unstar ${item.name}` : `Star ${item.name}`}
                      style={{ width: 36, height: 36, minWidth: 36, minHeight: 36 }}
                    >
                      <Star size={15} fill={starred ? 'currentColor' : 'none'} />
                    </button>
                    <button
                      type="button"
                      className="neu-icon-btn"
                      onClick={(e) => {
                        e.stopPropagation();
                        onDownloadFile(item);
                      }}
                      aria-label={`Download ${item.name}`}
                      style={{ width: 36, height: 36, minWidth: 36, minHeight: 36 }}
                    >
                      <Download size={15} />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}

        {hasMore && !loading && (
          <div style={{ display: 'flex', justifyContent: 'center', margin: '18px 0 8px' }}>
            <button type="button" className="neu-btn" onClick={onLoadMore} disabled={loadingMore}>
              {loadingMore ? <Loader2 size={16} className="spin" /> : null}
              {loadingMore ? 'Loading older files...' : 'Load More'}
            </button>
          </div>
        )}
      </div>
    </section>
  );
};
