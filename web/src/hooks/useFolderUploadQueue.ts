import { useCallback, useEffect, useRef, useState } from 'react';
import { isAbortError, telegramService } from '../services/telegramService';
import type {
  CloudFileItem,
  DialogSummary,
  DuplicateDecision,
  DuplicatePromptState,
  FolderQueueState,
  FolderUploadConfig,
  FolderUploadItem,
  FolderUploadSummary,
  ScannedFolderBatch,
} from '../types';
import { getTelegramMaxFileBytes, isNetworkError } from '../utils/folderScan';
import { extractFloodWaitSeconds, formatBytes, formatTelegramError } from '../utils/format';

type AbortReason = 'none' | 'pause' | 'flood-wait' | 'network' | 'cancel';

interface UseFolderUploadQueueOptions {
  dialogs: DialogSummary[];
  isPremium?: boolean;
  onEnsureFolderGroup: (folderName: string) => Promise<{ dialog: DialogSummary; created: boolean }>;
  onFileUploaded: (item: CloudFileItem) => void;
  onBatchFinished: (summary: FolderUploadSummary, touchedChatIds: string[]) => void;
}

export interface FolderUploadQueueController {
  visible: boolean;
  label: string;
  queueState: FolderQueueState;
  items: FolderUploadItem[];
  floodSecondsRemaining: number;
  duplicatePrompt: DuplicatePromptState | null;
  completionSummary: FolderUploadSummary | null;
  startBatch: (batch: ScannedFolderBatch, config: FolderUploadConfig) => void;
  pause: () => void;
  resume: () => void;
  cancelAll: () => void;
  retryFailed: () => void;
  resolveDuplicate: (decision: DuplicateDecision, applyToAll: boolean) => void;
  dismissPanel: () => void;
  dismissSummary: () => void;
  resetOnLogout: () => void;
}

