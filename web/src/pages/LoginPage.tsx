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
    <main className="min-h-screen flex items-center justify-center bg-neutral-50 px-4">
      <div className="w-full max-w-sm">
        <h1 className="text-3xl font-bold text-seed-dark mb-1">HisabKora</h1>
        <p className="text-neutral-500 mb-6">Keep the accounts.</p>

        {newRecoveryBanner ? (
          <div className="mb-4 rounded-xl border border-seed bg-seed-light p-4 text-xs text-[#00210F]">
            <p className="font-semibold">Save this recovery code offline:</p>
            <p className="mt-1 font-mono select-all">{newRecoveryBanner}</p>
          </div>
        ) : null}

        <form onSubmit={onSubmit} className="space-y-4 bg-white p-6 rounded-xl shadow-sm">
          <div className="flex gap-1.5 mb-2">
            {(['signin', 'register', 'reset'] as const).map((tab) => (
              <button
                key={tab}
                type="button"
                onClick={() => {
                  setMode(tab);
                  setError(null);
                }}
                className={`flex-1 py-1.5 rounded text-xs font-medium ${
                  mode === tab ? 'bg-seed text-white' : 'bg-neutral-100 text-neutral-600'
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
            className="w-full rounded bg-seed py-2 font-medium text-white hover:bg-seed-dark disabled:opacity-50"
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
      </div>
    </main>
  );
}
