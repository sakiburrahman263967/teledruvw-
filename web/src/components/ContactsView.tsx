import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  CloudDownload,
  CloudUpload,
  Download,
  Edit3,
  Loader2,
  Mail,
  MapPin,
  MessageSquare,
  Phone,
  PictureInPicture2,
  RefreshCw,
  Search,
  Send,
  Star,
  StickyNote,
  Trash2,
  Upload,
  User,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import type { ContactItem, ToastKind } from '../types';
import { APP_VERSION } from '../constants';
import { ContactChatPanel } from './ContactChatPanel';
import { telegramService } from '../services/telegramService';
import { formatTelegramError, getInitials } from '../utils/format';
import {
  loadContacts,
  loadContactsSyncMeta,
  saveContacts,
  saveContactsSyncMeta,
  type ContactsSyncMeta,
} from '../utils/storage';
import {
  buildTelegramUrl,
  buildWhatsAppUrl,
  downloadVcfFile,
  isSamePhone,
  isValidPhone,
  normalizePhone,
  parseVCard,
  serializeVCard,
  VCARD_BACKUP_FILENAME,
  VCARD_MIME,
  type ParsedVCardContact,
} from '../utils/vcard';

interface ContactsViewProps {
  userId: string;
  contacts: ContactItem[];
  onChangeContacts: (updater: ContactItem[] | ((prev: ContactItem[]) => ContactItem[])) => void;
  onFloatChat?: (contact: ContactItem) => void;
  onToast: (kind: ToastKind, text: string) => void;
}

interface ContactFormValues {
  id: string | null;
  name: string;
  phone: string;
  email: string;
  address: string;
  note: string;
  isFavorite: boolean;
}

const EMPTY_FORM: ContactFormValues = {
  id: null,
  name: '',
  phone: '',
  email: '',
  address: '',
  note: '',
  isFavorite: false,
};