export function useFolderUploadQueue(
  options: UseFolderUploadQueueOptions,
): FolderUploadQueueController {
  const { dialogs, isPremium, onEnsureFolderGroup, onFileUploaded, onBatchFinished } = options;

  const [visible, setVisible] = useState(false);
  const [label, setLabel] = useState('');
  const [queueState, setQueueState] = useState<FolderQueueState>('idle');
  const [items, setItems] = useState<FolderUploadItem[]>([]);
  const [floodSecondsRemaining, setFloodSecondsRemaining] = useState(0);
  const [duplicatePrompt, setDuplicatePrompt] = useState<DuplicatePromptState | null>(null);
  const [completionSummary, setCompletionSummary] = useState<FolderUploadSummary | null>(null);

  const dialogsRef = useRef<DialogSummary[]>(dialogs);
  dialogsRef.current = dialogs;
  const onEnsureFolderGroupRef = useRef(onEnsureFolderGroup);
  onEnsureFolderGroupRef.current = onEnsureFolderGroup;
  const onFileUploadedRef = useRef(onFileUploaded);
  onFileUploadedRef.current = onFileUploaded;
  const onBatchFinishedRef = useRef(onBatchFinished);
  onBatchFinishedRef.current = onBatchFinished;

  const sessionIdRef = useRef(0);
  const labelRef = useRef('');
  const configRef = useRef<FolderUploadConfig | null>(null);
  const queueStateRef = useRef<FolderQueueState>('idle');
  const itemsRef = useRef<FolderUploadItem[]>([]);
  const activeWorkersRef = useRef(0);
  const activeControllersRef = useRef<Set<AbortController>>(new Set());
  const abortReasonRef = useRef<AbortReason>('none');
  const floodTimerRef = useRef<number | null>(null);

  const resolvedGroupCacheRef = useRef<Map<string, DialogSummary>>(new Map());
  const inflightGroupPromiseRef = useRef<Map<string, Promise<DialogSummary>>>(new Map());
  const createdGroupsRef = useRef<string[]>([]);
  const existingNamesCacheRef = useRef<Map<string, Set<string>>>(new Map());
  const inflightNamesPromiseRef = useRef<Map<string, Promise<Set<string>>>>(new Map());
  const touchedChatIdsRef = useRef<Set<string>>(new Set());

  const duplicatePolicyRef = useRef<DuplicateDecision | null>(null);
  const duplicateMutexRef = useRef<Promise<void>>(Promise.resolve());
  const duplicateResolverRef = useRef<((decision: DuplicateDecision) => void) | null>(null);

  const lastProgressSyncRef = useRef(0);
  const pendingProgressTimerRef = useRef<number | null>(null);

  const clearFloodTimer = useCallback(() => {
    if (floodTimerRef.current !== null) {
      window.clearInterval(floodTimerRef.current);
      floodTimerRef.current = null;
    }
  }, []);

  const flushItems = useCallback((immediate = false) => {
    if (immediate) {
      if (pendingProgressTimerRef.current !== null) {
        window.clearTimeout(pendingProgressTimerRef.current);
        pendingProgressTimerRef.current = null;
      }
      lastProgressSyncRef.current = Date.now();
      setItems([...itemsRef.current]);
      return;
    }
    const now = Date.now();
    const elapsed = now - lastProgressSyncRef.current;
    if (elapsed >= 120) {
      lastProgressSyncRef.current = now;
      setItems([...itemsRef.current]);
    } else if (pendingProgressTimerRef.current === null) {
      pendingProgressTimerRef.current = window.setTimeout(() => {
        pendingProgressTimerRef.current = null;
        lastProgressSyncRef.current = Date.now();
        setItems([...itemsRef.current]);
      }, 120 - elapsed);
    }
  }, []);

  const setStateSynced = useCallback((next: FolderQueueState) => {
    queueStateRef.current = next;
    setQueueState(next);
  }, []);

  const abortActiveWorkers = useCallback((reason: AbortReason) => {
    abortReasonRef.current = reason;
    for (const ctrl of activeControllersRef.current) {
      ctrl.abort();
    }
    activeControllersRef.current.clear();
  }, []);

  const buildSummary = useCallback((): FolderUploadSummary => {
    let uploaded = 0;
    let skipped = 0;
    let failed = 0;
    let cancelled = 0;
    let totalBytesUploaded = 0;
    const issues: FolderUploadSummary['issues'] = [];

    for (const it of itemsRef.current) {
      if (it.status === 'done') {
        uploaded += 1;
        totalBytesUploaded += it.size;
      } else if (it.status === 'skipped') {
        skipped += 1;
        if (it.reason) issues.push({ relativePath: it.relativePath, status: 'skipped', reason: it.reason });
      } else if (it.status === 'failed') {
        failed += 1;
        issues.push({
          relativePath: it.relativePath,
          status: 'failed',
          reason: it.reason || 'Upload failed',
        });
      } else if (it.status === 'cancelled') {
        cancelled += 1;
      }
    }

    return {
      label: labelRef.current,
      uploaded,
      skipped,
      failed,
      cancelled,
      totalBytesUploaded,
      createdGroups: [...createdGroupsRef.current],
      issues,
    };
  }, []);

  const finalizeIfComplete = useCallback(
    (sessionId: number) => {
      if (sessionId !== sessionIdRef.current) return;
      if (activeWorkersRef.current > 0) return;
      if (queueStateRef.current !== 'running') return;

      const hasPending = itemsRef.current.some(
        (it) => it.status === 'pending' || it.status === 'uploading',
      );
      if (hasPending) return;

      setStateSynced('done');
      flushItems(true);
      const summary = buildSummary();
      setCompletionSummary(summary);
      onBatchFinishedRef.current(summary, Array.from(touchedChatIdsRef.current));
    },
    [buildSummary, flushItems, setStateSynced],
  );

  const pumpWorkersRef = useRef<(sessionId: number) => void>(() => undefined);

  const enterFloodWait = useCallback(
    (seconds: number, sessionId: number) => {
      if (sessionId !== sessionIdRef.current) return;
      const waitSec = Math.max(2, Math.ceil(seconds));
      const alreadyWaiting = queueStateRef.current === 'flood-wait';
      clearFloodTimer();
      setStateSynced('flood-wait');
      if (!alreadyWaiting) {
        abortActiveWorkers('flood-wait');
      }

      const endTime = Date.now() + waitSec * 1000;
      setFloodSecondsRemaining(waitSec);

      floodTimerRef.current = window.setInterval(() => {
        if (sessionId !== sessionIdRef.current || queueStateRef.current !== 'flood-wait') {
          clearFloodTimer();
          return;
        }
        const remaining = Math.ceil((endTime - Date.now()) / 1000);
        if (remaining <= 0) {
          clearFloodTimer();
          setFloodSecondsRemaining(0);
          abortReasonRef.current = 'none';
          setStateSynced('running');
          pumpWorkersRef.current(sessionId);
        } else {
          setFloodSecondsRemaining(remaining);
        }
      }, 500);
    },
    [abortActiveWorkers, clearFloodTimer, setStateSynced],
  );

  const enterNetworkPause = useCallback(
    (sessionId: number) => {
      if (sessionId !== sessionIdRef.current) return;
      if (queueStateRef.current === 'network-paused' || queueStateRef.current === 'cancelled') return;
      clearFloodTimer();
      setFloodSecondsRemaining(0);
      setStateSynced('network-paused');
      abortActiveWorkers('network');
    },
    [abortActiveWorkers, clearFloodTimer, setStateSynced],
  );

  const resolveDestinationForItem = useCallback(
    async (item: FolderUploadItem): Promise<{ chatId: string; chatTitle: string; caption: string }> => {
      const cfg = configRef.current;
      if (!cfg) throw new Error('Missing upload configuration');

      if (cfg.structureMode === 'caption-path' || !item.topLevelFolder) {
        return {
          chatId: cfg.destinationChatId,
          chatTitle: cfg.destinationChatTitle,
          caption: item.relativePath,
        };
      }

      const folderName = item.topLevelFolder.trim();
      const cacheKey = folderName.toLowerCase();
      let dialog = resolvedGroupCacheRef.current.get(cacheKey);

      if (!dialog) {
        const existingMatch = dialogsRef.current.find(
          (d) =>
            (d.kind === 'group' || d.kind === 'channel') &&
            d.title.trim().toLowerCase() === cacheKey,
        );
        if (existingMatch) {
          dialog = existingMatch;
          resolvedGroupCacheRef.current.set(cacheKey, dialog);
          // Treat as fresh empty set only if newly created; existing gets checked via fetchExistingFileNames
        }
      }

      if (!dialog) {
        let inflight = inflightGroupPromiseRef.current.get(cacheKey);
        if (!inflight) {
          inflight = onEnsureFolderGroupRef
            .current(folderName)
            .then(({ dialog: resolved, created }) => {
              resolvedGroupCacheRef.current.set(cacheKey, resolved);
              if (created) {
                createdGroupsRef.current.push(resolved.title);
                existingNamesCacheRef.current.set(resolved.id, new Set());
              }
              return resolved;
            })
            .finally(() => {
              inflightGroupPromiseRef.current.delete(cacheKey);
            });
          inflightGroupPromiseRef.current.set(cacheKey, inflight);
        }
        dialog = await inflight;
      }

      const prefix = `${item.topLevelFolder}/`;
      const insidePath = item.relativePath.startsWith(prefix)
        ? item.relativePath.slice(prefix.length)
        : item.relativePath;
      const isNested = insidePath.includes('/');

      return {
        chatId: dialog.id,
        chatTitle: dialog.title,
        caption: isNested ? insidePath : '',
      };
    },
    [],
  );

  const getExistingNames = useCallback(async (chatId: string, signal: AbortSignal): Promise<Set<string>> => {
    const cached = existingNamesCacheRef.current.get(chatId);
    if (cached) return cached;

    let inflight = inflightNamesPromiseRef.current.get(chatId);
    if (!inflight) {
      inflight = telegramService
        .fetchExistingFileNames(chatId, 1000, signal)
        .then((set) => {
          existingNamesCacheRef.current.set(chatId, set);
          return set;
        })
        .catch((err) => {
          // If duplicate scan fails for non-abort/non-network reason, continue without blocking upload
          if (isAbortError(err) || extractFloodWaitSeconds(err) !== null || isNetworkError(err)) {
            throw err;
          }
          const empty = new Set<string>();
          existingNamesCacheRef.current.set(chatId, empty);
          return empty;
        })
        .finally(() => {
          inflightNamesPromiseRef.current.delete(chatId);
        });
      inflightNamesPromiseRef.current.set(chatId, inflight);
    }
    return inflight;
  }, []);

  const askDuplicateDecision = useCallback(
    async (prompt: DuplicatePromptState, sessionId: number): Promise<DuplicateDecision> => {
      let release!: () => void;
      const prev = duplicateMutexRef.current;
      duplicateMutexRef.current = new Promise<void>((r) => {
        release = r;
      });
      await prev;
      try {
        if (sessionId !== sessionIdRef.current) return 'skip';
        if (duplicatePolicyRef.current) return duplicatePolicyRef.current;

        return await new Promise<DuplicateDecision>((resolve) => {
          duplicateResolverRef.current = resolve;
          setDuplicatePrompt(prompt);
        });
      } finally {
        release();
      }
    },
    [],
  );

  const resolveDuplicate = useCallback((decision: DuplicateDecision, applyToAll: boolean) => {
    if (applyToAll) {
      duplicatePolicyRef.current = decision;
    }
    setDuplicatePrompt(null);
    const resolver = duplicateResolverRef.current;
    duplicateResolverRef.current = null;
    if (resolver) resolver(decision);
  }, []);

  const runSingleItem = useCallback(
    async (index: number, sessionId: number) => {
      const item = itemsRef.current[index];
      if (!item || sessionId !== sessionIdRef.current) return;

      const controller = new AbortController();
      activeControllersRef.current.add(controller);

      item.status = 'uploading';
      item.loaded = 0;
      item.reason = undefined;
      flushItems(true);

      try {
        const dest = await resolveDestinationForItem(item);
        if (controller.signal.aborted || sessionId !== sessionIdRef.current) {
          throw new DOMException('Cancelled', 'AbortError');
        }
        item.destinationChatId = dest.chatId;
        item.destinationChatTitle = dest.chatTitle;

        const existingNames = await getExistingNames(dest.chatId, controller.signal);
        if (controller.signal.aborted || sessionId !== sessionIdRef.current) {
          throw new DOMException('Cancelled', 'AbortError');
        }

        const lowerName = item.name.toLowerCase();
        if (existingNames.has(lowerName)) {
          const decision = await askDuplicateDecision(
            {
              fileName: item.name,
              relativePath: item.relativePath,
              destinationTitle: dest.chatTitle,
              fileSize: item.size,
            },
            sessionId,
          );
          if (controller.signal.aborted || sessionId !== sessionIdRef.current) {
            throw new DOMException('Cancelled', 'AbortError');
          }
          if (decision === 'skip') {
            item.status = 'skipped';
            item.loaded = 0;
            item.reason = `Duplicate in ${dest.chatTitle}`;
            flushItems(true);
            return;
          }
        }

        const uploaded = await telegramService.uploadFile(
          dest.chatId,
          dest.chatTitle,
          item.file,
          (loaded, total) => {
            if (sessionId !== sessionIdRef.current) return;
            item.loaded = loaded;
            item.total = total || item.size;
            flushItems(false);
          },
          controller.signal,
          { caption: dest.caption, surfaceFloodWait: true },
        );

        if (sessionId !== sessionIdRef.current) return;
        item.status = 'done';
        item.loaded = item.size;
        item.total = item.size;
        existingNames.add(lowerName);
        touchedChatIdsRef.current.add(dest.chatId);
        flushItems(true);

        if (uploaded) {
          onFileUploadedRef.current(uploaded);
        }
      } catch (err) {
        if (sessionId !== sessionIdRef.current) return;

        if (controller.signal.aborted || isAbortError(err)) {
          const reason = abortReasonRef.current;
          if (reason === 'pause' || reason === 'flood-wait' || reason === 'network') {
            item.status = 'pending';
            item.loaded = 0;
            item.reason = undefined;
          } else {
            item.status = 'cancelled';
            item.loaded = 0;
            item.reason = 'Cancelled by user';
          }
          flushItems(true);
          return;
        }

        const floodWait = extractFloodWaitSeconds(err);
        if (floodWait !== null) {
          item.status = 'pending';
          item.loaded = 0;
          item.reason = undefined;
          flushItems(true);
          enterFloodWait(floodWait, sessionId);
          return;
        }

        if (isNetworkError(err)) {
          item.status = 'pending';
          item.loaded = 0;
          item.reason = undefined;
          flushItems(true);
          enterNetworkPause(sessionId);
          return;
        }

        item.status = 'failed';
        item.loaded = 0;
        item.reason = formatTelegramError(err);
        flushItems(true);
      } finally {
        activeControllersRef.current.delete(controller);
      }
    },
    [
      askDuplicateDecision,
      enterFloodWait,
      enterNetworkPause,
      flushItems,
      getExistingNames,
      resolveDestinationForItem,
    ],
  );

  const pumpWorkers = useCallback(
    (sessionId: number) => {
      if (sessionId !== sessionIdRef.current) return;
      if (queueStateRef.current !== 'running') return;
      const cfg = configRef.current;
      if (!cfg) return;

      while (activeWorkersRef.current < cfg.concurrency) {
        const nextIndex = itemsRef.current.findIndex((it) => it.status === 'pending');
        if (nextIndex === -1) break;

        activeWorkersRef.current += 1;
        // Mark synchronously before launching so the next loop iteration doesn't pick the same index
        itemsRef.current[nextIndex].status = 'uploading';

        void runSingleItem(nextIndex, sessionId).finally(() => {
          activeWorkersRef.current = Math.max(0, activeWorkersRef.current - 1);
          if (sessionId !== sessionIdRef.current) return;
          if (queueStateRef.current === 'running') {
            pumpWorkers(sessionId);
            finalizeIfComplete(sessionId);
          }
        });
      }

      finalizeIfComplete(sessionId);
    },
    [finalizeIfComplete, runSingleItem],
  );

  pumpWorkersRef.current = pumpWorkers;

  // Pause automatically if browser goes offline during an active upload batch
  useEffect(() => {
    const onOffline = () => {
      if (queueStateRef.current === 'running') {
        enterNetworkPause(sessionIdRef.current);
      }
    };
    window.addEventListener('offline', onOffline);
    return () => window.removeEventListener('offline', onOffline);
  }, [enterNetworkPause]);

  // Clean up timers on unmount
  useEffect(() => {
    return () => {
      clearFloodTimer();
      if (pendingProgressTimerRef.current !== null) {
        window.clearTimeout(pendingProgressTimerRef.current);
      }
    };
  }, [clearFloodTimer]);

  const startBatch = useCallback(
    (batch: ScannedFolderBatch, config: FolderUploadConfig) => {
      clearFloodTimer();
      abortActiveWorkers('cancel');
      if (duplicateResolverRef.current) {
        duplicateResolverRef.current('skip');
        duplicateResolverRef.current = null;
      }
      setDuplicatePrompt(null);
      setCompletionSummary(null);

      const nextSession = sessionIdRef.current + 1;
      sessionIdRef.current = nextSession;
      activeWorkersRef.current = 0;
      abortReasonRef.current = 'none';
      configRef.current = config;
      labelRef.current = batch.rootLabel;
      setLabel(batch.rootLabel);

      resolvedGroupCacheRef.current.clear();
      inflightGroupPromiseRef.current.clear();
      createdGroupsRef.current = [];
      existingNamesCacheRef.current.clear();
      inflightNamesPromiseRef.current.clear();
      touchedChatIdsRef.current.clear();
      duplicatePolicyRef.current = null;

      const maxBytes = getTelegramMaxFileBytes(isPremium);
      const limitLabel = isPremium ? '4 GB (Premium)' : '2 GB (4 GB Premium)';

      const queueItems: FolderUploadItem[] = [];
      for (const f of batch.files) {
        if (config.skipHidden && f.isHidden) {
          continue;
        }
        if (f.size > maxBytes) {
          queueItems.push({
            id: f.id,
            file: f.file,
            name: f.name,
            relativePath: f.relativePath,
            topLevelFolder: f.topLevelFolder,
            size: f.size,
            status: 'skipped',
            loaded: 0,
            total: f.size,
            reason: `Exceeds Telegram limit of ${limitLabel} (${formatBytes(f.size)})`,
          });
          continue;
        }
        if (f.isEmpty) {
          queueItems.push({
            id: f.id,
            file: f.file,
            name: f.name,
            relativePath: f.relativePath,
            topLevelFolder: f.topLevelFolder,
            size: 0,
            status: 'skipped',
            loaded: 0,
            total: 0,
            reason: 'Empty file (0 B) is not supported by Telegram',
          });
          continue;
        }
        queueItems.push({
          id: f.id,
          file: f.file,
          name: f.name,
          relativePath: f.relativePath,
          topLevelFolder: f.topLevelFolder,
          size: f.size,
          status: 'pending',
          loaded: 0,
          total: f.size,
        });
      }

      itemsRef.current = queueItems;
      setFloodSecondsRemaining(0);
      setVisible(true);
      setStateSynced('running');
      flushItems(true);

      pumpWorkers(nextSession);
    },
    [abortActiveWorkers, clearFloodTimer, flushItems, isPremium, pumpWorkers, setStateSynced],
  );

  const pause = useCallback(() => {
    if (queueStateRef.current !== 'running' && queueStateRef.current !== 'flood-wait') return;
    clearFloodTimer();
    setFloodSecondsRemaining(0);
    setStateSynced('paused');
    abortActiveWorkers('pause');
    for (const it of itemsRef.current) {
      if (it.status === 'uploading') {
        it.status = 'pending';
        it.loaded = 0;
      }
    }
    flushItems(true);
  }, [abortActiveWorkers, clearFloodTimer, flushItems, setStateSynced]);

  const resume = useCallback(() => {
    if (
      queueStateRef.current !== 'paused' &&
      queueStateRef.current !== 'network-paused' &&
      queueStateRef.current !== 'flood-wait'
    ) {
      return;
    }
    clearFloodTimer();
    setFloodSecondsRemaining(0);
    abortReasonRef.current = 'none';
    setStateSynced('running');
    pumpWorkers(sessionIdRef.current);
  }, [clearFloodTimer, pumpWorkers, setStateSynced]);

  const cancelAll = useCallback(() => {
    clearFloodTimer();
    setFloodSecondsRemaining(0);
    sessionIdRef.current += 1;
    abortActiveWorkers('cancel');
    if (duplicateResolverRef.current) {
      duplicateResolverRef.current('skip');
      duplicateResolverRef.current = null;
    }
    setDuplicatePrompt(null);
    activeWorkersRef.current = 0;

    for (const it of itemsRef.current) {
      if (it.status === 'pending' || it.status === 'uploading') {
        it.status = 'cancelled';
        it.loaded = 0;
        it.reason = 'Cancelled by user';
      }
    }
    setStateSynced('cancelled');
    flushItems(true);
    const summary = buildSummary();
    onBatchFinishedRef.current(summary, Array.from(touchedChatIdsRef.current));
  }, [abortActiveWorkers, buildSummary, clearFloodTimer, flushItems, setStateSynced]);

  const retryFailed = useCallback(() => {
    let count = 0;
    for (const it of itemsRef.current) {
      if (it.status === 'failed') {
        it.status = 'pending';
        it.loaded = 0;
        it.reason = undefined;
        count += 1;
      }
    }
    if (count === 0) return;
    setCompletionSummary(null);
    clearFloodTimer();
    setFloodSecondsRemaining(0);
    abortReasonRef.current = 'none';
    setStateSynced('running');
    flushItems(true);
    pumpWorkers(sessionIdRef.current);
  }, [clearFloodTimer, flushItems, pumpWorkers, setStateSynced]);

  const dismissPanel = useCallback(() => {
    if (
      queueStateRef.current === 'running' ||
      queueStateRef.current === 'paused' ||
      queueStateRef.current === 'flood-wait' ||
      queueStateRef.current === 'network-paused'
    ) {
      cancelAll();
    }
    setVisible(false);
    setCompletionSummary(null);
    itemsRef.current = [];
    setItems([]);
    setStateSynced('idle');
  }, [cancelAll, setStateSynced]);

  const dismissSummary = useCallback(() => {
    setCompletionSummary(null);
  }, []);

  const resetOnLogout = useCallback(() => {
    clearFloodTimer();
    sessionIdRef.current += 1;
    abortActiveWorkers('cancel');
    if (duplicateResolverRef.current) {
      duplicateResolverRef.current('skip');
      duplicateResolverRef.current = null;
    }
    setDuplicatePrompt(null);
    setCompletionSummary(null);
    setVisible(false);
    setFloodSecondsRemaining(0);
    itemsRef.current = [];
    setItems([]);
    resolvedGroupCacheRef.current.clear();
    existingNamesCacheRef.current.clear();
    touchedChatIdsRef.current.clear();
    setStateSynced('idle');
  }, [abortActiveWorkers, clearFloodTimer, setStateSynced]);

  return {
    visible,
    label,
    queueState,
    items,
    floodSecondsRemaining,
    duplicatePrompt,
    completionSummary,
    startBatch,
    pause,
    resume,
    cancelAll,
    retryFailed,
    resolveDuplicate,
    dismissPanel,
    dismissSummary,
    resetOnLogout,
  };
}
