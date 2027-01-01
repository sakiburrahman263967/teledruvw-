import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Droplets, Loader2 } from 'lucide-react';
import { AudioPlayerBar } from './components/AudioPlayerBar';
import { ContactChatPanel } from './components/ContactChatPanel';
import { ContactsView } from './components/ContactsView';
import { CreateFolderModal } from './components/CreateFolderModal';
import { CreditsModal } from './components/CreditsModal';
import { DialogList } from './components/DialogList';
import { DriveBackupView } from './components/DriveBackupView';
import { FileBrowser } from './components/FileBrowser';
import {
  DuplicatePromptModal,
  FolderUploadCompleteModal,
} from './components/FolderUploadDialogs';
import { FolderUploadQueuePanel } from './components/FolderUploadQueuePanel';
import { FolderUploadSummaryModal } from './components/FolderUploadSummaryModal';
import { ImageLightbox } from './components/ImageLightbox';
import { LoginFlow } from './components/LoginFlow';
import { Sidebar } from './components/Sidebar';
import { ToastContainer } from './components/ToastContainer';
import { TransferTray } from './components/TransferTray';
import { UpdateBanner } from './components/UpdateBanner';
import { VideoPlayerModal } from './components/VideoPlayerModal';
import { WaterBackground } from './components/WaterBackground';
import { useFolderUploadQueue } from './hooks/useFolderUploadQueue';
import { telegramService } from './services/telegramService';
import type {
  AudioPlayerState,
  CloudFileItem,
  ContactItem,
  DialogSummary,
  FavoriteFileRecord,
  FileCategory,
  FolderUploadSummary,
  NavSection,
  ScannedFolderBatch,
  StoredAuth,
  TelegramUserInfo,
  ThemeMode,
  ToastKind,
  ToastMessage,
  TransferItem,
} from './types';
import { formatTelegramError } from './utils/format';
import {
  clearStoredAuth,
  loadContacts,
  loadFavorites,
  loadMyFolderIds,
  loadReduceMotion,
  loadStoredAuth,
  loadTheme,
  saveContacts,
  saveFavorites,
  saveMyFolderIds,
  saveReduceMotion,
  saveStoredAuth,
  saveTheme,
} from './utils/storage';

const ROUTE_TO_SECTION: Record<string, NavSection> = {
  '/': 'my-folders',
  '/my-folders': 'my-folders',
  '/all-groups': 'all-groups',
  '/saved': 'saved',
  '/favorites': 'favorites',
  '/contacts': 'contacts',
  '/drive': 'drive',
  '/search': 'search',
};

const SECTION_TO_ROUTE: Record<NavSection, string> = {
  'my-folders': '/my-folders',
  'all-groups': '/all-groups',
  saved: '/saved',
  favorites: '/favorites',
  contacts: '/contacts',
  drive: '/drive',
  search: '/search',
};