function makeContactId(): string {
  return `ct_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
}

function mergeIntoList(
  prev: ContactItem[],
  parsed: ParsedVCardContact[],
): { next: ContactItem[]; added: number; duplicates: number; invalid: number } {
  const existingNorms = prev.map((c) => c.normalizedPhone || normalizePhone(c.phone));
  const toAdd: ContactItem[] = [];
  let duplicates = 0;
  let invalid = 0;
  const now = Date.now();

  for (const item of parsed) {
    const norm = normalizePhone(item.phone);
    if (norm.length < 6) {
      invalid += 1;
      continue;
    }
    if (existingNorms.some((existing) => isSamePhone(existing, norm))) {
      duplicates += 1;
      continue;
    }
    existingNorms.push(norm);
    toAdd.push({
      id: makeContactId(),
      name: item.name.trim() || item.phone.trim(),
      phone: item.phone.trim(),
      normalizedPhone: norm,
      email: item.email.trim(),
      address: item.address.trim(),
      note: item.note.trim(),
      isFavorite: Boolean(item.isFavorite),
      createdAt: now,
      updatedAt: now,
    });
  }

  return {
    next: toAdd.length > 0 ? [...toAdd, ...prev] : prev,
    added: toAdd.length,
    duplicates,
    invalid,
  };
}

export const ContactsView: React.FC<ContactsViewProps> = ({
  userId,
  contacts,
  onChangeContacts,
  onFloatChat,
  onToast,
}) => {
  const [search, setSearch] = useState('');
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [detailTab, setDetailTab] = useState<'details' | 'chat'>('details');
  const [formOpen, setFormOpen] = useState(false);
  const [form, setForm] = useState<ContactFormValues>(EMPTY_FORM);
  const [nameError, setNameError] = useState<string | null>(null);
  const [phoneError, setPhoneError] = useState<string | null>(null);
  const [duplicateMatch, setDuplicateMatch] = useState<ContactItem | null>(null);
  const [confirmDelete, setConfirmDelete] = useState<ContactItem | null>(null);
  const [busyLabel, setBusyLabel] = useState<string | null>(null);

  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [syncMeta, setSyncMeta] = useState<ContactsSyncMeta | null>(() => loadContactsSyncMeta(userId));
  const [lastAutoAdded, setLastAutoAdded] = useState(0);
  const [hiddenPhoneCount, setHiddenPhoneCount] = useState(0);

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const contactsRef = useRef<ContactItem[]>(contacts);
  contactsRef.current = contacts;
  const syncSeqRef = useRef(0);

  const applyUpdateWithFeedback = useCallback(
    (updater: (prev: ContactItem[]) => ContactItem[]) => {
      const next = updater(contactsRef.current);
      contactsRef.current = next;
      const savedOk = saveContacts(userId, next);
      onChangeContacts(next);
      if (!savedOk) {
        onToast('error', 'Could not save contacts to browser storage (check storage quota/privacy settings).');
      }
      return next;
    },
    [onChangeContacts, onToast, userId],
  );

  const loadAndSyncContacts = useCallback(
    async (isManualRetry = false) => {
      const seq = ++syncSeqRef.current;
      setIsLoading(true);
      setLoadError(null);

      // 1. Immediately load from localStorage so saved contacts appear reliably after reload
      let localList: ContactItem[] = [];
      try {
        localList = loadContacts(userId);
        if (localList.length > 0 || contactsRef.current.length === 0) {
          onChangeContacts((prev) => {
            if (prev.length === 0) return localList;
            if (localList.length === 0) return prev;
            const seenIds = new Set(prev.map((c) => c.id));
            const seenNorms = prev.map((c) => c.normalizedPhone || normalizePhone(c.phone));
            const extras = localList.filter(
              (c) =>
                !seenIds.has(c.id) &&
                !seenNorms.some((n) => isSamePhone(n, c.normalizedPhone || normalizePhone(c.phone))),
            );
            return extras.length > 0 ? [...prev, ...extras] : prev;
          });
        }
        setSyncMeta(loadContactsSyncMeta(userId));
      } catch (err) {
        if (seq === syncSeqRef.current) {
          setLoadError(err instanceof Error ? err.message : 'Failed to read local contacts.');
          setIsLoading(false);
        }
        return;
      }

      // 2. Automatically check & restore from Telegram Saved Messages backup
      let workingList: ContactItem[] = contactsRef.current.length > 0 ? contactsRef.current : localList;
      let totalAdded = 0;
      let syncedSourceLabel: string | null = null;
      let backupMessageId = 0;
      let backupErr: string | null = null;

      try {
        const backup = await telegramService.findLatestContactsBackup(userId);
        if (seq !== syncSeqRef.current) return;

        if (backup) {
          const { blob, url } = await telegramService.downloadFileBlob(backup);
          try {
            const text = await blob.text();
            if (seq !== syncSeqRef.current) return;
            const parsed = parseVCard(text);
            if (parsed.length > 0) {
              const merged = mergeIntoList(workingList, parsed);
              workingList = merged.next;
              totalAdded += merged.added;
              syncedSourceLabel = backup.name;
              backupMessageId = backup.messageId;
              contactsRef.current = workingList;
              onChangeContacts(workingList);
              if (merged.added > 0 || workingList.length > 0) {
                saveContacts(userId, workingList);
              }
            }
          } finally {
            URL.revokeObjectURL(url);
          }
        }
      } catch (err) {
        if (seq !== syncSeqRef.current) return;
        backupErr = formatTelegramError(err);
      }

      // 3. Automatically sync real Telegram account contacts (contacts.GetContacts)
      let tgContactsErr: string | null = null;
      let tgFoundAny = false;
      try {
        const tgResult = await telegramService.getTelegramContacts();
        if (seq !== syncSeqRef.current) return;
        setHiddenPhoneCount(tgResult.skippedHiddenPhone);

        if (tgResult.contacts.length > 0) {
          tgFoundAny = true;
          const merged = mergeIntoList(workingList, tgResult.contacts);
          workingList = merged.next;
          totalAdded += merged.added;
          if (!syncedSourceLabel) {
            syncedSourceLabel = 'Telegram Contacts';
          }
          contactsRef.current = workingList;
          onChangeContacts(workingList);
          if (merged.added > 0 || workingList.length > 0) {
            saveContacts(userId, workingList);
          }
        }
      } catch (err) {
        if (seq !== syncSeqRef.current) return;
        tgContactsErr = formatTelegramError(err);
      }

      if (syncedSourceLabel || tgFoundAny) {
        const meta: ContactsSyncMeta = {
          syncedAt: Date.now(),
          fileName: syncedSourceLabel || 'Telegram Contacts',
          backupMessageId,
        };
        saveContactsSyncMeta(userId, meta);
        setSyncMeta(meta);
        setLastAutoAdded(totalAdded);
      }

      if (totalAdded > 0) {
        onToast(
          'success',
          `Synced ${totalAdded} ${totalAdded === 1 ? 'contact' : 'contacts'} from Telegram`,
        );
      } else if (isManualRetry && !backupErr && !tgContactsErr) {
        onToast(
          'info',
          workingList.length > 0
            ? 'Contacts are already up to date with Telegram.'
            : 'No Telegram contacts with visible phone numbers or Saved Messages backup found.',
        );
      }

      if (backupErr && tgContactsErr) {
        const msg = `Could not sync contacts from Telegram: ${tgContactsErr}`;
        setLoadError(msg);
        if (isManualRetry) onToast('error', msg);
      } else if (backupErr && isManualRetry) {
        onToast('info', `Telegram backup check skipped: ${backupErr}`);
      } else if (tgContactsErr && isManualRetry) {
        onToast('info', `Telegram contacts check skipped: ${tgContactsErr}`);
      }

      if (seq === syncSeqRef.current) {
        setIsLoading(false);
      }
    },
    [onChangeContacts, onToast, userId],
  );

  useEffect(() => {
    void loadAndSyncContacts(false);
    return () => {
      syncSeqRef.current += 1;
    };
  }, [loadAndSyncContacts]);

  const { favorites, regular } = useMemo(() => {
    const q = search.trim().toLowerCase();
    const qDigits = normalizePhone(search);
    const filtered = !q
      ? contacts
      : contacts.filter(
          (c) =>
            c.name.toLowerCase().includes(q) ||
            c.phone.toLowerCase().includes(q) ||
            (qDigits.length > 0 && c.normalizedPhone.includes(qDigits)) ||
            c.email.toLowerCase().includes(q),
        );
    const sorted = [...filtered].sort((a, b) =>
      a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }),
    );
    return {
      favorites: sorted.filter((c) => c.isFavorite),
      regular: sorted.filter((c) => !c.isFavorite),
    };
  }, [contacts, search]);

  const selectedContact = useMemo(
    () => contacts.find((c) => c.id === selectedId) ?? null,
    [contacts, selectedId],
  );

  const openAddForm = () => {
    setForm(EMPTY_FORM);
    setNameError(null);
    setPhoneError(null);
    setDuplicateMatch(null);
    setFormOpen(true);
  };

  const openEditForm = (contact: ContactItem) => {
    setForm({
      id: contact.id,
      name: contact.name,
      phone: contact.phone,
      email: contact.email,
      address: contact.address,
      note: contact.note,
      isFavorite: contact.isFavorite,
    });
    setNameError(null);
    setPhoneError(null);
    setDuplicateMatch(null);
    setFormOpen(true);
  };

  const handleSave = (forceDuplicate = false) => {
    const nameTrim = form.name.trim();
    const phoneTrim = form.phone.trim();
    let hasErr = false;
    if (!nameTrim) {
      setNameError('Please enter a contact name.');
      hasErr = true;
    } else {
      setNameError(null);
    }
    if (!isValidPhone(phoneTrim)) {
      setPhoneError('Enter a valid phone number (6–18 digits).');
      hasErr = true;
    } else {
      setPhoneError(null);
    }
    if (hasErr) return;

    const norm = normalizePhone(phoneTrim);
    if (!forceDuplicate) {
      const dup = contacts.find((c) => c.id !== form.id && isSamePhone(c.normalizedPhone, norm));
      if (dup) {
        setDuplicateMatch(dup);
        return;
      }
    }

    const now = Date.now();
    if (form.id) {
      const editingId = form.id;
      applyUpdateWithFeedback((prev) =>
        prev.map((c) =>
          c.id === editingId
            ? {
                ...c,
                name: nameTrim,
                phone: phoneTrim,
                normalizedPhone: norm,
                email: form.email.trim(),
                address: form.address.trim(),
                note: form.note.trim(),
                isFavorite: form.isFavorite,
                updatedAt: now,
              }
            : c,
        ),
      );
      onToast('success', `Updated ${nameTrim}`);
    } else {
      const created: ContactItem = {
        id: makeContactId(),
        name: nameTrim,
        phone: phoneTrim,
        normalizedPhone: norm,
        email: form.email.trim(),
        address: form.address.trim(),
        note: form.note.trim(),
        isFavorite: form.isFavorite,
        createdAt: now,
        updatedAt: now,
      };
      applyUpdateWithFeedback((prev) => [created, ...prev]);
      setSelectedId(created.id);
      setLoadError(null);
      onToast('success', `Added ${nameTrim}`);
    }
    setFormOpen(false);
    setDuplicateMatch(null);
  };

  const handleToggleFavorite = (contact: ContactItem) => {
    applyUpdateWithFeedback((prev) =>
      prev.map((c) =>
        c.id === contact.id ? { ...c, isFavorite: !c.isFavorite, updatedAt: Date.now() } : c,
      ),
    );
  };

  const handleConfirmDelete = () => {
    if (!confirmDelete) return;
    const target = confirmDelete;
    applyUpdateWithFeedback((prev) => prev.filter((c) => c.id !== target.id));
    if (selectedId === target.id) setSelectedId(null);
    onToast('info', `Deleted ${target.name}`);
    setConfirmDelete(null);
  };

  const mergeParsedContacts = (parsed: ParsedVCardContact[], sourceLabel: string) => {
    const merged = mergeIntoList(contactsRef.current, parsed);
    contactsRef.current = merged.next;
    const savedOk = saveContacts(userId, merged.next);
    onChangeContacts(merged.next);
    if (!savedOk) {
      onToast('error', 'Could not save contacts to browser storage (check storage quota/privacy settings).');
    }
    const parts = [`${merged.added} added`];
    if (merged.duplicates > 0) parts.push(`${merged.duplicates} duplicates skipped`);
    if (merged.invalid > 0) parts.push(`${merged.invalid} invalid skipped`);
    onToast('success', `${sourceLabel}: ${parts.join(', ')}`);
  };

  const handleImportVcfChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setBusyLabel('Importing .vcf file…');
    try {
      const text = await file.text();
      const parsed = parseVCard(text);
      if (parsed.length === 0) {
        onToast('error', 'No valid contacts found in this .vcf file.');
        return;
      }
      mergeParsedContacts(parsed, 'vCard import');
      setLoadError(null);
    } catch {
      onToast('error', 'Failed to read selected .vcf file.');
    } finally {
      setBusyLabel(null);
    }
  };

  const handleExportVcf = () => {
    if (contacts.length === 0) {
      onToast('info', 'No contacts to export yet.');
      return;
    }
    downloadVcfFile(contacts, VCARD_BACKUP_FILENAME);
    onToast('success', `Exported ${contacts.length} contacts to ${VCARD_BACKUP_FILENAME}`);
  };

  const handleBackupToTelegram = async () => {
    if (contacts.length === 0) {
      onToast('info', 'Add at least one contact before backing up.');
      return;
    }
    setBusyLabel('Backing up to Saved Messages…');
    try {
      const vcfText = serializeVCard(contacts);
      const file = new File([vcfText], VCARD_BACKUP_FILENAME, { type: VCARD_MIME });
      const uploaded = await telegramService.uploadFile(
        userId,
        'Saved Messages',
        file,
        undefined,
        undefined,
        {
          caption: `Teledruvw Contacts Backup v${APP_VERSION} (${contacts.length} contacts)`,
        },
      );
      const meta: ContactsSyncMeta = {
        syncedAt: Date.now(),
        fileName: uploaded?.name || VCARD_BACKUP_FILENAME,
        backupMessageId: uploaded?.messageId ?? 0,
      };
      saveContactsSyncMeta(userId, meta);
      setSyncMeta(meta);
      setLastAutoAdded(0);
      onToast('success', `Backed up ${contacts.length} contacts to Saved Messages`);
    } catch (err) {
      onToast('error', `Backup failed: ${formatTelegramError(err)}`);
    } finally {
      setBusyLabel(null);
    }
  };

  const handleRestoreFromTelegram = async () => {
    setBusyLabel('Restoring from Saved Messages…');
    setLoadError(null);
    try {
      const latest = await telegramService.findLatestContactsBackup(userId);
      if (!latest) {
        onToast('info', 'No contacts backup (.vcf) found in Saved Messages.');
        return;
      }
      const { blob, url } = await telegramService.downloadFileBlob(latest);
      try {
        const text = await blob.text();
        const parsed = parseVCard(text);
        if (parsed.length === 0) {
          onToast('error', 'Backup file contains no valid contacts.');
          return;
        }
        mergeParsedContacts(parsed, 'Telegram restore');
        const meta: ContactsSyncMeta = {
          syncedAt: Date.now(),
          fileName: latest.name,
          backupMessageId: latest.messageId,
        };
        saveContactsSyncMeta(userId, meta);
        setSyncMeta(meta);
      } finally {
        URL.revokeObjectURL(url);
      }
    } catch (err) {
      const msg = formatTelegramError(err);
      setLoadError(`Restore failed: ${msg}`);
      onToast('error', `Restore failed: ${msg}`);
    } finally {
      setBusyLabel(null);
    }
  };

  const renderContactRow = (c: ContactItem) => {
    const active = selectedId === c.id;
    return (
      <div
        key={c.id}
        className={`contact-row${active ? ' active' : ''}`}
        onClick={() => setSelectedId(c.id)}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            setSelectedId(c.id);
          }
        }}
      >
        <div
          className="avatar"
          style={
            c.isFavorite
              ? { background: 'linear-gradient(135deg, #f59e0b, var(--water-primary))' }
              : undefined
          }
        >
          {getInitials(c.name)}
        </div>
        <div style={{ minWidth: 0, flex: 1 }}>
          <div className="truncate" style={{ fontWeight: 600, fontSize: '0.95rem' }}>
            {c.name}
          </div>
          <div className="truncate" style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
            {c.phone}
          </div>
        </div>
        <button
          type="button"
          className="neu-icon-btn"
          style={{ width: 38, height: 38, minWidth: 38, minHeight: 38 }}
          aria-label={c.isFavorite ? 'Remove from favorites' : 'Add to favorites'}
          title={c.isFavorite ? 'Remove from favorites' : 'Add to favorites'}
          onClick={(e) => {
            e.stopPropagation();
            handleToggleFavorite(c);
          }}
        >
          <Star
            size={17}
            fill={c.isFavorite ? '#f59e0b' : 'none'}
            color={c.isFavorite ? '#f59e0b' : 'currentColor'}
          />
        </button>
      </div>
    );
  };

  const renderDetailContent = (c: ContactItem) => (
    <div className="contact-detail-scroll">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <button
          type="button"
          className={`neu-icon-btn${c.isFavorite ? ' active' : ''}`}
          onClick={() => handleToggleFavorite(c)}
          aria-label={c.isFavorite ? 'Unstar contact' : 'Star contact'}
        >
          <Star
            size={18}
            fill={c.isFavorite ? '#f59e0b' : 'none'}
            color={c.isFavorite ? '#f59e0b' : 'currentColor'}
          />
        </button>
        {onFloatChat && (
          <button
            type="button"
            className="neu-btn"
            style={{ minHeight: 36, padding: '0 12px', fontSize: '0.78rem' }}
            onClick={() => {
              onFloatChat(c);
              onToast('info', `Pinned chat with ${c.name} — keep chatting across tabs!`);
            }}
            title="Pin floating chat so you can browse other tabs"
          >
            <PictureInPicture2 size={14} />
            Float Chat
          </button>
        )}
      </div>

      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          textAlign: 'center',
          gap: 6,
        }}
      >
        <div
          className="avatar"
          style={{
            width: 78,
            height: 78,
            fontSize: '1.58rem',
            background: c.isFavorite
              ? 'linear-gradient(135deg, #f59e0b, var(--water-primary))'
              : undefined,
          }}
        >
          {getInitials(c.name)}
        </div>
        <h2 style={{ margin: '6px 0 0', fontSize: '1.24rem', fontWeight: 700 }}>{c.name}</h2>
        <div style={{ color: 'var(--water-primary)', fontWeight: 600, fontSize: '0.96rem' }}>
          {c.phone}
        </div>
      </div>

      <button
        type="button"
        className="neu-btn neu-btn-accent"
        style={{ width: '100%', minHeight: 46, fontSize: '0.94rem' }}
        onClick={() => setDetailTab('chat')}
      >
        <MessageSquare size={18} />
        Open Chat &amp; Call
      </button>

      <div className="quick-action-grid">
        <a
          href={`tel:${encodeURIComponent(c.phone)}`}
          className="quick-action-tile"
          style={{ color: '#1e9e89' }}
        >
          <Phone size={20} />
          <span>Call</span>
        </a>
        <a
          href={`sms:${encodeURIComponent(c.phone)}`}
          className="quick-action-tile"
          style={{ color: 'var(--water-primary)' }}
        >
          <MessageSquare size={20} />
          <span>SMS</span>
        </a>
        <a
          href={buildWhatsAppUrl(c.phone)}
          target="_blank"
          rel="noopener noreferrer"
          className="quick-action-tile"
          style={{ color: '#25d366' }}
        >
          <MessageSquare size={20} />
          <span>WhatsApp</span>
        </a>
        <a
          href={buildTelegramUrl(c.phone)}
          target="_blank"
          rel="noopener noreferrer"
          className="quick-action-tile"
          style={{ color: '#26a5e4' }}
        >
          <Send size={20} />
          <span>Telegram</span>
        </a>
      </div>

      {(c.email || c.address || c.note) && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {c.email && (
            <div className="neu-pressed" style={{ padding: 12, display: 'flex', gap: 10, alignItems: 'flex-start' }}>
              <Mail size={17} style={{ color: 'var(--water-primary)', marginTop: 2, flexShrink: 0 }} />
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>Email</div>
                <div style={{ fontSize: '0.9rem', wordBreak: 'break-word' }}>{c.email}</div>
              </div>
            </div>
          )}
          {c.address && (
            <div className="neu-pressed" style={{ padding: 12, display: 'flex', gap: 10, alignItems: 'flex-start' }}>
              <MapPin size={17} style={{ color: 'var(--water-primary)', marginTop: 2, flexShrink: 0 }} />
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>Address</div>
                <div style={{ fontSize: '0.9rem', wordBreak: 'break-word' }}>{c.address}</div>
              </div>
            </div>
          )}
          {c.note && (
            <div className="neu-pressed" style={{ padding: 12, display: 'flex', gap: 10, alignItems: 'flex-start' }}>
              <StickyNote size={17} style={{ color: 'var(--water-primary)', marginTop: 2, flexShrink: 0 }} />
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>Note</div>
                <div style={{ fontSize: '0.9rem', whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
                  {c.note}
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      <div style={{ display: 'flex', gap: 10, marginTop: 4 }}>
        <button
          type="button"
          className="neu-btn neu-btn-accent"
          style={{ flex: 1 }}
          onClick={() => openEditForm(c)}
        >
          <Edit3 size={16} />
          Edit
        </button>
        <button
          type="button"
          className="neu-btn neu-btn-danger"
          style={{ flex: 1 }}
          onClick={() => setConfirmDelete(c)}
        >
          <Trash2 size={16} />
          Delete
        </button>
      </div>
    </div>
  );

  const hasResults = favorites.length > 0 || regular.length > 0;
  const totalFavorites = useMemo(() => contacts.filter((c) => c.isFavorite).length, [contacts]);
  const showFullLoading = isLoading && contacts.length === 0;
  const showFullError = !isLoading && Boolean(loadError) && contacts.length === 0;

  return (
    <main className="neu-raised pane" style={{ overflow: 'hidden' }}>
      <input
        ref={fileInputRef}
        type="file"
        accept=".vcf,text/vcard,text/x-vcard"
        style={{ display: 'none' }}
        onChange={(e) => void handleImportVcfChange(e)}
      />

      <div
        style={{
          display: 'flex',
          flexWrap: 'wrap',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 10,
        }}
      >
        <div>
          <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 10 }}>
            <h1 style={{ margin: 0, fontSize: '1.35rem', fontWeight: 700, letterSpacing: '-0.02em' }}>
              Contacts
            </h1>
            {syncMeta && (
              <span
                className="contacts-sync-badge"
                title={`Last synced from ${syncMeta.fileName} at ${new Date(syncMeta.syncedAt).toLocaleString()}`}
              >
                <CheckCircle2 size={13} />
                Synced from Telegram{lastAutoAdded > 0 ? ` (+${lastAutoAdded})` : ''}
              </span>
            )}
          </div>
          <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', marginTop: 2 }}>
            {contacts.length} saved · {totalFavorites} favorites · Stored locally
          </div>
        </div>

        <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 8 }}>
          <button type="button" className="neu-btn neu-btn-accent" onClick={openAddForm}>
            <UserPlus size={16} />
            Add Contact
          </button>
          <button
            type="button"
            className="neu-btn"
            onClick={() => void loadAndSyncContacts(true)}
            disabled={isLoading || Boolean(busyLabel)}
            title="Sync with Telegram Saved Messages backup"
          >
            <RefreshCw size={15} className={isLoading ? 'spin' : undefined} />
            Sync
          </button>
          <button
            type="button"
            className="neu-btn"
            onClick={() => fileInputRef.current?.click()}
            disabled={Boolean(busyLabel)}
            title="Import .vcf file"
          >
            <Upload size={16} />
            Import .vcf
          </button>
          <button
            type="button"
            className="neu-btn"
            onClick={handleExportVcf}
            disabled={contacts.length === 0 || Boolean(busyLabel)}
            title="Export contacts as .vcf"
          >
            <Download size={16} />
            Export
          </button>
          <button
            type="button"
            className="neu-btn"
            onClick={() => void handleBackupToTelegram()}
            disabled={contacts.length === 0 || Boolean(busyLabel)}
            title="Backup contacts to Telegram Saved Messages"
          >
            <CloudUpload size={16} />
            Backup
          </button>
          <button
            type="button"
            className="neu-btn"
            onClick={() => void handleRestoreFromTelegram()}
            disabled={Boolean(busyLabel)}
            title="Restore contacts from Telegram Saved Messages"
          >
            <CloudDownload size={16} />
            Restore
          </button>
        </div>
      </div>

      <div className="neu-input-wrap">
        <Search size={17} style={{ color: 'var(--water-primary)', flexShrink: 0 }} />
        <input
          type="text"
          className="neu-input"
          placeholder="Search by name, phone number, or email…"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        {search && (
          <button
            type="button"
            className="neu-icon-btn"
            style={{ width: 32, height: 32, minWidth: 32, minHeight: 32 }}
            onClick={() => setSearch('')}
            aria-label="Clear search"
          >
            <X size={14} />
          </button>
        )}
      </div>

      {(busyLabel || (isLoading && contacts.length > 0)) && (
        <div
          className="neu-pressed"
          style={{
            padding: '10px 14px',
            fontSize: '0.86rem',
            color: 'var(--water-primary)',
            fontWeight: 600,
            display: 'flex',
            alignItems: 'center',
            gap: 10,
          }}
        >
          <Loader2 size={16} className="spin" />
          {busyLabel || 'Checking Telegram Saved Messages backup…'}
        </div>
      )}

      {!isLoading && loadError && contacts.length > 0 && (
        <div className="contacts-error-banner" role="alert">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0, flex: 1 }}>
            <AlertTriangle size={17} style={{ color: 'var(--danger)', flexShrink: 0 }} />
            <span style={{ fontSize: '0.84rem' }}>{loadError}</span>
          </div>
          <button
            type="button"
            className="neu-btn"
            style={{ minHeight: 36, padding: '0 12px', fontSize: '0.8rem' }}
            onClick={() => void loadAndSyncContacts(true)}
          >
            <RefreshCw size={14} />
            Retry
          </button>
        </div>
      )}

      <div className={`contacts-split${selectedContact ? ' has-detail' : ''}`}>
        <div className="pane-scroll" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {showFullLoading ? (
            <div className="contacts-status-card neu-pressed" aria-busy="true" aria-live="polite">
              <Loader2 size={32} className="spin" style={{ color: 'var(--water-primary)' }} />
              <div style={{ fontWeight: 700, fontSize: '1.05rem' }}>Loading contacts…</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)', maxWidth: 340 }}>
                Reading local storage, Telegram contacts, and Saved Messages backup.
              </div>
            </div>
          ) : showFullError ? (
            <div className="contacts-status-card neu-pressed" role="alert">
              <AlertTriangle size={32} style={{ color: 'var(--danger)' }} />
              <div style={{ fontWeight: 700, fontSize: '1.05rem' }}>Unable to load contacts</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)', maxWidth: 380 }}>
                {loadError}
              </div>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10, justifyContent: 'center', marginTop: 4 }}>
                <button
                  type="button"
                  className="neu-btn neu-btn-accent"
                  onClick={() => void loadAndSyncContacts(true)}
                >
                  <RefreshCw size={16} />
                  Retry
                </button>
                <button type="button" className="neu-btn" onClick={openAddForm}>
                  <UserPlus size={16} />
                  Add Contact
                </button>
              </div>
            </div>
          ) : !hasResults ? (
            <div className="contacts-status-card neu-pressed">
              <div
                style={{
                  width: 60,
                  height: 60,
                  borderRadius: 18,
                  background: 'rgba(74, 144, 226, 0.14)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  color: 'var(--water-primary)',
                }}
              >
                <Users size={28} />
              </div>
              <div style={{ fontWeight: 700, fontSize: '1.12rem' }}>
                {search.trim() ? 'No matching contacts' : 'No contacts yet'}
              </div>
              <div style={{ fontSize: '0.88rem', color: 'var(--text-secondary)', maxWidth: 360 }}>
                {search.trim()
                  ? 'Try another name or phone number.'
                  : hiddenPhoneCount > 0
                    ? `Telegram returned ${hiddenPhoneCount} ${hiddenPhoneCount === 1 ? 'contact' : 'contacts'}, but their phone numbers are hidden by Telegram privacy settings. You can still add contacts or import a .vcf file.`
                    : 'Contacts sync automatically from your Telegram account and Saved Messages backup. You can also add contacts or import a .vcf file.'}
              </div>
              {!search.trim() && (
                <div
                  style={{
                    display: 'flex',
                    flexWrap: 'wrap',
                    gap: 10,
                    justifyContent: 'center',
                    marginTop: 4,
                  }}
                >
                  <button type="button" className="neu-btn neu-btn-accent" onClick={openAddForm}>
                    <UserPlus size={16} />
                    Add your first contact
                  </button>
                  <button type="button" className="neu-btn" onClick={() => void loadAndSyncContacts(true)}>
                    <RefreshCw size={16} />
                    Sync Telegram
                  </button>
                  <button type="button" className="neu-btn" onClick={() => fileInputRef.current?.click()}>
                    <Upload size={16} />
                    Import .vcf
                  </button>
                  <button
                    type="button"
                    className="neu-btn"
                    onClick={() => void handleRestoreFromTelegram()}
                  >
                    <CloudDownload size={16} />
                    Restore Backup
                  </button>
                </div>
              )}
            </div>
          ) : (
            <>
              {favorites.length > 0 && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div className="contacts-section-label">
                    <span className="dot" style={{ background: '#f59e0b' }} />
                    Favorites ({favorites.length})
                  </div>
                  {favorites.map(renderContactRow)}
                </div>
              )}
              {regular.length > 0 && (
                <div
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 8,
                    marginTop: favorites.length > 0 ? 6 : 0,
                  }}
                >
                  <div className="contacts-section-label">
                    <span className="dot" style={{ background: 'var(--water-primary)' }} />
                    All Contacts ({regular.length})
                  </div>
                  {regular.map(renderContactRow)}
                </div>
              )}
            </>
          )}
        </div>

        {selectedContact && (
          <aside className={`neu-raised-sm contact-detail-pane${detailTab === 'chat' ? ' is-chat' : ''}`}>
            <div className="contact-detail-topbar">
              <div className="chat-seg-tabs" role="tablist" aria-label="Contact view mode" style={{ flex: 1 }}>
                <button
                  type="button"
                  role="tab"
                  aria-selected={detailTab === 'details'}
                  className={`chat-seg-tab${detailTab === 'details' ? ' active' : ''}`}
                  onClick={() => setDetailTab('details')}
                >
                  <User size={14} />
                  Details
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={detailTab === 'chat'}
                  className={`chat-seg-tab${detailTab === 'chat' ? ' active' : ''}`}
                  onClick={() => setDetailTab('chat')}
                >
                  <MessageSquare size={14} />
                  Chat
                </button>
              </div>
              <button
                type="button"
                className="neu-icon-btn"
                style={{ width: 36, height: 36, minWidth: 36, minHeight: 36, flexShrink: 0 }}
                onClick={() => setSelectedId(null)}
                aria-label="Close contact panel"
                title="Close"
              >
                <X size={16} />
              </button>
            </div>

            {detailTab === 'details' ? (
              renderDetailContent(selectedContact)
            ) : (
              <div className="contact-detail-chat-body">
                <ContactChatPanel
                  key={selectedContact.id}
                  contact={selectedContact}
                  variant="inline"
                  onFloatToDock={
                    onFloatChat
                      ? () => {
                          onFloatChat(selectedContact);
                          setDetailTab('details');
                          onToast('info', `Chat with ${selectedContact.name} pinned — browse freely!`);
                        }
                      : undefined
                  }
                  onToast={onToast}
                />
              </div>
            )}
          </aside>
        )}
      </div>

      {formOpen && (
        <div className="modal-backdrop" onClick={() => setFormOpen(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                marginBottom: 16,
              }}
            >
              <h2 style={{ margin: 0, fontSize: '1.2rem', fontWeight: 700 }}>
                {form.id ? 'Edit Contact' : 'Add Contact'}
              </h2>
              <button
                type="button"
                className="neu-icon-btn"
                onClick={() => setFormOpen(false)}
                aria-label="Close"
              >
                <X size={18} />
              </button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
              <div>
                <div className="neu-input-wrap">
                  <input
                    type="text"
                    className="neu-input"
                    placeholder="Full name *"
                    value={form.name}
                    onChange={(e) => {
                      setForm((prev) => ({ ...prev, name: e.target.value }));
                      setNameError(null);
                      setDuplicateMatch(null);
                    }}
                  />
                </div>
                {nameError && (
                  <div style={{ color: 'var(--danger)', fontSize: '0.78rem', marginTop: 4 }}>
                    {nameError}
                  </div>
                )}
              </div>

              <div>
                <div className="neu-input-wrap">
                  <Phone size={16} style={{ color: 'var(--water-primary)' }} />
                  <input
                    type="tel"
                    className="neu-input"
                    placeholder="Phone number (e.g. +88017...) *"
                    value={form.phone}
                    onChange={(e) => {
                      setForm((prev) => ({ ...prev, phone: e.target.value }));
                      setPhoneError(null);
                      setDuplicateMatch(null);
                    }}
                  />
                </div>
                {phoneError && (
                  <div style={{ color: 'var(--danger)', fontSize: '0.78rem', marginTop: 4 }}>
                    {phoneError}
                  </div>
                )}
              </div>

              <div className="neu-input-wrap">
                <Mail size={16} style={{ color: 'var(--water-primary)' }} />
                <input
                  type="email"
                  className="neu-input"
                  placeholder="Email (optional)"
                  value={form.email}
                  onChange={(e) => setForm((prev) => ({ ...prev, email: e.target.value }))}
                />
              </div>

              <div className="neu-input-wrap">
                <MapPin size={16} style={{ color: 'var(--water-primary)' }} />
                <input
                  type="text"
                  className="neu-input"
                  placeholder="Address (optional)"
                  value={form.address}
                  onChange={(e) => setForm((prev) => ({ ...prev, address: e.target.value }))}
                />
              </div>

              <div className="neu-input-wrap" style={{ alignItems: 'flex-start' }}>
                <StickyNote size={16} style={{ color: 'var(--water-primary)', marginTop: 12 }} />
                <textarea
                  className="neu-input"
                  rows={2}
                  placeholder="Note (optional)"
                  value={form.note}
                  onChange={(e) => setForm((prev) => ({ ...prev, note: e.target.value }))}
                  style={{ resize: 'vertical' }}
                />
              </div>

              {duplicateMatch && (
                <div
                  style={{
                    display: 'flex',
                    gap: 10,
                    padding: 12,
                    borderRadius: 14,
                    background: 'rgba(217, 130, 43, 0.16)',
                    border: '1px solid rgba(217, 130, 43, 0.45)',
                  }}
                >
                  <AlertTriangle
                    size={18}
                    style={{ color: 'var(--warning)', flexShrink: 0, marginTop: 2 }}
                  />
                  <div style={{ fontSize: '0.84rem' }}>
                    <div style={{ fontWeight: 700, color: 'var(--warning)' }}>
                      Duplicate phone number
                    </div>
                    <div>
                      <strong>{duplicateMatch.name}</strong> ({duplicateMatch.phone}) already uses
                      this number.
                    </div>
                  </div>
                </div>
              )}

              <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 4 }}>
                <button
                  type="button"
                  className={`neu-icon-btn${form.isFavorite ? ' active' : ''}`}
                  onClick={() => setForm((prev) => ({ ...prev, isFavorite: !prev.isFavorite }))}
                  aria-label="Toggle favorite"
                  title="Mark as favorite"
                >
                  <Star
                    size={18}
                    fill={form.isFavorite ? '#f59e0b' : 'none'}
                    color={form.isFavorite ? '#f59e0b' : 'currentColor'}
                  />
                </button>
                <button
                  type="button"
                  className="neu-btn"
                  style={{ flex: 1 }}
                  onClick={() => setFormOpen(false)}
                >
                  Cancel
                </button>
                <button
                  type="button"
                  className="neu-btn neu-btn-accent"
                  style={{ flex: 1 }}
                  onClick={() => handleSave(Boolean(duplicateMatch))}
                >
                  {duplicateMatch ? 'Save anyway' : 'Save'}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {confirmDelete && (
        <div className="modal-backdrop" onClick={() => setConfirmDelete(null)}>
          <div className="modal-card" style={{ maxWidth: 380 }} onClick={(e) => e.stopPropagation()}>
            <h2 style={{ margin: '0 0 8px', fontSize: '1.15rem', fontWeight: 700 }}>
              Delete contact?
            </h2>
            <p style={{ margin: '0 0 18px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>
              Remove <strong>{confirmDelete.name}</strong> from your saved contacts?
            </p>
            <div style={{ display: 'flex', gap: 10 }}>
              <button
                type="button"
                className="neu-btn"
                style={{ flex: 1 }}
                onClick={() => setConfirmDelete(null)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="neu-btn neu-btn-danger"
                style={{ flex: 1 }}
                onClick={handleConfirmDelete}
              >
                <Trash2 size={15} />
                Delete
              </button>
            </div>
          </div>
        </div>
      )}
    </main>
  );
};
