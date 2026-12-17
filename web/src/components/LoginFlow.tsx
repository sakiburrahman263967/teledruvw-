import React, { useEffect, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  Droplets,
  ExternalLink,
  Eye,
  EyeOff,
  Hash,
  KeyRound,
  Loader2,
  Lock,
  Moon,
  Phone,
  RefreshCw,
  ShieldCheck,
  Sun,
} from 'lucide-react';
import { APP_LINKS } from '../constants';
import { telegramService } from '../services/telegramService';
import type { LoginStep, StoredAuth, TelegramUserInfo, ThemeMode } from '../types';
import { extractFloodWaitSeconds, formatDuration, formatTelegramError } from '../utils/format';

interface LoginFlowProps {
  theme: ThemeMode;
  onToggleTheme: () => void;
  onAuthenticated: (auth: StoredAuth, user: TelegramUserInfo) => void;
  onOpenCredits: () => void;
}

const STEP_LABELS: Record<LoginStep, string> = {
  credentials: 'Step 1 of 3 · API Credentials',
  phone: 'Step 2 of 3 · Phone Number',
  code: 'Step 3 of 3 · Verification Code',
  password: 'Two-Step Verification',
};

export const LoginFlow: React.FC<LoginFlowProps> = ({
  theme,
  onToggleTheme,
  onAuthenticated,
  onOpenCredits,
}) => {
  const [step, setStep] = useState<LoginStep>('credentials');
  const [apiIdStr, setApiIdStr] = useState('');
  const [apiHash, setApiHash] = useState('');
  const [showHash, setShowHash] = useState(false);

  const [phone, setPhone] = useState('');
  const [phoneCodeHash, setPhoneCodeHash] = useState('');
  const [isCodeViaApp, setIsCodeViaApp] = useState(true);
  const [code, setCode] = useState('');

  const [password, setPassword] = useState('');
  const [passwordHint, setPasswordHint] = useState<string | undefined>();
  const [showPassword, setShowPassword] = useState(false);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [floodSeconds, setFloodSeconds] = useState(0);

  useEffect(() => {
    if (floodSeconds <= 0) return;
    const timer = window.setInterval(() => {
      setFloodSeconds((prev) => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [floodSeconds]);

  const handleError = (err: unknown) => {
    const wait = extractFloodWaitSeconds(err);
    if (wait !== null) {
      setFloodSeconds(wait);
    }
    setError(formatTelegramError(err));
  };

  const handleCredentialsSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const parsedId = Number.parseInt(apiIdStr.trim(), 10);
    const trimmedHash = apiHash.trim();
    if (!Number.isFinite(parsedId) || parsedId <= 0) {
      setError('Enter a valid numeric API ID from my.telegram.org.');
      return;
    }
    if (trimmedHash.length < 16 || !/^[a-fA-F0-9]+$/.test(trimmedHash)) {
      setError('Enter the 32-character hexadecimal API Hash from my.telegram.org.');
      return;
    }
    setStep('phone');
  };

  const requestCode = async (forceSMS = false) => {
    setError(null);
    const cleanedPhone = phone.replace(/[^\d+]/g, '');
    if (!cleanedPhone.startsWith('+') || cleanedPhone.length < 8) {
      setError('Include your country code starting with +, e.g. +8801XXXXXXXXX.');
      return;
    }
    const parsedId = Number.parseInt(apiIdStr.trim(), 10);
    const trimmedHash = apiHash.trim();

    setBusy(true);
    try {
      const res = await telegramService.sendLoginCode(parsedId, trimmedHash, cleanedPhone, forceSMS);
      setPhone(cleanedPhone);
      setPhoneCodeHash(res.phoneCodeHash);
      setIsCodeViaApp(res.isCodeViaApp);
      setCode('');
      setStep('code');
    } catch (err) {
      handleError(err);
    } finally {
      setBusy(false);
    }
  };

  const handlePhoneSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    void requestCode(false);
  };

  const handleCodeSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const cleanedCode = code.replace(/\D/g, '');
    if (cleanedCode.length < 4) {
      setError('Enter the verification code sent by Telegram.');
      return;
    }
    const parsedId = Number.parseInt(apiIdStr.trim(), 10);
    const trimmedHash = apiHash.trim();

    setBusy(true);
    try {
      const res = await telegramService.signInWithCode(phone, phoneCodeHash, cleanedCode);
      if (res.status === 'password_required') {
        setPasswordHint(res.hint);
        setPassword('');
        setStep('password');
      } else {
        onAuthenticated(
          { apiId: parsedId, apiHash: trimmedHash, sessionString: res.sessionString },
          res.user,
        );
      }
    } catch (err) {
      handleError(err);
    } finally {
      setBusy(false);
    }
  };

  const handlePasswordSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!password) {
      setError('Enter your Telegram 2FA cloud password.');
      return;
    }
    const parsedId = Number.parseInt(apiIdStr.trim(), 10);
    const trimmedHash = apiHash.trim();

    setBusy(true);
    try {
      const res = await telegramService.signInWithPassword(password);
      onAuthenticated(
        { apiId: parsedId, apiHash: trimmedHash, sessionString: res.sessionString },
        res.user,
      );
    } catch (err) {
      handleError(err);
    } finally {
      setBusy(false);
    }
  };

  const isLocked = busy || floodSeconds > 0;

  return (
    <div className="login-page">
      <div className="neu-raised login-card">
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
            <div className="brand-mark">
              <Droplets size={24} />
            </div>
            <div>
              <h1 style={{ margin: 0, fontSize: '1.3rem', fontWeight: 700, letterSpacing: '-0.02em' }}>
                Teledruvw
              </h1>
              <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', fontWeight: 500 }}>
                {STEP_LABELS[step]}
              </div>
            </div>
          </div>
          <button
            type="button"
            className="neu-icon-btn"
            onClick={onToggleTheme}
            aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
            title={theme === 'dark' ? 'Light mode' : 'Dark mode'}
          >
            {theme === 'dark' ? <Sun size={18} /> : <Moon size={18} />}
          </button>
        </div>

        {step === 'credentials' && (
          <form onSubmit={handleCredentialsSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div className="neu-pressed" style={{ padding: '12px 14px', fontSize: '0.83rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
              <div style={{ fontWeight: 700, color: 'var(--text-primary)', marginBottom: 4 }}>
                How to get your Telegram API keys
              </div>
              1. Open{' '}
              <a href={APP_LINKS.myTelegramOrg} target="_blank" rel="noopener noreferrer" style={{ fontWeight: 600 }}>
                my.telegram.org/apps <ExternalLink size={12} style={{ verticalAlign: 'middle' }} />
              </a>{' '}
              and sign in with your phone number.
              <br />
              2. Open <strong>API development tools</strong> and create an app (any title works).
              <br />
              3. Copy your <strong>App api_id</strong> and <strong>App api_hash</strong> below.
            </div>

            <div>
              <label htmlFor="api-id-input" style={{ display: 'block', fontSize: '0.82rem', fontWeight: 600, marginBottom: 6, color: 'var(--text-secondary)' }}>
                API ID
              </label>
              <div className="neu-input-wrap">
                <Hash size={17} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                <input
                  id="api-id-input"
                  className="neu-input mono"
                  type="text"
                  inputMode="numeric"
                  placeholder="12345678"
                  value={apiIdStr}
                  onChange={(e) => setApiIdStr(e.target.value.replace(/\D/g, ''))}
                  autoComplete="off"
                />
              </div>
            </div>

            <div>
              <label htmlFor="api-hash-input" style={{ display: 'block', fontSize: '0.82rem', fontWeight: 600, marginBottom: 6, color: 'var(--text-secondary)' }}>
                API Hash
              </label>
              <div className="neu-input-wrap">
                <KeyRound size={17} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                <input
                  id="api-hash-input"
                  className="neu-input mono"
                  type={showHash ? 'text' : 'password'}
                  placeholder="32-character hex hash"
                  value={apiHash}
                  onChange={(e) => setApiHash(e.target.value.trim())}
                  autoComplete="off"
                />
                <button
                  type="button"
                  onClick={() => setShowHash((v) => !v)}
                  aria-label={showHash ? 'Hide API hash' : 'Show API hash'}
                  style={{ border: 'none', background: 'transparent', cursor: 'pointer', color: 'var(--text-secondary)', display: 'inline-flex', padding: 4 }}
                >
                  {showHash ? <EyeOff size={17} /> : <Eye size={17} />}
                </button>
              </div>
            </div>

            <button type="submit" className="neu-btn neu-btn-accent" style={{ width: '100%', marginTop: 4 }}>
              Continue <ArrowRight size={17} />
            </button>
          </form>
        )}

        {step === 'phone' && (
          <form onSubmit={handlePhoneSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <p style={{ margin: 0, fontSize: '0.88rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
              Enter the phone number linked to your Telegram account, including your country code.
            </p>
            <div>
              <label htmlFor="phone-input" style={{ display: 'block', fontSize: '0.82rem', fontWeight: 600, marginBottom: 6, color: 'var(--text-secondary)' }}>
                Phone Number
              </label>
              <div className="neu-input-wrap">
                <Phone size={17} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                <input
                  id="phone-input"
                  className="neu-input mono"
                  type="tel"
                  placeholder="+8801XXXXXXXXX"
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  autoFocus
                  disabled={busy}
                />
              </div>
            </div>

            <div style={{ display: 'flex', gap: 10 }}>
              <button
                type="button"
                className="neu-btn"
                onClick={() => {
                  setError(null);
                  setStep('credentials');
                }}
                disabled={busy}
              >
                <ArrowLeft size={16} /> Back
              </button>
              <button type="submit" className="neu-btn neu-btn-accent" style={{ flex: 1 }} disabled={isLocked}>
                {busy ? <Loader2 size={17} className="spin" /> : null}
                {floodSeconds > 0
                  ? `Wait ${formatDuration(floodSeconds)}`
                  : busy
                    ? 'Connecting...'
                    : 'Send Code'}
              </button>
            </div>
          </form>
        )}

        {step === 'code' && (
          <form onSubmit={handleCodeSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <p style={{ margin: 0, fontSize: '0.88rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
              We sent a login code to <strong style={{ color: 'var(--text-primary)' }}>{phone}</strong>{' '}
              {isCodeViaApp ? 'inside your Telegram app.' : 'via SMS.'}
            </p>
            <div>
              <label htmlFor="otp-input" style={{ display: 'block', fontSize: '0.82rem', fontWeight: 600, marginBottom: 6, color: 'var(--text-secondary)' }}>
                Verification Code
              </label>
              <div className="neu-input-wrap">
                <KeyRound size={17} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                <input
                  id="otp-input"
                  className="neu-input mono"
                  type="text"
                  inputMode="numeric"
                  placeholder="12345"
                  value={code}
                  onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 8))}
                  autoFocus
                  autoComplete="one-time-code"
                  disabled={busy}
                  style={{ letterSpacing: '0.2em', fontSize: '1.1rem', fontWeight: 600 }}
                />
              </div>
            </div>

            <div style={{ display: 'flex', gap: 10 }}>
              <button
                type="button"
                className="neu-btn"
                onClick={() => {
                  setError(null);
                  setStep('phone');
                }}
                disabled={busy}
              >
                <ArrowLeft size={16} /> Back
              </button>
              <button type="submit" className="neu-btn neu-btn-accent" style={{ flex: 1 }} disabled={isLocked}>
                {busy ? <Loader2 size={17} className="spin" /> : null}
                {floodSeconds > 0
                  ? `Wait ${formatDuration(floodSeconds)}`
                  : busy
                    ? 'Verifying...'
                    : 'Sign In'}
              </button>
            </div>

            <button
              type="button"
              className="neu-btn"
              onClick={() => void requestCode(false)}
              disabled={isLocked}
              style={{ width: '100%', fontSize: '0.84rem' }}
            >
              <RefreshCw size={15} />
              {floodSeconds > 0 ? `Resend available in ${formatDuration(floodSeconds)}` : 'Resend Code'}
            </button>
          </form>
        )}

        {step === 'password' && (
          <form onSubmit={handlePasswordSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <p style={{ margin: 0, fontSize: '0.88rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
              Your account is protected with a Two-Step Verification password.
              {passwordHint ? (
                <>
                  {' '}
                  Hint: <strong style={{ color: 'var(--text-primary)' }}>{passwordHint}</strong>
                </>
              ) : null}
            </p>
            <div>
              <label htmlFor="password-input" style={{ display: 'block', fontSize: '0.82rem', fontWeight: 600, marginBottom: 6, color: 'var(--text-secondary)' }}>
                Cloud Password
              </label>
              <div className="neu-input-wrap">
                <Lock size={17} style={{ color: 'var(--text-secondary)', flexShrink: 0 }} />
                <input
                  id="password-input"
                  className="neu-input"
                  type={showPassword ? 'text' : 'password'}
                  placeholder="Enter your 2FA password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoFocus
                  disabled={busy}
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((v) => !v)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  style={{ border: 'none', background: 'transparent', cursor: 'pointer', color: 'var(--text-secondary)', display: 'inline-flex', padding: 4 }}
                >
                  {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
                </button>
              </div>
            </div>

            <div style={{ display: 'flex', gap: 10 }}>
              <button
                type="button"
                className="neu-btn"
                onClick={() => {
                  setError(null);
                  setStep('phone');
                }}
                disabled={busy}
              >
                <ArrowLeft size={16} /> Back
              </button>
              <button type="submit" className="neu-btn neu-btn-accent" style={{ flex: 1 }} disabled={isLocked}>
                {busy ? <Loader2 size={17} className="spin" /> : null}
                {floodSeconds > 0
                  ? `Wait ${formatDuration(floodSeconds)}`
                  : busy
                    ? 'Unlocking...'
                    : 'Unlock Account'}
              </button>
            </div>
          </form>
        )}

        {error && (
          <div
            className="neu-pressed"
            role="alert"
            style={{
              padding: '11px 13px',
              display: 'flex',
              alignItems: 'flex-start',
              gap: 9,
              color: 'var(--danger)',
              fontSize: '0.84rem',
              lineHeight: 1.4,
              fontWeight: 500,
            }}
          >
            <AlertCircle size={17} style={{ flexShrink: 0, marginTop: 1 }} />
            <span>
              {error}
              {floodSeconds > 0 ? ` (${formatDuration(floodSeconds)} remaining)` : ''}
            </span>
          </div>
        )}

        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, paddingTop: 4, borderTop: '1px solid var(--outline)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: '0.75rem', color: 'var(--text-secondary)' }}>
            <ShieldCheck size={15} style={{ color: 'var(--success)', flexShrink: 0 }} />
            <span>Saved locally only &middot; Direct to Telegram</span>
          </div>
          <button
            type="button"
            onClick={onOpenCredits}
            style={{
              border: 'none',
              background: 'transparent',
              color: 'var(--water-primary)',
              fontSize: '0.76rem',
              fontWeight: 600,
              cursor: 'pointer',
              whiteSpace: 'nowrap',
            }}
          >
            Credits
          </button>
        </div>
      </div>
    </div>
  );
};
