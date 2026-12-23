import React, { useEffect, useState } from 'react';
import { Download, RefreshCw, Sparkles, X } from 'lucide-react';
import { APP_LINKS, APP_VERSION } from '../constants';

interface GitHubAsset {
  name?: string;
  browser_download_url?: string;
}

interface GitHubRelease {
  tag_name?: string;
  html_url?: string;
  draft?: boolean;
  assets?: GitHubAsset[];
}

function isNewerSemver(remote: string, current: string): boolean {
  const rClean = remote.trim().replace(/^v/i, '').split(/[-+]/)[0];
  const cClean = current.trim().replace(/^v/i, '').split(/[-+]/)[0];
  if (!rClean) return false;
  const rParts = rClean.split('.').map((p) => Number.parseInt(p.replace(/\D/g, ''), 10) || 0);
  const cParts = cClean.split('.').map((p) => Number.parseInt(p.replace(/\D/g, ''), 10) || 0);
  const len = Math.max(rParts.length, cParts.length);
  for (let i = 0; i < len; i += 1) {
    const r = rParts[i] ?? 0;
    const c = cParts[i] ?? 0;
    if (r !== c) return r > c;
  }
  return false;
}

const DISMISS_KEY = 'teledruvw_dismissed_web_update';

export const UpdateBanner: React.FC = () => {
  const [release, setRelease] = useState<{ tag: string; apkUrl: string } | null>(null);

  useEffect(() => {
    let cancelled = false;
    const controller = new AbortController();

    const check = async () => {
      try {
        const res = await fetch(APP_LINKS.githubLatestReleaseApi, {
          headers: { Accept: 'application/vnd.github+json' },
          signal: controller.signal,
          cache: 'no-store',
        });
        if (!res.ok) return;
        const data = (await res.json()) as GitHubRelease;
        if (cancelled || data.draft || !data.tag_name) return;
        const tag = data.tag_name.trim();
        if (!isNewerSemver(tag, APP_VERSION)) return;
        if (sessionStorage.getItem(DISMISS_KEY) === tag) return;

        const apkAsset =
          data.assets?.find((a) => a.name?.toLowerCase() === 'app-release.apk') ??
          data.assets?.find((a) => a.name?.toLowerCase().endsWith('.apk'));

        setRelease({
          tag,
          apkUrl: apkAsset?.browser_download_url || data.html_url || APP_LINKS.githubReleases,
        });
      } catch {
        // Silent fail on network/rate-limit issues
      }
    };

    void check();
    return () => {
      cancelled = true;
      controller.abort();
    };
  }, []);

  if (!release) return null;

  const handleDismiss = () => {
    try {
      sessionStorage.setItem(DISMISS_KEY, release.tag);
    } catch {
      // ignore
    }
    setRelease(null);
  };

  return (
    <div className="update-banner" role="status" aria-live="polite">
      <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0, flex: 1 }}>
        <Sparkles size={18} style={{ color: 'var(--water-primary)', flexShrink: 0 }} />
        <div style={{ fontSize: '0.86rem', minWidth: 0 }}>
          <strong>New version available ({release.tag})</strong>
          <span style={{ color: 'var(--text-secondary)', marginLeft: 6 }}>
            Refresh to get the latest updates.
          </span>
        </div>
      </div>

      <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
        <button
          type="button"
          className="neu-btn neu-btn-accent"
          style={{ minHeight: 36, padding: '0 12px', fontSize: '0.8rem' }}
          onClick={() => window.location.reload()}
        >
          <RefreshCw size={14} />
          Refresh
        </button>
        <a
          href={release.apkUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="neu-btn"
          style={{ minHeight: 36, padding: '0 12px', fontSize: '0.8rem', textDecoration: 'none' }}
        >
          <Download size={14} />
          APK
        </a>
        <button
          type="button"
          className="neu-icon-btn"
          style={{ width: 34, height: 34, minWidth: 34, minHeight: 34 }}
          onClick={handleDismiss}
          aria-label="Dismiss update notice"
          title="Dismiss"
        >
          <X size={15} />
        </button>
      </div>
    </div>
  );
};
