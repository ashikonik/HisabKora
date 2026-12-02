import { useState, type FormEvent } from 'react';
import { api } from '../lib/api';

interface AccountSecurityModalProps {
  token: string;
  onClose: () => void;
}

export function AccountSecurityModal({ token, onClose }: AccountSecurityModalProps) {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [freshRecoveryCode, setFreshRecoveryCode] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onChangePassword(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setStatusMessage(null);
    try {
      await api.changePassword(token, currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setStatusMessage('Password updated successfully.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to change password');
    } finally {
      setBusy(false);
    }
  }

  async function onRegenerateRecovery() {
    setBusy(true);
    setError(null);
    setStatusMessage(null);
    try {
      const res = await api.regenerateRecovery(token);
      setFreshRecoveryCode(res.recoveryCode);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to regenerate code');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl space-y-5">
        <div className="flex items-center justify-between">
          <h3 className="text-lg font-semibold">Account Security &amp; Offline Recovery</h3>
          <button
            type="button"
            onClick={onClose}
            className="text-sm text-neutral-500 hover:text-neutral-900"
          >
            Close
          </button>
        </div>

        <div className="rounded-xl bg-[#FBFDF8] border border-seed-light p-4 space-y-2">
          <p className="text-sm font-medium text-seed-dark">Offline Recovery Code</p>
          <p className="text-xs text-neutral-600">
            HisabKora never uses cloud email/OTP providers. Save a recovery code offline to reset a
            forgotten password. Regenerating invalidates any previous code.
          </p>
          {freshRecoveryCode ? (
            <div className="rounded-lg bg-seed-light px-3 py-2 font-mono text-sm font-bold text-[#00210F] select-all">
              {freshRecoveryCode}
            </div>
          ) : null}
          <button
            type="button"
            disabled={busy}
            onClick={onRegenerateRecovery}
            className="rounded-lg border border-seed px-3 py-1.5 text-xs font-medium text-seed-dark hover:bg-seed-light disabled:opacity-50"
          >
            Generate new recovery code
          </button>
        </div>

        <form onSubmit={onChangePassword} className="space-y-3 border-t pt-4">
          <p className="text-sm font-medium">Change Password</p>
          <label className="block">
            <span className="text-xs text-neutral-600">Current password</span>
            <input
              type="password"
              required
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              className="mt-1 w-full rounded border border-neutral-300 px-3 py-2 text-sm"
            />
          </label>
          <label className="block">
            <span className="text-xs text-neutral-600">New password (min 8 chars)</span>
            <input
              type="password"
              required
              minLength={8}
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              className="mt-1 w-full rounded border border-neutral-300 px-3 py-2 text-sm"
            />
          </label>

          {error ? <p className="text-xs text-expense">{error}</p> : null}
          {statusMessage ? <p className="text-xs text-income">{statusMessage}</p> : null}

          <div className="flex justify-end gap-2">
            <button
              type="submit"
              disabled={busy}
              className="rounded-lg bg-seed px-4 py-2 text-sm font-medium text-white hover:bg-seed-dark disabled:opacity-50"
            >
              {busy ? 'Saving…' : 'Update password'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