function makeId(): string {
  return `${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
}

export const App: React.FC = () => {
  const [theme, setTheme] = useState<ThemeMode>(() => loadTheme());
  const [reduceMotion, setReduceMotion] = useState<boolean>(() => loadReduceMotion());
  const [restoring, setRestoring] = useState(true);
  const [user, setUser] = useState<TelegramUserInfo | null>(null);

  const [section, setSection] = useState<NavSection>(
    () => ROUTE_TO_SECTION[window.location.pathname] ?? 'my-folders',
  );
  const [mobileShowFiles, setMobileShowFiles] = useState(false);

  const [dialogs, setDialogs] = useState<DialogSummary[]>([]);
  const [dialogsLoading, setDialogsLoading] = useState(false);
  const [myFolderIds, setMyFolderIds] = useState<string[]>([]);
  const [selectedChatId, setSelectedChatId] = useState<string | null>(null);

  const [chatItems, setChatItems] = useState<CloudFileItem[]>([]);
  const [chatLoading, setChatLoading] = useState(false);
  const [chatLoadingMore, setChatLoadingMore] = useState(false);
  const [chatHasMore, setChatHasMore] = useState(false);
  const [chatOffsetId, setChatOffsetId] = useState(0);
  const [chatCategory, setChatCategory] = useState<FileCategory>('all');
  const [chatSearchInput, setChatSearchInput] = useState('');
  const [chatSearchApplied, setChatSearchApplied] = useState('');

  const [globalQuery, setGlobalQuery] = useState('');
  const [globalItems, setGlobalItems] = useState<CloudFileItem[]>([]);
  const [globalLoading, setGlobalLoading] = useState(false);
  const [globalCategory, setGlobalCategory] = useState<FileCategory>('all');

  const [favorites, setFavorites] = useState<FavoriteFileRecord[]>([]);
  const [contacts, setContacts] = useState<ContactItem[]>([]);
  const [favCategory, setFavCategory] = useState<FileCategory>('all');
  const [favQuery, setFavQuery] = useState('');

  const [transfers, setTransfers] = useState<TransferItem[]>([]);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const [showCredits, setShowCredits] = useState(false);
  const [showCreateFolder, setShowCreateFolder] = useState(false);
  const [pendingFolderBatch, setPendingFolderBatch] = useState<ScannedFolderBatch | null>(null);
  const resetFolderQueueRef = useRef<() => void>(() => undefined);

  const [lightbox, setLightbox] = useState<{ images: CloudFileItem[]; index: number } | null>(null);
  const [videoItem, setVideoItem] = useState<CloudFileItem | null>(null);
  const [audioState, setAudioState] = useState<AudioPlayerState>({
    current: null,
    playlist: [],
    index: -1,
  });
  const [dockedChat, setDockedChat] = useState<{ contact: ContactItem; minimized: boolean } | null>(null);

  const fetchSeqRef = useRef(0);

  const pushToast = useCallback((kind: ToastKind, text: string) => {
    const id = makeId();
    setToasts((prev) => [...prev.slice(-3), { id, kind, text }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 4500);
  }, []);

  const dismissToast = useCallback((id: string) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);

  const toggleTheme = useCallback(() => {
    setTheme((prev) => {
      const next: ThemeMode = prev === 'dark' ? 'light' : 'dark';
      saveTheme(next);
      return next;
    });
  }, []);

  const toggleReduceMotion = useCallback(() => {
    setReduceMotion((prev) => {
      const next = !prev;
      saveReduceMotion(next);
      return next;
    });
  }, []);

  useEffect(() => {
    saveTheme(theme);
  }, [theme]);

  useEffect(() => {
    const onPopState = () => {
      const mapped = ROUTE_TO_SECTION[window.location.pathname];
      if (mapped) {
        setSection(mapped);
        setMobileShowFiles(false);
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  const navigateSection = useCallback((next: NavSection) => {
    setSection(next);
    setMobileShowFiles(false);
    const targetPath = SECTION_TO_ROUTE[next];
    if (window.location.pathname !== targetPath) {
      window.history.pushState(null, '', targetPath);
    }
  }, []);

  const loadDialogs = useCallback(
    async (me: TelegramUserInfo) => {
      setDialogsLoading(true);
      try {
        const list = await telegramService.getDialogs(150);
        setDialogs(list);
        setSelectedChatId((prev) => {
          if (prev && list.some((d) => d.id === prev)) return prev;
          const saved = list.find((d) => d.id === me.id || d.kind === 'saved');
          return saved?.id ?? list[0]?.id ?? null;
        });
      } catch (err) {
        pushToast('error', formatTelegramError(err));
      } finally {
        setDialogsLoading(false);
      }
    },
    [pushToast],
  );

  // Restore saved session on mount
  useEffect(() => {
    const saved = loadStoredAuth();
    if (!saved) {
      setRestoring(false);
      return;
    }
    void telegramService
      .restoreSession(saved)
      .then((me) => {
        setUser(me);
        setMyFolderIds(loadMyFolderIds(me.id));
        setFavorites(loadFavorites(me.id));
        setContacts(loadContacts(me.id));
        void loadDialogs(me);
      })
      .catch(() => {
        clearStoredAuth();
        pushToast('info', 'Your previous Telegram session expired. Please sign in again.');
      })
      .finally(() => {
        setRestoring(false);
      });
  }, [loadDialogs, pushToast]);

  const handleAuthenticated = useCallback(
    (auth: StoredAuth, me: TelegramUserInfo) => {
      saveStoredAuth(auth);
      setUser(me);
      setMyFolderIds(loadMyFolderIds(me.id));
      setFavorites(loadFavorites(me.id));
      setContacts(loadContacts(me.id));
      navigateSection('my-folders');
      pushToast('success', `Signed in as ${me.displayName}`);
      void loadDialogs(me);
    },
    [loadDialogs, navigateSection, pushToast],
  );

  const userRef = useRef<TelegramUserInfo | null>(null);
  userRef.current = user;

  const handleContactsChange = useCallback(
    (updater: ContactItem[] | ((prev: ContactItem[]) => ContactItem[])) => {
      const currentUser = userRef.current;
      setContacts((prev) => {
        const next = typeof updater === 'function' ? updater(prev) : updater;
        if (currentUser) {
          saveContacts(currentUser.id, next);
        }
        return next;
      });
    },
    [],
  );

  const handleLogout = useCallback(async () => {
    for (const t of transfers) {
      if (t.status === 'active') t.abortController.abort();
    }
    resetFolderQueueRef.current();
    setPendingFolderBatch(null);
    await telegramService.logout();
    clearStoredAuth();
    setUser(null);
    setDialogs([]);
    setSelectedChatId(null);
    setChatItems([]);
    setGlobalItems([]);
    setContacts([]);
    setTransfers([]);
    setLightbox(null);
    setVideoItem(null);
    setAudioState({ current: null, playlist: [], index: -1 });
    setDockedChat(null);
    window.history.replaceState(null, '', '/login');
    pushToast('info', 'Signed out. Session cleared from this browser.');
  }, [pushToast, transfers]);

  const activeChatId = useMemo(() => {
    if (section === 'saved') return user?.id ?? null;
    if (section === 'my-folders' || section === 'all-groups') return selectedChatId;
    return null;
  }, [section, selectedChatId, user]);

  const activeDialog = useMemo(
    () => dialogs.find((d) => d.id === activeChatId) ?? null,
    [dialogs, activeChatId],
  );

  const activeChatTitle = useMemo(() => {
    if (section === 'saved') return 'Saved Messages';
    return activeDialog?.title ?? 'Folder';
  }, [activeDialog, section]);

  const loadChatMessages = useCallback(
    async (chatId: string, chatTitle: string, category: FileCategory, search: string, offsetId = 0) => {
      const seq = ++fetchSeqRef.current;
      if (offsetId === 0) {
        setChatLoading(true);
      } else {
        setChatLoadingMore(true);
      }
      try {
        const res = await telegramService.getMessages(chatId, chatTitle, {
          limit: 60,
          offsetId,
          category,
          search,
        });
        if (seq !== fetchSeqRef.current) return;
        setChatItems((prev) => {
          if (offsetId === 0) return res.items;
          const seen = new Set(prev.map((i) => i.key));
          return [...prev, ...res.items.filter((i) => !seen.has(i.key))];
        });
        setChatHasMore(res.hasMore);
        setChatOffsetId(res.nextOffsetId);
      } catch (err) {
        if (seq !== fetchSeqRef.current) return;
        pushToast('error', formatTelegramError(err));
      } finally {
        if (seq === fetchSeqRef.current) {
          setChatLoading(false);
          setChatLoadingMore(false);
        }
      }
    },
    [pushToast],
  );

  useEffect(() => {
    if (!user || !activeChatId) {
      setChatItems([]);
      setChatHasMore(false);
      return;
    }
    void loadChatMessages(activeChatId, activeChatTitle, chatCategory, chatSearchApplied, 0);
  }, [user, activeChatId, activeChatTitle, chatCategory, chatSearchApplied, loadChatMessages]);

  const handleSelectDialog = useCallback((dialog: DialogSummary) => {
    setSelectedChatId(dialog.id);
    setChatCategory('all');
    setChatSearchInput('');
    setChatSearchApplied('');
    setMobileShowFiles(true);
  }, []);

  const handleToggleMyFolder = useCallback(
    (chatId: string) => {
      if (!user) return;
      setMyFolderIds((prev) => {
        const exists = prev.includes(chatId);
        const next = exists ? prev.filter((id) => id !== chatId) : [...prev, chatId];
        saveMyFolderIds(user.id, next);
        pushToast('info', exists ? 'Removed from My Folders' : 'Added to My Folders');
        return next;
      });
    },
    [pushToast, user],
  );

  const handleCreateFolder = useCallback(
    async (title: string, isChannel: boolean) => {
      if (!user) return;
      const created = await telegramService.createFolder(title, isChannel);
      setDialogs((prev) => [created, ...prev]);
      setMyFolderIds((prev) => {
        const next = Array.from(new Set([created.id, ...prev]));
        saveMyFolderIds(user.id, next);
        return next;
      });
      setSelectedChatId(created.id);
      navigateSection('my-folders');
      setMobileShowFiles(true);
      pushToast('success', `Folder "${created.title}" created`);
    },
    [navigateSection, pushToast, user],
  );

  const favoriteKeys = useMemo(() => new Set(favorites.map((f) => f.key)), [favorites]);

  const handleToggleFavorite = useCallback(
    (item: CloudFileItem) => {
      if (!user) return;
      setFavorites((prev) => {
        const exists = prev.some((f) => f.key === item.key);
        const next: FavoriteFileRecord[] = exists
          ? prev.filter((f) => f.key !== item.key)
          : [
              {
                key: item.key,
                chatId: item.chatId,
                chatTitle: item.chatTitle,
                messageId: item.messageId,
                name: item.name,
                caption: item.caption,
                mimeType: item.mimeType,
                size: item.size,
                date: item.date,
                category: item.category,
                durationSec: item.durationSec,
                hasThumbnail: item.hasThumbnail,
                isPhoto: item.isPhoto,
                isVoice: item.isVoice,
                starredAt: Date.now(),
              },
              ...prev,
            ];
        saveFavorites(user.id, next);
        pushToast('info', exists ? 'Removed from Favorites' : 'Added to Favorites');
        return next;
      });
    },
    [pushToast, user],
  );

  const runGlobalSearch = useCallback(async () => {
    const q = globalQuery.trim();
    if (!q) {
      setGlobalItems([]);
      return;
    }
    setGlobalLoading(true);
    try {
      const results = await telegramService.searchGlobal(q, 80);
      setGlobalItems(results);
    } catch (err) {
      pushToast('error', formatTelegramError(err));
    } finally {
      setGlobalLoading(false);
    }
  }, [globalQuery, pushToast]);

  const updateTransfer = useCallback((id: string, patch: Partial<TransferItem>) => {
    setTransfers((prev) => prev.map((t) => (t.id === id ? { ...t, ...patch } : t)));
  }, []);

  const handleDownloadFile = useCallback(
    (item: CloudFileItem) => {
      const id = makeId();
      const abortController = new AbortController();
      setTransfers((prev) => [
        {
          id,
          name: item.name,
          direction: 'download',
          loaded: 0,
          total: item.size,
          status: 'active',
          abortController,
        },
        ...prev,
      ]);

      void telegramService
        .downloadFileBlob(
          item,
          (loaded, total) => updateTransfer(id, { loaded, total }),
          abortController.signal,
        )
        .then(({ url }) => {
          const a = document.createElement('a');
          a.href = url;
          a.download = item.name;
          document.body.appendChild(a);
          a.click();
          a.remove();
          window.setTimeout(() => URL.revokeObjectURL(url), 10_000);
          updateTransfer(id, { status: 'done', loaded: item.size, total: item.size });
          pushToast('success', `Downloaded ${item.name}`);
        })
        .catch((err) => {
          if (abortController.signal.aborted) {
            updateTransfer(id, { status: 'cancelled' });
          } else {
            const msg = formatTelegramError(err);
            updateTransfer(id, { status: 'error', error: msg });
            pushToast('error', `Download failed: ${msg}`);
          }
        });
    },
    [pushToast, updateTransfer],
  );

  const handleUploadFiles = useCallback(
    (fileList: FileList | File[]) => {
      const targetId = activeChatId ?? user?.id;
      if (!targetId || !user) return;
      const targetTitle = activeChatId ? activeChatTitle : 'Saved Messages';
      const files = Array.from(fileList);

      for (const file of files) {
        const id = makeId();
        const abortController = new AbortController();
        setTransfers((prev) => [
          {
            id,
            name: file.name,
            direction: 'upload',
            loaded: 0,
            total: file.size,
            status: 'active',
            abortController,
          },
          ...prev,
        ]);

        void telegramService
          .uploadFile(
            targetId,
            targetTitle,
            file,
            (loaded, total) => updateTransfer(id, { loaded, total }),
            abortController.signal,
          )
          .then((uploaded) => {
            updateTransfer(id, { status: 'done', loaded: file.size, total: file.size });
            pushToast('success', `Uploaded ${file.name}`);
            if (uploaded && activeChatId === targetId && chatSearchApplied === '') {
              setChatItems((prev) => [uploaded, ...prev.filter((i) => i.key !== uploaded.key)]);
            }
          })
          .catch((err) => {
            if (abortController.signal.aborted) {
              updateTransfer(id, { status: 'cancelled' });
            } else {
              const msg = formatTelegramError(err);
              updateTransfer(id, { status: 'error', error: msg });
              pushToast('error', `Upload failed: ${msg}`);
            }
          });
      }
    },
    [activeChatId, activeChatTitle, chatSearchApplied, pushToast, updateTransfer, user],
  );

  const handleEnsureFolderGroup = useCallback(
    async (folderName: string): Promise<{ dialog: DialogSummary; created: boolean }> => {
      if (!user) throw new Error('Not signed in');
      const normalized = folderName.trim().toLowerCase();
      const existing = dialogs.find(
        (d) =>
          (d.kind === 'group' || d.kind === 'channel') &&
          d.title.trim().toLowerCase() === normalized,
      );
      if (existing) {
        return { dialog: existing, created: false };
      }
      const created = await telegramService.createFolder(folderName.trim(), false, true);
      setDialogs((prev) => [created, ...prev.filter((d) => d.id !== created.id)]);
      setMyFolderIds((prev) => {
        const next = Array.from(new Set([created.id, ...prev]));
        saveMyFolderIds(user.id, next);
        return next;
      });
      return { dialog: created, created: true };
    },
    [dialogs, user],
  );

  const handleFolderFileUploaded = useCallback(
    (uploaded: CloudFileItem) => {
      if (activeChatId === uploaded.chatId && chatSearchApplied === '' && chatCategory === 'all') {
        setChatItems((prev) => [uploaded, ...prev.filter((i) => i.key !== uploaded.key)]);
      }
    },
    [activeChatId, chatCategory, chatSearchApplied],
  );

  const handleFolderBatchFinished = useCallback(
    (summary: FolderUploadSummary, touchedChatIds: string[]) => {
      const kind: ToastKind =
        summary.failed > 0 ? 'error' : summary.uploaded > 0 ? 'success' : 'info';
      const statusLabel =
        summary.cancelled > 0 && summary.uploaded === 0
          ? 'Folder upload cancelled.'
          : `Folder "${summary.label}": uploaded ${summary.uploaded}, skipped ${summary.skipped}, failed ${summary.failed}.`;
      pushToast(kind, statusLabel);

      if (activeChatId && touchedChatIds.includes(activeChatId)) {
        void loadChatMessages(activeChatId, activeChatTitle, chatCategory, chatSearchApplied, 0);
      }
      if (user && summary.createdGroups.length > 0) {
        void loadDialogs(user);
      }
    },
    [
      activeChatId,
      activeChatTitle,
      chatCategory,
      chatSearchApplied,
      loadChatMessages,
      loadDialogs,
      pushToast,
      user,
    ],
  );

  const folderQueue = useFolderUploadQueue({
    dialogs,
    isPremium: user?.isPremium,
    onEnsureFolderGroup: handleEnsureFolderGroup,
    onFileUploaded: handleFolderFileUploaded,
    onBatchFinished: handleFolderBatchFinished,
  });
  resetFolderQueueRef.current = folderQueue.resetOnLogout;

  const handleFolderSelected = useCallback(
    (batch: ScannedFolderBatch) => {
      if (
        folderQueue.queueState === 'running' ||
        folderQueue.queueState === 'paused' ||
        folderQueue.queueState === 'flood-wait' ||
        folderQueue.queueState === 'network-paused'
      ) {
        pushToast('info', 'A folder upload is already active. Wait for it to finish or cancel it first.');
        return;
      }
      if (batch.files.length === 0) {
        pushToast('info', `"${batch.rootLabel}" is empty (0 files found).`);
        return;
      }
      setPendingFolderBatch(batch);
    },
    [folderQueue.queueState, pushToast],
  );

  const handleOpenFile = useCallback(
    (item: CloudFileItem, allVisible: CloudFileItem[]) => {
      if (item.category === 'images') {
        const images = allVisible.filter((f) => f.category === 'images');
        const idx = Math.max(0, images.findIndex((f) => f.key === item.key));
        setLightbox({ images, index: idx });
      } else if (item.category === 'videos') {
        setVideoItem(item);
      } else if (item.category === 'audio') {
        const playlist = allVisible.filter((f) => f.category === 'audio');
        const idx = Math.max(0, playlist.findIndex((f) => f.key === item.key));
        setAudioState({ current: playlist[idx] ?? item, playlist, index: idx });
      } else {
        handleDownloadFile(item);
      }
    },
    [handleDownloadFile],
  );

  const handleAudioError = useCallback(
    (msg: string) => pushToast('error', msg),
    [pushToast],
  );

  const myFolderSet = useMemo(() => new Set(myFolderIds), [myFolderIds]);
  const myFoldersCount = useMemo(
    () => dialogs.filter((d) => myFolderSet.has(d.id)).length,
    [dialogs, myFolderSet],
  );

  const showDialogPane = section === 'my-folders' || section === 'all-groups';
  const hasAudio = audioState.current !== null;

  return (
    <>
      <WaterBackground reduceMotion={reduceMotion} />
      <UpdateBanner />

      {restoring ? (
        <div className="login-page">
          <div className="neu-raised login-card" style={{ alignItems: 'center', textAlign: 'center', padding: '40px 28px' }}>
            <div className="brand-mark" style={{ width: 60, height: 60, borderRadius: 20 }}>
              <Droplets size={30} />
            </div>
            <div style={{ fontSize: '1.2rem', fontWeight: 700 }}>Teledruvw</div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, color: 'var(--text-secondary)', fontSize: '0.9rem' }}>
              <Loader2 size={17} className="spin" />
              Restoring Telegram session...
            </div>
          </div>
        </div>
      ) : !user ? (
        <LoginFlow
          theme={theme}
          onToggleTheme={toggleTheme}
          onAuthenticated={handleAuthenticated}
          onOpenCredits={() => setShowCredits(true)}
        />
      ) : (
        <div className={`app-shell${!showDialogPane ? ' single-pane' : ''}${hasAudio ? ' has-audio' : ''}`}>
          <Sidebar
            section={section}
            onSelectSection={navigateSection}
            user={user}
            myFoldersCount={myFoldersCount}
            favoritesCount={favorites.length}
            contactsCount={contacts.length}
            theme={theme}
            onToggleTheme={toggleTheme}
            reduceMotion={reduceMotion}
            onToggleReduceMotion={toggleReduceMotion}
            onOpenCredits={() => setShowCredits(true)}
            onLogout={handleLogout}
          />

          {showDialogPane && (
            <DialogList
              mode={section}
              dialogs={dialogs}
              myFolderIds={myFolderSet}
              selectedChatId={selectedChatId}
              loading={dialogsLoading}
              mobileHidden={mobileShowFiles}
              theme={theme}
              onSelectChat={handleSelectDialog}
              onToggleMyFolder={handleToggleMyFolder}
              onCreateFolder={() => setShowCreateFolder(true)}
              onRefresh={() => void loadDialogs(user)}
              onBrowseAllGroups={() => navigateSection('all-groups')}
              onToggleTheme={toggleTheme}
              onOpenCredits={() => setShowCredits(true)}
              onLogout={handleLogout}
            />
          )}

          {section === 'favorites' ? (
            <FileBrowser
              mode="favorites"
              title="Favorites"
              subtitle={`${favorites.length} starred ${favorites.length === 1 ? 'file' : 'files'}`}
              items={favorites}
              loading={false}
              category={favCategory}
              searchQuery={favQuery}
              favoriteKeys={favoriteKeys}
              activeAudioKey={audioState.current?.key ?? null}
              canUpload={false}
              showBackOnMobile={false}
              mobileHidden={false}
              hasSelection
              onBack={() => setMobileShowFiles(false)}
              onCategoryChange={setFavCategory}
              onSearchChange={setFavQuery}
              onSearchSubmit={() => undefined}
              onRefresh={() => undefined}
              onLoadMore={() => undefined}
              onUploadFiles={() => undefined}
              onOpenFile={handleOpenFile}
              onDownloadFile={handleDownloadFile}
              onToggleFavorite={handleToggleFavorite}
            />
          ) : section === 'contacts' ? (
            <ContactsView
              userId={user.id}
              contacts={contacts}
              onChangeContacts={handleContactsChange}
              onFloatChat={(contact) => setDockedChat({ contact, minimized: false })}
              onToast={pushToast}
            />
          ) : section === 'drive' ? (
            <DriveBackupView userId={user.id} onToast={pushToast} />
          ) : section === 'search' ? (
            <FileBrowser
              mode="search"
              title="Global Search"
              subtitle={
                globalItems.length > 0
                  ? `${globalItems.length} matching files across Telegram`
                  : 'Find media and documents across all your chats'
              }
              items={globalItems}
              loading={globalLoading}
              category={globalCategory}
              searchQuery={globalQuery}
              favoriteKeys={favoriteKeys}
              activeAudioKey={audioState.current?.key ?? null}
              canUpload={false}
              showBackOnMobile={false}
              mobileHidden={false}
              hasSelection
              onBack={() => setMobileShowFiles(false)}
              onCategoryChange={setGlobalCategory}
              onSearchChange={(q) => {
                setGlobalQuery(q);
                if (!q.trim()) setGlobalItems([]);
              }}
              onSearchSubmit={() => void runGlobalSearch()}
              onRefresh={() => void runGlobalSearch()}
              onLoadMore={() => undefined}
              onUploadFiles={() => undefined}
              onOpenFile={handleOpenFile}
              onDownloadFile={handleDownloadFile}
              onToggleFavorite={handleToggleFavorite}
            />
          ) : (
            <FileBrowser
              mode="chat"
              title={activeChatTitle}
              subtitle={
                section === 'saved'
                  ? 'Your private Telegram cloud storage'
                  : activeDialog
                    ? `${chatItems.length} loaded ${chatItems.length === 1 ? 'file' : 'files'}`
                    : undefined
              }
              items={chatItems}
              loading={chatLoading}
              loadingMore={chatLoadingMore}
              hasMore={chatHasMore}
              category={chatCategory}
              searchQuery={chatSearchInput}
              favoriteKeys={favoriteKeys}
              activeAudioKey={audioState.current?.key ?? null}
              canUpload={Boolean(activeChatId)}
              showBackOnMobile={showDialogPane}
              mobileHidden={showDialogPane && !mobileShowFiles}
              hasSelection={Boolean(activeChatId)}
              onBack={() => setMobileShowFiles(false)}
              onCategoryChange={(cat) => {
                setChatCategory(cat);
              }}
              onSearchChange={(q) => {
                setChatSearchInput(q);
                if (!q.trim()) setChatSearchApplied('');
              }}
              onSearchSubmit={() => setChatSearchApplied(chatSearchInput.trim())}
              onRefresh={() => {
                if (activeChatId) {
                  void loadChatMessages(activeChatId, activeChatTitle, chatCategory, chatSearchApplied, 0);
                }
              }}
              onLoadMore={() => {
                if (activeChatId && chatHasMore && !chatLoadingMore) {
                  void loadChatMessages(
                    activeChatId,
                    activeChatTitle,
                    chatCategory,
                    chatSearchApplied,
                    chatOffsetId,
                  );
                }
              }}
              onUploadFiles={handleUploadFiles}
              onUploadFolder={handleFolderSelected}
              onOpenFile={handleOpenFile}
              onDownloadFile={handleDownloadFile}
              onToggleFavorite={handleToggleFavorite}
            />
          )}
        </div>
      )}

      <TransferTray
        transfers={transfers}
        hasAudioBar={hasAudio}
        onCancel={(id) => {
          const item = transfers.find((t) => t.id === id);
          item?.abortController.abort();
        }}
        onDismiss={(id) => setTransfers((prev) => prev.filter((t) => t.id !== id))}
        onClearFinished={() => setTransfers((prev) => prev.filter((t) => t.status === 'active'))}
      />

      <FolderUploadQueuePanel
        visible={folderQueue.visible}
        label={folderQueue.label}
        queueState={folderQueue.queueState}
        items={folderQueue.items}
        floodSecondsRemaining={folderQueue.floodSecondsRemaining}
        hasAudioBar={hasAudio}
        onPause={folderQueue.pause}
        onResume={folderQueue.resume}
        onCancelAll={folderQueue.cancelAll}
        onRetryFailed={folderQueue.retryFailed}
        onDismiss={folderQueue.dismissPanel}
      />

      <AudioPlayerBar
        state={audioState}
        onSelectIndex={(idx) =>
          setAudioState((prev) => ({
            ...prev,
            index: idx,
            current: prev.playlist[idx] ?? prev.current,
          }))
        }
        onClose={() => setAudioState({ current: null, playlist: [], index: -1 })}
        onError={handleAudioError}
      />

      {user && dockedChat && (
        <div className={`floating-chat-dock${hasAudio ? ' above-audio' : ''}${dockedChat.minimized ? ' minimized' : ''}`}>
          <ContactChatPanel
            key={dockedChat.contact.id}
            contact={dockedChat.contact}
            variant="docked"
            minimized={dockedChat.minimized}
            onToggleMinimize={() =>
              setDockedChat((prev) => (prev ? { ...prev, minimized: !prev.minimized } : null))
            }
            onExpandFromDock={() => {
              navigateSection('contacts');
            }}
            onClose={() => setDockedChat(null)}
            onToast={pushToast}
          />
        </div>
      )}

      {lightbox && (
        <ImageLightbox
          images={lightbox.images}
          index={lightbox.index}
          isFavorite={(key) => favoriteKeys.has(key)}
          onChangeIndex={(index) => setLightbox((prev) => (prev ? { ...prev, index } : null))}
          onToggleFavorite={handleToggleFavorite}
          onDownload={handleDownloadFile}
          onClose={() => setLightbox(null)}
        />
      )}

      {videoItem && (
        <VideoPlayerModal
          item={videoItem}
          starred={favoriteKeys.has(videoItem.key)}
          onToggleFavorite={handleToggleFavorite}
          onClose={() => setVideoItem(null)}
        />
      )}

      {showCreateFolder && (
        <CreateFolderModal
          onClose={() => setShowCreateFolder(false)}
          onCreate={handleCreateFolder}
        />
      )}

      {showCredits && <CreditsModal onClose={() => setShowCredits(false)} />}

      {pendingFolderBatch && user && (
        <FolderUploadSummaryModal
          batch={pendingFolderBatch}
          dialogs={dialogs}
          myFolderIds={myFolderSet}
          savedMessagesId={user.id}
          defaultChatId={activeChatId ?? user.id}
          isPremium={user.isPremium}
          onCancel={() => setPendingFolderBatch(null)}
          onStart={(config) => {
            const batch = pendingFolderBatch;
            setPendingFolderBatch(null);
            folderQueue.startBatch(batch, config);
          }}
        />
      )}

      {folderQueue.duplicatePrompt && (
        <DuplicatePromptModal
          prompt={folderQueue.duplicatePrompt}
          onDecide={folderQueue.resolveDuplicate}
        />
      )}

      {folderQueue.completionSummary && (
        <FolderUploadCompleteModal
          summary={folderQueue.completionSummary}
          onRetryFailed={folderQueue.retryFailed}
          onClose={folderQueue.dismissSummary}
        />
      )}

      <ToastContainer toasts={toasts} onDismiss={dismissToast} />
    </>
  );
};
