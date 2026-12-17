import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Bookmark,
  Check,
  FolderPlus,
  Info,
  LogOut,
  Moon,
  Plus,
  Radio,
  RefreshCw,
  Search,
  Sun,
  User,
  Users,
  X,
} from 'lucide-react';
import { telegramService } from '../services/telegramService';
import type { DialogSummary, ThemeMode } from '../types';
import { formatDialogTime, getInitials } from '../utils/format';

interface DialogAvatarProps {
  dialog: DialogSummary;
}

const DialogAvatar: React.FC<DialogAvatarProps> = React.memo(({ dialog }) => {
  const [url, setUrl] = useState<string | null>(null);
  const [visible, setVisible] = useState(false);
  const ref = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el || dialog.kind === 'saved') return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) {
          setVisible(true);
          observer.disconnect();
        }
      },
      { rootMargin: '120px' },
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, [dialog.kind]);

  useEffect(() => {
    if (!visible || dialog.kind === 'saved') return;
    let cancelled = false;
    void telegramService.getDialogAvatarUrl(dialog.id).then((res) => {
      if (!cancelled && res) setUrl(res);
    });
    return () => {
      cancelled = true;
    };
  }, [visible, dialog.id, dialog.kind]);

  if (dialog.kind === 'saved') {
    return (
      <div className="avatar" style={{ background: 'linear-gradient(135deg, #2563EB, #6EC6FF)' }}>
        <Bookmark size={20} />
      </div>
    );
  }

  return (
    <div ref={ref} className="avatar">
      {url ? <img src={url} alt="" loading="lazy" /> : getInitials(dialog.title)}
    </div>
  );
});

DialogAvatar.displayName = 'DialogAvatar';

interface DialogListProps {
  mode: 'my-folders' | 'all-groups';
  dialogs: DialogSummary[];
  myFolderIds: Set<string>;
  selectedChatId: string | null;
  loading: boolean;
  mobileHidden: boolean;
  theme: ThemeMode;
  onSelectChat: (dialog: DialogSummary) => void;
  onToggleMyFolder: (chatId: string) => void;
  onCreateFolder: () => void;
  onRefresh: () => void;
  onBrowseAllGroups: () => void;
  onToggleTheme: () => void;
  onOpenCredits: () => void;
  onLogout: () => Promise<void>;
}

