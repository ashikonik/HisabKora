import { useState, type FormEvent } from 'react';
import { parseDecimalToMinor } from '../lib/money';
import {
  ACCOUNT_LABELS,
  ACCOUNT_TAGS,
  CATEGORY_LABELS,
  TRANSACTION_CATEGORIES,
  type AccountTag,
  type ApiTransaction,
  type CreateTransactionInput,
  type TransactionCategory,
  type TransactionKind,
  type UpdateTransactionInput,
} from '../types';

interface TransactionModalProps {
  initial?: ApiTransaction | null;
  busy: boolean;
  error: string | null;
  onClose: () => void;
  onCreate: (input: CreateTransactionInput) => Promise<void>;
  onUpdate: (id: string, input: UpdateTransactionInput) => Promise<void>;
}

function toLocalDateTimeInput(iso?: string): string {
  const d = iso ? new Date(iso) : new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  return `${y}-${m}-${day}T${hh}:${mm}`;
}

export function TransactionModal({
  initial,
  busy,
  error,
  onClose,
  onCreate,
  onUpdate,
}: TransactionModalProps) {
  const isEdit = Boolean(initial);
  const [kind, setKind] = useState<TransactionKind>(initial?.kind ?? 'EXPENSE');
  const [amountText, setAmountText] = useState(
    initial ? (Math.abs(initial.amountMinor) / 100).toFixed(2) : '',
  );
  const [merchant, setMerchant] = useState(initial?.merchant ?? '');
  const [category, setCategory] = useState<TransactionCategory>(
    initial?.category ?? 'UNCATEGORISED',
  );
  const [categoryTouched, setCategoryTouched] = useState(Boolean(initial));
  const [accountTag, setAccountTag] = useState<AccountTag>(initial?.accountTag ?? 'CASH');
  const [occurredLocal, setOccurredLocal] = useState(() =>
    toLocalDateTimeInput(initial?.occurredAt),
  );
  const [note, setNote] = useState(initial?.note ?? '');
  const [rememberCategory, setRememberCategory] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setLocalError(null);
    const amountMinor = parseDecimalToMinor(amountText);
    if (amountMinor === null) {
      setLocalError('Amount must be at least ৳0.01.');
      return;
    }
    if (!merchant.trim()) {
      setLocalError('Merchant is required.');
      return;
    }
    const parsedOccurred = new Date(occurredLocal);
    if (Number.isNaN(parsedOccurred.getTime())) {
      setLocalError('Please enter a valid date and time.');
      return;
    }

    const occurredAt = parsedOccurred.toISOString();

    if (initial) {
      await onUpdate(initial.id, {
        kind,
        amountMinor,
        merchant: merchant.trim(),
        category,
        accountTag,
        note: note.trim() || null,
        occurredAt,
        needsReview: false,
        rememberCategory,
      });
    } else {
      await onCreate({
        kind,
        amountMinor,
        merchant: merchant.trim(),
        ...(categoryTouched ? { category } : {}),
        accountTag,
        note: note.trim() || null,
        occurredAt,
        rememberCategory,
      });
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4"
      role="dialog"
      aria-modal="true"
    >
      <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between mb-4">
          <h2 className="text-lg font-semibold text-neutral-900">
            {isEdit ? 'Edit transaction' : 'Add transaction'}
          </h2>
          <button
            type="button"
            onClick={onClose}
            className="text-sm text-neutral-500 hover:text-neutral-800"
          >
            Close
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-3">
          <div className="flex gap-2">
            {(['EXPENSE', 'INCOME'] as const).map((k) => (
              <button
                key={k}
                type="button"
                onClick={() => setKind(k)}
                className={`flex-1 rounded-lg py-1.5 text-sm font-medium ${
                  kind === k
                    ? 'bg-seed text-white'
                    : 'bg-neutral-100 text-neutral-700 hover:bg-neutral-200'
                }`}
              >
                {k === 'INCOME' ? 'Income' : 'Expense'}
              </button>
            ))}
          </div>

          <div className="grid grid-cols-2 gap-3">
            <label className="block">
              <span className="text-xs font-medium text-neutral-600">Amount (BDT)</span>
              <input
                type="number"
                step="0.01"
                min="0.01"
                required
                value={amountText}
                onChange={(e) => setAmountText(e.target.value)}
                className="mt-1 w-full rounded-lg border border-neutral-300 px-3 py-2 text-sm"
                placeholder="0.00"
              />
            </label>

            <label className="block">
              <span className="text-xs font-medium text-neutral-600">Account</span>
              <select
                value={accountTag}
                onChange={(e) => setAccountTag(e.target.value as AccountTag)}
                className="mt-1 w-full rounded-lg border border-neutral-300 px-3 py-2 text-sm bg-white"
              >
                {ACCOUNT_TAGS.map((tag) => (
                  <option key={tag} value={tag}>
                    {ACCOUNT_LABELS[tag]}
                  </option>
                ))}
              </select>
            </label>
          </div>

          <label className="block">
            <span className="text-xs font-medium text-neutral-600">Merchant / Source</span>
            <input
              type="text"
              required
              maxLength={120}
              value={merchant}
              onChange={(e) => setMerchant(e.target.value)}
              className="mt-1 w-full rounded-lg border border-neutral-300 px-3 py-2 text-sm"
              placeholder="e.g. Shwapno, DESCO, Salary"
            />
          </label>

          <div className="grid grid-cols-2 gap-3">
            <label className="block">
              <span className="text-xs font-medium text-neutral-600">Category</span>
              <select
                value={category}
                onChange={(e) => {
                  setCategory(e.target.value as TransactionCategory);
                  setCategoryTouched(true);
                }}
                className="mt-1 w-full rounded-lg border border-neutral-300 px-3 py-2 text-sm bg-white"
              >
                {TRANSACTION_CATEGORIES.map((cat) => (
                  <option key={cat} value={cat}>
                    {CATEGORY_LABELS[cat]}
                  </option>
                ))}
              </select>
            </label>

            <label className="block">
              <span className="text-xs font-medium text-neutral-600">Date & Time</span>
              <input
                type="datetime-local"
                required
                value={occurredLocal}
                onChange={(e) => setOccurredLocal(e.target.value)}
                className="mt-1 w-full rounded-lg border border-neutral-300 px-2.5 py-2 text-sm"
              />
            </label>
          </div>

          {category !== 'UNCATEGORISED' ? (
            <label className="flex items-center gap-2 text-xs text-neutral-700">
              <input
                type="checkbox"
                checked={rememberCategory}
                onChange={(e) => setRememberCategory(e.target.checked)}
              />
              <span>Remember {CATEGORY_LABELS[category]} for this merchant</span>
            </label>
          ) : null}

          <label className="block">
            <span className="text-xs font-medium text-neutral-600">Note (optional)</span>
            <textarea
              rows={2}
              maxLength={500}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              className="mt-1 w-full rounded-lg border border-neutral-300 px-3 py-2 text-sm"
            />
          </label>

          {localError || error ? (
            <p className="text-sm text-expense">{localError ?? error}</p>
          ) : null}

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-neutral-300 px-4 py-2 text-sm font-medium text-neutral-700 hover:bg-neutral-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={busy}
              className="rounded-lg bg-seed px-4 py-2 text-sm font-medium text-white hover:bg-seed-dark disabled:opacity-50"
            >
              {busy ? 'Saving…' : isEdit ? 'Save changes' : 'Add transaction'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
