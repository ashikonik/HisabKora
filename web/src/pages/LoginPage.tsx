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
      <div className="w-full max-w-sm">
        <div className="flex items-center gap-3 mb-2">
          <div className="h-10 w-10 rounded-xl bg-seed text-white flex items-center justify-center font-bold tracking-tight shadow-sm">
            HK
          </div>
          <div>
            <h1 className="text-2xl font-bold text-seed-dark leading-tight">
              HisabKora <span className="font-normal text-base text-neutral-500">· হিসাবকরা</span>
            </h1>
            <p className="text-xs text-neutral-500">Keep the accounts.</p>
          </div>
        </div>
        <div className="mb-4" />

        {newRecoveryBanner ? (
          <div className="mb-4 rounded-xl border border-seed bg-seed-light p-4 text-xs text-[#00210F]">
            <p className="font-semibold">Save this recovery code offline:</p>
            <p className="mt-1 font-mono select-all">{newRecoveryBanner}</p>
          </div>
        ) : null}

        <form onSubmit={onSubmit} className="space-y-4 bg-white p-6 rounded-2xl border border-[#DDE5DB] shadow-sm">
          <div className="grid grid-cols-3 gap-1.5 rounded-xl bg-[#FBFDF8] border border-[#DDE5DB] p-1">
            {(['signin', 'register', 'reset'] as const).map((tab) => (
              <button
                key={tab}
                type="button"
                onClick={() => {
                  setMode(tab);
                  setError(null);
                }}
                className={`py-1.5 rounded-lg text-xs font-medium transition-colors ${
                  mode === tab ? 'bg-seed text-white shadow-sm' : 'text-neutral-600 hover:text-neutral-900'
                }`}
              >
                {tab === 'signin' ? 'Sign in' : tab === 'register' ? 'Register' : 'Reset'}
              </button>
            ))}
          </div>

          <label className="block">
            <span className="text-sm font-medium text-neutral-700">Email</span>
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="mt-1 w-full rounded border border-neutral-300 px-3 py-2 focus:outline-none focus:ring-2 focus:ring-seed"
              placeholder="you@example.com"
            />
          </label>

          {mode === 'reset' ? (
            <label className="block">
              <span className="text-sm font-medium text-neutral-700">Recovery code</span>
              <input
                type="text"
                required
                value={recoveryCode}
                onChange={(e) => setRecoveryCode(e.target.value)}
                className="mt-1 w-full rounded border border-neutral-300 px-3 py-2 font-mono text-sm focus:outline-none focus:ring-2 focus:ring-seed"
                placeholder="HKRC-XXXX-XXXX-XXXX-XXXX"
              />
            </label>
          ) : null}

          <label className="block">
            <span className="text-sm font-medium text-neutral-700">
              {mode === 'reset' ? 'New password' : 'Password'}
            </span>
            <input
              type="password"
              required
              minLength={mode === 'signin' ? 1 : 8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="mt-1 w-full rounded border border-neutral-300 px-3 py-2 focus:outline-none focus:ring-2 focus:ring-seed"
              placeholder="••••••••"
            />
          </label>

          {error ? <p className="text-sm text-expense">{error}</p> : null}

          <button
            type="submit"
            disabled={busy}
            className="w-full rounded-xl bg-seed py-2.5 text-sm font-semibold text-white hover:bg-seed-dark disabled:opacity-50"
          >
            {busy
              ? 'Please wait…'
              : mode === 'signin'
                ? 'Sign in'
                : mode === 'register'
                  ? 'Create account'
                  : 'Reset password'}
          </button>
        </form>
        <p className="mt-4 text-center text-xs text-neutral-500">
          Self-hosted ledger · Offline recovery codes · Zero third-party tracking
        </p>
      </div>
    </main>
  );
}