export const DialogList: React.FC<DialogListProps> = ({
  mode,
  dialogs,
  myFolderIds,
  selectedChatId,
  loading,
  mobileHidden,
  theme,
  onSelectChat,
  onToggleMyFolder,
  onCreateFolder,
  onRefresh,
  onBrowseAllGroups,
  onToggleTheme,
  onOpenCredits,
  onLogout,
}) => {
  const [query, setQuery] = useState('');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const base =
      mode === 'my-folders'
        ? dialogs.filter((d) => myFolderIds.has(d.id))
        : dialogs;
    const searched = q
      ? base.filter(
          (d) =>
            d.title.toLowerCase().includes(q) ||
            (d.username && d.username.toLowerCase().includes(q)) ||
            d.lastMessage.toLowerCase().includes(q),
        )
      : base;

    return [...searched].sort((a, b) => {
      if (a.kind === 'saved' && b.kind !== 'saved') return -1;
      if (b.kind === 'saved' && a.kind !== 'saved') return 1;
      if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
      return b.lastDate - a.lastDate;
    });
  }, [dialogs, myFolderIds, mode, query]);

  return (
    <section
      className={`neu-raised pane${mobileHidden ? ' mobile-hidden' : ''}`}
      aria-label={mode === 'my-folders' ? 'My Folders' : 'All Groups'}
    >
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <div style={{ minWidth: 0 }}>
          <h2 className="truncate" style={{ margin: 0, fontSize: '1.1rem', fontWeight: 700 }}>
            {mode === 'my-folders' ? 'My Folders' : 'All Groups'}
          </h2>
          <div style={{ fontSize: '0.75rem', color: 'var(--text-secondary)' }}>
            {loading ? 'Syncing with Telegram...' : `${filtered.length} ${filtered.length === 1 ? 'chat' : 'chats'}`}
          </div>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <button
            type="button"
            className="neu-icon-btn mobile-only"
            onClick={onToggleTheme}
            aria-label="Toggle theme"
          >
            {theme === 'dark' ? <Sun size={17} /> : <Moon size={17} />}
          </button>
          <button
            type="button"
            className="neu-icon-btn mobile-only"
            onClick={onOpenCredits}
            aria-label="About developer"
          >
            <Info size={17} />
          </button>
          <button
            type="button"
            className="neu-icon-btn mobile-only neu-btn-danger"
            onClick={() => void onLogout()}
            aria-label="Sign out"
          >
            <LogOut size={17} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={onRefresh}
            disabled={loading}
            title="Refresh chats"
            aria-label="Refresh chats"
          >
            <RefreshCw size={17} className={loading ? 'spin' : undefined} />
          </button>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={onCreateFolder}
            title="New folder"
            aria-label="Create new folder"
            style={{ color: 'var(--water-primary)' }}
          >
            <FolderPlus size={18} />
          </button>
        </div>
      </div>

      <div className="neu-input-wrap" style={{ minHeight: 42 }}>
        <Search size={16} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
        <input
          className="neu-input"
          type="text"
          placeholder={mode === 'my-folders' ? 'Filter my folders...' : 'Filter all chats...'}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          style={{ padding: '7px 0', fontSize: '0.88rem' }}
        />
        {query && (
          <button
            type="button"
            onClick={() => setQuery('')}
            aria-label="Clear filter"
            style={{ border: 'none', background: 'transparent', cursor: 'pointer', color: 'var(--text-secondary)', display: 'inline-flex', padding: 2 }}
          >
            <X size={15} />
          </button>
        )}
      </div>

      <div className="pane-scroll">
        {loading && dialogs.length === 0 ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {Array.from({ length: 7 }).map((_, i) => (
              <div key={i} className="skeleton" style={{ height: 68 }} />
            ))}
          </div>
        ) : filtered.length === 0 ? (
          <div className="neu-pressed" style={{ padding: 22, textAlign: 'center', marginTop: 12 }}>
            <div style={{ fontWeight: 700, fontSize: '0.96rem', marginBottom: 6 }}>
              {query
                ? 'No matching chats'
                : mode === 'my-folders'
                  ? 'No folders pinned yet'
                  : 'No chats found'}
            </div>
            <p style={{ margin: '0 0 14px', fontSize: '0.83rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
              {query
                ? 'Try a different keyword or clear the search box.'
                : mode === 'my-folders'
                  ? 'Create a private Telegram folder or pin an existing group to organize your cloud files.'
                  : 'Pull or refresh once Telegram finishes syncing your dialogs.'}
            </p>
            {mode === 'my-folders' && !query && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <button type="button" className="neu-btn neu-btn-accent" onClick={onCreateFolder}>
                  <FolderPlus size={16} /> Create first folder
                </button>
                <button type="button" className="neu-btn" onClick={onBrowseAllGroups}>
                  <Users size={16} /> Add existing group
                </button>
              </div>
            )}
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
            {filtered.map((dialog) => {
              const isSelected = dialog.id === selectedChatId;
              const inMyFolders = myFolderIds.has(dialog.id);
              const KindIcon =
                dialog.kind === 'channel' ? Radio : dialog.kind === 'group' ? Users : dialog.kind === 'user' ? User : null;

              return (
                <div
                  key={dialog.id}
                  className={`dialog-item${isSelected ? ' active' : ''}`}
                  role="button"
                  tabIndex={0}
                  onClick={() => onSelectChat(dialog)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      onSelectChat(dialog);
                    }
                  }}
                >
                  <DialogAvatar dialog={dialog} />
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0 }}>
                        {KindIcon && <KindIcon size={13} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />}
                        <span className="truncate" style={{ fontWeight: 600, fontSize: '0.9rem' }}>
                          {dialog.title}
                        </span>
                      </div>
                      <span style={{ fontSize: '0.72rem', color: 'var(--text-secondary)', flexShrink: 0 }}>
                        {formatDialogTime(dialog.lastDate)}
                      </span>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, marginTop: 3 }}>
                      <span className="truncate" style={{ fontSize: '0.79rem', color: 'var(--text-secondary)' }}>
                        {dialog.lastMessage || 'No messages yet'}
                      </span>
                      {dialog.unreadCount > 0 && (
                        <span
                          style={{
                            flexShrink: 0,
                            minWidth: 20,
                            height: 20,
                            padding: '0 6px',
                            borderRadius: 999,
                            background: 'var(--water-primary)',
                            color: '#fff',
                            fontSize: '0.7rem',
                            fontWeight: 700,
                            display: 'inline-flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                          }}
                        >
                          {dialog.unreadCount > 99 ? '99+' : dialog.unreadCount}
                        </span>
                      )}
                    </div>
                  </div>

                  {dialog.kind !== 'saved' && (
                    <button
                      type="button"
                      className={`neu-icon-btn${inMyFolders ? ' active' : ''}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleMyFolder(dialog.id);
                      }}
                      title={inMyFolders ? 'Remove from My Folders' : 'Add to My Folders'}
                      aria-label={inMyFolders ? `Remove ${dialog.title} from My Folders` : `Add ${dialog.title} to My Folders`}
                      style={{ width: 32, height: 32, minWidth: 32, minHeight: 32 }}
                    >
                      {inMyFolders ? <Check size={15} /> : <Plus size={15} />}
                    </button>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
};
