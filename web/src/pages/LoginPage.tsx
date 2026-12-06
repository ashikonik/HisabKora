import { useState, type FormEvent } from 'react';
import { useAuth } from '../auth/AuthContext';
import { api } from '../lib/api';

type AuthMode = 'signin' | 'register' | 'reset';

export function LoginPage() {
  const { signIn, register } = useAuth();
  const [mode, setMode] = useState<AuthMode>('signin');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [recoveryCode, setRecoveryCode] = useState('');
  const [newRecoveryBanner, setNewRecoveryBanner] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNewRecoveryBanner(null);
    try {
      if (mode === 'signin') {
        await signIn(email, password);
      } else if (mode === 'register') {
        await register(email, password);
      } else {
        const res = await api.resetPassword(email, recoveryCode, password);
        setNewRecoveryBanner(
          res.nextRecoveryCode
            ? `Password updated. New one-time recovery code: ${res.nextRecoveryCode}`
            : 'Password updated. Sign in with your new password.',
        );
        setPassword('');
        setRecoveryCode('');
        setMode('signin');
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Something went wrong');
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="min-h-screen flex items-center justify-center bg-[#FBFDF8] px-4 py-8 text-[#191D19]">
      <div className="w-full max-w-[440px] rounded-3xl bg-white p-8 border border-[#DDE5DB]/70 shadow-sm">
        <h1 className="text-3xl font-bold text-seed tracking-tight">HisabKora</h1>
        <p className="text-sm text-[#414942] mt-1">হিসাবকরা</p>
        <p className="text-xs text-[#414942] mt-1 mb-6">
          Keep the accounts. Synced from your device.
        </p>

        {newRecoveryBanner ? (
          <div className="mb-4 rounded-2xl border border-seed bg-seed-light p-4 text-xs text-[#00210F]">
            <p className="font-semibold">Save this recovery code offline:</p>
            <p className="mt-1 font-mono select-all">{newRecoveryBanner}</p>
          </div>
        ) : null}

        <form onSubmit={onSubmit} className="space-y-4">
          <div className="grid grid-cols-2 gap-2.5">
            <button
              type="button"
              onClick={() => {
                setMode('signin');
                setError(null);
              }}
              className={`py-2.5 rounded-xl text-sm font-semibold transition-colors ${
                mode === 'signin'
                  ? 'bg-seed text-white'
                  : 'bg-[#DDE5DB] text-[#191D19] hover:bg-[#d2dcd0]'
              }`}
            >
              Sign in
            </button>
            <button
              type="button"
              onClick={() => {
                setMode('register');
                setError(null);
              }}
              className={`py-2.5 rounded-xl text-sm font-semibold transition-colors ${
                mode === 'register'
                  ? 'bg-seed text-white'
                  : 'bg-[#DDE5DB] text-[#191D19] hover:bg-[#d2dcd0]'
              }`}
            >
              Register
            </button>
          </div>

          <label className="block rounded-xl border border-[#DDE5DB] bg-white px-3.5 py-2.5 focus-within:ring-2 focus-within:ring-seed">
            <span className="block text-[11px] font-medium text-[#414942]">Email</span>
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="mt-0.5 w-full text-sm text-[#191D19] bg-transparent focus:outline-none"
              placeholder="you@example.com"
            />
          </label>

          {mode === 'reset' ? (
            <label className="block rounded-xl border border-[#DDE5DB] bg-white px-3.5 py-2.5 focus-within:ring-2 focus-within:ring-seed">
              <span className="block text-[11px] font-medium text-[#414942]">Recovery code</span>
              <input
                type="text"
                required
                value={recoveryCode}
                onChange={(e) => setRecoveryCode(e.target.value)}
                className="mt-0.5 w-full font-mono text-sm text-[#191D19] bg-transparent focus:outline-none"
                placeholder="HKRC-XXXX-XXXX-XXXX-XXXX"
              />
            </label>
          ) : null}

          <label className="block rounded-xl border border-[#DDE5DB] bg-white px-3.5 py-2.5 focus-within:ring-2 focus-within:ring-seed">
            <span className="block text-[11px] font-medium text-[#414942]">
              {mode === 'reset' ? 'New password' : 'Password'}
            </span>
            <input
              type="password"
              required
              minLength={mode === 'signin' ? 1 : 8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="mt-0.5 w-full text-sm text-[#191D19] bg-transparent focus:outline-none"
              placeholder="••••••••••"
            />
          </label>

          {error ? <p className="text-xs font-medium text-expense">{error}</p> : null}

          <button
            type="submit"
            disabled={busy}
            className="w-full rounded-xl bg-seed py-3 text-sm font-semibold text-white hover:bg-seed-dark disabled:opacity-50"
          >
            {busy
              ? 'Please wait…'
              : mode === 'signin'
                ? 'Sign in'
                : mode === 'register'
                  ? 'Create account'
                  : 'Reset password'}
          </button>

          <div className="pt-1">
            <button
              type="button"
              onClick={() => {
                setMode(mode === 'reset' ? 'signin' : 'reset');
                setError(null);
              }}
              className="rounded-full bg-[#FBFDF8] border border-[#DDE5DB] px-3.5 py-1.5 text-xs font-semibold text-seed hover:bg-[#DDE5DB]/50"
            >
              {mode === 'reset' ? '← Back to Sign in' : 'Reset password with Recovery code'}
            </button>
          </div>
        </form>

        <p className="mt-5 text-xs text-[#414942]">
          Offline-first on Android. Your data stays yours.
        </p>
      </div>
    </main>
  );
}
