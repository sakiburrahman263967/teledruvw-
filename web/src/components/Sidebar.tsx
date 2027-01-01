import React, { useState } from 'react';
import {
  Bookmark,
  BookUser,
  Droplets,
  FolderHeart,
  HardDrive,
  Info,
  LogOut,
  Moon,
  Search,
  Star,
  Sun,
  Users,
  Waves,
  type LucideIcon,
} from 'lucide-react';
import type { NavSection, TelegramUserInfo, ThemeMode } from '../types';
import { getInitials } from '../utils/format';

interface SidebarProps {
  section: NavSection;
  onSelectSection: (section: NavSection) => void;
  user: TelegramUserInfo;
  myFoldersCount: number;
  favoritesCount: number;
  contactsCount: number;
  theme: ThemeMode;
  onToggleTheme: () => void;
  reduceMotion: boolean;
  onToggleReduceMotion: () => void;
  onOpenCredits: () => void;
  onLogout: () => Promise<void>;
}

const NAV_ITEMS: Array<{
  id: NavSection;
  label: string;
  shortLabel: string;
  icon: LucideIcon;
}> = [
  { id: 'my-folders', label: 'My Folders', shortLabel: 'Folders', icon: FolderHeart },
  { id: 'all-groups', label: 'All Groups', shortLabel: 'All', icon: Users },
  { id: 'saved', label: 'Saved Messages', shortLabel: 'Saved', icon: Bookmark },
  { id: 'favorites', label: 'Favorites', shortLabel: 'Starred', icon: Star },
  { id: 'contacts', label: 'Contacts', shortLabel: 'Contacts', icon: BookUser },
  { id: 'drive', label: 'Drive & Backup', shortLabel: 'Drive', icon: HardDrive },
  { id: 'search', label: 'Search', shortLabel: 'Search', icon: Search },
];

export const Sidebar: React.FC<SidebarProps> = ({
  section,
  onSelectSection,
  user,
  myFoldersCount,
  favoritesCount,
  contactsCount,
  theme,
  onToggleTheme,
  reduceMotion,
  onToggleReduceMotion,
  onOpenCredits,
  onLogout,
}) => {
  const [confirmLogout, setConfirmLogout] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);

  const handleLogoutClick = async () => {
    if (!confirmLogout) {
      setConfirmLogout(true);
      window.setTimeout(() => setConfirmLogout(false), 4000);
      return;
    }
    setLoggingOut(true);
    try {
      await onLogout();
    } finally {
      setLoggingOut(false);
      setConfirmLogout(false);
    }
  };

  return (
    <>
      <aside className="neu-raised sidebar" aria-label="Primary navigation">
        <div className="brand-row">
          <div className="brand-mark">
            <Droplets size={22} />
          </div>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontWeight: 700, fontSize: '1.12rem', letterSpacing: '-0.02em' }}>
              Teledruvw
            </div>
            <div style={{ fontSize: '0.73rem', color: 'var(--text-secondary)', fontWeight: 500 }}>
              Telegram Cloud Drive
            </div>
          </div>
        </div>

        <nav className="nav-list">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = section === item.id;
            const badge =
              item.id === 'my-folders' && myFoldersCount > 0
                ? myFoldersCount
                : item.id === 'favorites' && favoritesCount > 0
                  ? favoritesCount
                  : item.id === 'contacts' && contactsCount > 0
                    ? contactsCount
                    : null;
            return (
              <button
                key={item.id}
                type="button"
                className={`nav-item${active ? ' active' : ''}`}
                onClick={() => onSelectSection(item.id)}
                aria-current={active ? 'page' : undefined}
              >
                <Icon size={19} />
                <span className="truncate">{item.label}</span>
                {badge !== null && <span className="nav-badge">{badge}</span>}
              </button>
            );
          })}
        </nav>

        <div style={{ marginTop: 'auto', display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div className="neu-pressed" style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', gap: 10 }}>
            <div className="avatar" style={{ width: 36, height: 36, fontSize: '0.8rem' }}>
              {getInitials(user.displayName)}
            </div>
            <div style={{ minWidth: 0, flex: 1 }}>
              <div className="truncate" style={{ fontWeight: 600, fontSize: '0.86rem' }}>
                {user.displayName}
              </div>
              <div className="truncate" style={{ fontSize: '0.73rem', color: 'var(--text-secondary)' }}>
                {user.username ? `@${user.username}` : user.phone ? `+${user.phone}` : 'Connected'}
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onToggleTheme}
              title={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
              aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
            >
              {theme === 'dark' ? <Sun size={18} /> : <Moon size={18} />}
            </button>
            <button
              type="button"
              className={`neu-icon-btn${!reduceMotion ? ' active' : ''}`}
              onClick={onToggleReduceMotion}
              title={reduceMotion ? 'Enable wave animation' : 'Pause wave animation'}
              aria-label={reduceMotion ? 'Enable wave animation' : 'Pause wave animation'}
            >
              <Waves size={18} />
            </button>
            <button
              type="button"
              className="neu-icon-btn"
              onClick={onOpenCredits}
              title="About developer"
              aria-label="About developer"
            >
              <Info size={18} />
            </button>
            <button
              type="button"
              className="neu-icon-btn neu-btn-danger"
              onClick={() => void handleLogoutClick()}
              disabled={loggingOut}
              title={confirmLogout ? 'Click again to confirm logout' : 'Sign out'}
              aria-label={confirmLogout ? 'Click again to confirm logout' : 'Sign out'}
              style={confirmLogout ? { borderColor: 'var(--danger)', borderWidth: 1.5 } : undefined}
            >
              <LogOut size={18} />
            </button>
          </div>
          {confirmLogout && (
            <div style={{ fontSize: '0.74rem', color: 'var(--danger)', textAlign: 'center', fontWeight: 600 }}>
              Click logout again to sign out
            </div>
          )}
        </div>
      </aside>

      <nav className="mobile-nav" aria-label="Mobile navigation">
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const active = section === item.id;
          return (
            <button
              key={item.id}
              type="button"
              className={`mobile-nav-btn${active ? ' active' : ''}`}
              onClick={() => onSelectSection(item.id)}
              aria-current={active ? 'page' : undefined}
            >
              <Icon size={20} />
              <span>{item.shortLabel}</span>
            </button>
          );
        })}
      </nav>
    </>
  );
};
