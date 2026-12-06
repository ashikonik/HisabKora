import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useAuth } from '../auth/AuthContext';
import { AccountSecurityModal } from '../components/AccountSecurityModal';
import { TransactionModal } from '../components/TransactionModal';
import { api } from '../lib/api';
import { buildTransactionsPdf } from '../lib/exportPdf';
import { buildTransactionsXlsx } from '../lib/exportXlsx';
import { balanceOf, formatMinor, formatSigned } from '../lib/money';
import {
  ACCOUNT_LABELS,
  ACCOUNT_TAGS,
  CATEGORY_LABELS,
  TRANSACTION_CATEGORIES,
  type AccountTag,
  type ApiTransaction,
  type CreateTransactionInput,
  type TransactionCategory,
  type TransactionSource,
  type UpdateTransactionInput,
} from '../types';

const CHART_PALETTE = [
  '#1F6F3F',
  '#2E7D32',
  '#0284C7',
  '#D97706',
  '#7C3AED',
  '#DB2777',
  '#0D9488',
  '#6B7280',
];

function triggerDownload(bytes: Uint8Array, filename: string, mimeType: string) {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const blob = new Blob([copy.buffer], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}

function monthKeyOf(iso: string): string {
  const d = new Date(iso);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function DashboardPage() {
  const { user, token, signOut, pendingRecoveryCode, dismissRecoveryCode } = useAuth();
  const queryClient = useQueryClient();
  const [showSecurityModal, setShowSecurityModal] = useState(false);

  const [search, setSearch] = useState('');
  const [selectedMonth, setSelectedMonth] = useState<string>('ALL');
  const [selectedCategory, setSelectedCategory] = useState<TransactionCategory | 'ALL'>('ALL');
  const [selectedAccount, setSelectedAccount] = useState<AccountTag | 'ALL'>('ALL');
  const [selectedSource, setSelectedSource] = useState<TransactionSource | 'ALL'>('ALL');

  const [modalTarget, setModalTarget] = useState<ApiTransaction | null | undefined>(undefined);
  const [mutationError, setMutationError] = useState<string | null>(null);
  const [deleteConfirmId, setDeleteConfirmId] = useState<string | null>(null);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const live = useQuery({
    queryKey: ['transactions', token],
    queryFn: () => {
      if (!token) throw new Error('unauthenticated');
      return api.transactions(token);
    },
    enabled: token !== null,
  });

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['transactions'] });

  const createMutation = useMutation({
    mutationFn: (input: CreateTransactionInput) => api.createTransaction(token!, input),
    onSuccess: () => {
      setMutationError(null);
      setModalTarget(undefined);
      void invalidate();
    },
    onError: (err) => setMutationError(err instanceof Error ? err.message : 'Failed to create'),
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, input }: { id: string; input: UpdateTransactionInput }) =>
      api.updateTransaction(token!, id, input),
    onSuccess: () => {
      setMutationError(null);
      setModalTarget(undefined);
      void invalidate();
    },
    onError: (err) => setMutationError(err instanceof Error ? err.message : 'Failed to update'),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.deleteTransaction(token!, id),
    onSuccess: () => {
      setDeleteConfirmId(null);
      void invalidate();
    },
  });

  const allTransactions = useMemo(
    () => (live.data?.transactions ?? []) as ApiTransaction[],
    [live.data],
  );

  const availableMonths = useMemo(() => {
    const months = new Set<string>();
    allTransactions.forEach((t) => months.add(monthKeyOf(t.occurredAt)));
    return Array.from(months).sort().reverse();
  }, [allTransactions]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return allTransactions.filter((tx) => {
      if (selectedMonth !== 'ALL' && monthKeyOf(tx.occurredAt) !== selectedMonth) return false;
      if (selectedCategory !== 'ALL' && tx.category !== selectedCategory) return false;
      if (selectedAccount !== 'ALL' && tx.accountTag !== selectedAccount) return false;
      if (selectedSource !== 'ALL' && tx.source !== selectedSource) return false;
      if (
        q.length > 0 &&
        !tx.merchant.toLowerCase().includes(q) &&
        !(tx.note?.toLowerCase().includes(q) ?? false)
      ) {
        return false;
      }
      return true;
    });
  }, [allTransactions, search, selectedMonth, selectedCategory, selectedAccount, selectedSource]);

  const netBalance = balanceOf(filtered);
  const incomeMinor = filtered
    .filter((t) => t.kind === 'INCOME')
    .reduce((sum, t) => sum + Math.abs(t.amountMinor), 0);
  const expenseMinor = filtered
    .filter((t) => t.kind === 'EXPENSE')
    .reduce((sum, t) => sum + Math.abs(t.amountMinor), 0);

  const categoryBreakdown = useMemo(() => {
    const totals = new Map<TransactionCategory, number>();
    for (const tx of filtered) {
      if (tx.kind !== 'EXPENSE') continue;
      totals.set(tx.category, (totals.get(tx.category) ?? 0) + Math.abs(tx.amountMinor) / 100);
    }
    return Array.from(totals.entries())
      .map(([category, amount]) => ({
        category,
        name: CATEGORY_LABELS[category] ?? category,
        amount: Number(amount.toFixed(2)),
      }))
      .sort((a, b) => b.amount - a.amount);
  }, [filtered]);

  const periodSlug = selectedMonth === 'ALL' ? 'all' : selectedMonth;
  const savingsRatePct =
    incomeMinor > 0 ? Math.round(((incomeMinor - expenseMinor) / incomeMinor) * 100) : null;

  return (
    <main className="min-h-screen bg-[#FBFDF8] text-[#191D19] pb-20 sm:pb-6">
      <header className="sticky top-0 z-30 bg-seed text-white px-4 sm:px-6 py-3.5 shadow-sm">
        <div className="max-w-5xl mx-auto flex items-center justify-between gap-3">
          <div className="min-w-0">
            <h1 className="text-lg sm:text-xl font-bold truncate">HisabKora · হিসাবকরা</h1>
            {user ? <p className="text-seed-light text-xs truncate">{user.email}</p> : null}
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => {
                setMutationError(null);
                setModalTarget(null);
              }}
              className="rounded-lg bg-white px-3 py-1.5 text-sm font-semibold text-seed-dark hover:bg-seed-light whitespace-nowrap"
            >
              + Add
            </button>

            {/* Desktop action rail */}
            <div className="hidden md:flex items-center gap-2">
              <button
                type="button"
                onClick={() =>
                  triggerDownload(
                    buildTransactionsPdf(filtered, 'HisabKora Monthly Report', selectedMonth),
                    `hisabkora-report-${periodSlug}.pdf`,
                    'application/pdf',
                  )
                }
                className="rounded-lg bg-seed-dark px-3 py-1.5 text-sm hover:bg-opacity-80"
              >
                Export PDF
              </button>
              <button
                type="button"
                onClick={() =>
                  triggerDownload(
                    buildTransactionsXlsx(filtered),
                    `hisabkora-transactions-${periodSlug}.xlsx`,
                    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
                  )
                }
                className="rounded-lg bg-seed-dark px-3 py-1.5 text-sm hover:bg-opacity-80"
              >
                Export Excel
              </button>
              <button
                type="button"
                onClick={() => setShowSecurityModal(true)}
                className="rounded-lg border border-white/30 px-3 py-1.5 text-sm hover:bg-white/10"
              >
                Security
              </button>
              <button
                type="button"
                onClick={signOut}
                className="rounded-lg border border-white/30 px-3 py-1.5 text-sm hover:bg-white/10"
              >
                Sign out
              </button>
            </div>

            {/* Mobile WebView overflow trigger */}
            <div className="relative md:hidden">
              <button
                type="button"
                aria-label="More actions"
                onClick={() => setMobileMenuOpen((v) => !v)}
                className="rounded-lg border border-white/30 px-2.5 py-1.5 text-xs font-medium hover:bg-white/10"
              >
                Menu ▾
              </button>
              {mobileMenuOpen ? (
                <div className="absolute right-0 mt-2 w-44 rounded-xl bg-white text-[#191D19] shadow-lg border border-[#DDE5DB] py-1 z-40">
                  <button
                    type="button"
                    onClick={() => {
                      setMobileMenuOpen(false);
                      triggerDownload(
                        buildTransactionsPdf(filtered, 'HisabKora Monthly Report', selectedMonth),
                        `hisabkora-report-${periodSlug}.pdf`,
                        'application/pdf',
                      );
                    }}
                    className="w-full text-left px-4 py-2 text-sm hover:bg-neutral-50"
                  >
                    Export PDF
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setMobileMenuOpen(false);
                      triggerDownload(
                        buildTransactionsXlsx(filtered),
                        `hisabkora-transactions-${periodSlug}.xlsx`,
                        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
                      );
                    }}
                    className="w-full text-left px-4 py-2 text-sm hover:bg-neutral-50"
                  >
                    Export Excel
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setMobileMenuOpen(false);
                      setShowSecurityModal(true);
                    }}
                    className="w-full text-left px-4 py-2 text-sm hover:bg-neutral-50"
                  >
                    Security
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setMobileMenuOpen(false);
                      signOut();
                    }}
                    className="w-full text-left px-4 py-2 text-sm text-expense hover:bg-neutral-50 border-t border-neutral-100"
                  >
                    Sign out
                  </button>
                </div>
              ) : null}
            </div>
          </div>
        </div>
      </header>

      <section className="max-w-5xl mx-auto p-4 sm:p-6 space-y-6">
        {pendingRecoveryCode ? (
          <div className="rounded-xl border border-seed bg-seed-light p-4 flex flex-wrap items-center justify-between gap-3">
            <div>
              <p className="text-sm font-semibold text-[#00210F]">
                Save your offline recovery code (shown once)
              </p>
              <p className="text-xs text-[#00210F]/80">
                Keep this somewhere safe. You will need it to reset your password offline.
              </p>
              <p className="mt-1 font-mono text-sm font-bold text-[#00210F] select-all">
                {pendingRecoveryCode}
              </p>
            </div>
            <button
              type="button"
              onClick={dismissRecoveryCode}
              className="rounded-lg bg-seed px-3 py-1.5 text-xs font-medium text-white hover:bg-seed-dark"
            >
              I saved it
            </button>
          </div>
        ) : null}
        {mutationError && modalTarget === undefined ? (
          <div className="rounded-xl border border-expense/30 bg-red-50 px-4 py-2.5 flex items-center justify-between text-xs text-expense">
            <span>{mutationError}</span>
            <button type="button" onClick={() => setMutationError(null)} className="font-semibold underline">
              Dismiss
            </button>
          </div>
        ) : null}
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3 sm:gap-4">
          <KpiCard label="Net Balance" value={formatMinor(netBalance)} accent="bg-seed-light text-[#00210F]" />
          <KpiCard label="Income ↗" value={`+${formatMinor(incomeMinor)}`} accent="bg-white border border-[#DDE5DB] text-income" />
          <KpiCard label="Expenses ↘" value={`−${formatMinor(expenseMinor)}`} accent="bg-white border border-[#DDE5DB] text-expense" />
          <KpiCard
            label="Transactions"
            value={String(filtered.length)}
            subtext={savingsRatePct !== null ? `Savings rate: ${savingsRatePct}%` : undefined}
            accent="bg-white border border-[#DDE5DB] text-neutral-900"
          />
        </div>

        <div className="bg-white rounded-2xl border border-[#DDE5DB] shadow-sm p-4 space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search merchant or note…"
              className="rounded-lg border border-neutral-300 px-3 py-2 text-sm"
            />
            <select
              value={selectedMonth}
              onChange={(e) => setSelectedMonth(e.target.value)}
              className="rounded-lg border border-neutral-300 px-3 py-2 text-sm bg-white"
            >
              <option value="ALL">All months</option>
              {availableMonths.map((m) => (
                <option key={m} value={m}>
                  {m}
                </option>
              ))}
            </select>
            <select
              value={selectedCategory}
              onChange={(e) => setSelectedCategory(e.target.value as TransactionCategory | 'ALL')}
              className="rounded-lg border border-neutral-300 px-3 py-2 text-sm bg-white"
            >
              <option value="ALL">All categories</option>
              {TRANSACTION_CATEGORIES.map((cat) => (
                <option key={cat} value={cat}>
                  {CATEGORY_LABELS[cat]}
                </option>
              ))}
            </select>
            <select
              value={selectedAccount}
              onChange={(e) => setSelectedAccount(e.target.value as AccountTag | 'ALL')}
              className="rounded-lg border border-neutral-300 px-3 py-2 text-sm bg-white"
            >
              <option value="ALL">All accounts</option>
              {ACCOUNT_TAGS.map((tag) => (
                <option key={tag} value={tag}>
                  {ACCOUNT_LABELS[tag]}
                </option>
              ))}
            </select>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {(['ALL', 'MANUAL', 'OCR', 'SMS'] as const).map((src) => (
              <button
                key={src}
                type="button"
                onClick={() => setSelectedSource(src)}
                className={`rounded-full px-3 py-1 text-xs font-medium ${
                  selectedSource === src
                    ? 'bg-seed text-white'
                    : 'bg-[#DDE5DB] text-[#191D19]'
                }`}
              >
                {src === 'ALL' ? 'All sources' : src}
              </button>
            ))}
          </div>
        </div>

        {filtered.length > 0 ? (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <BalanceChart transactions={filtered} />
            <CategoryChart
              data={categoryBreakdown}
              selectedCategory={selectedCategory}
              onSelectCategory={(cat) =>
                setSelectedCategory((prev) => (prev === cat ? 'ALL' : cat))
              }
            />
          </div>
        ) : null}

        <div className="bg-white rounded-2xl border border-[#DDE5DB] shadow-sm overflow-hidden">
          {live.isLoading ? (
            <p className="p-6 text-neutral-500">Loading transactions…</p>
          ) : filtered.length === 0 ? (
            <p className="p-6 text-neutral-500">
              No matching transactions. Click <strong>+ Add</strong> above or sync from the HisabKora app.
            </p>
          ) : (
            <>
              <div className="hidden md:block overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="bg-[#FBFDF8] text-neutral-600 border-b border-[#DDE5DB]">
                    <tr>
                      <th className="px-4 py-3 font-medium">Date</th>
                      <th className="px-4 py-3 font-medium">Merchant</th>
                      <th className="px-4 py-3 font-medium">Category</th>
                      <th className="px-4 py-3 font-medium">Account</th>
                      <th className="px-4 py-3 font-medium">Source</th>
                      <th className="px-4 py-3 font-medium text-right">Amount</th>
                      <th className="px-4 py-3 font-medium text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-neutral-100">
                    {filtered.map((t) => (
                      <tr key={t.id} className="hover:bg-[#FBFDF8]">
                        <td className="px-4 py-3 whitespace-nowrap text-neutral-500 tabular-nums">
                          {new Date(t.occurredAt).toLocaleDateString()}
                        </td>
                        <td className="px-4 py-3">
                          <p className="font-medium text-neutral-900">{t.merchant}</p>
                          {t.note ? <p className="text-xs text-neutral-500">{t.note}</p> : null}
                          {t.txnId ? (
                            <p className="text-[11px] font-mono text-neutral-400">TxnID: {t.txnId}</p>
                          ) : null}
                        </td>
                        <td className="px-4 py-3">
                          <select
                            aria-label={`Category for ${t.merchant}`}
                            value={t.category}
                            disabled={updateMutation.isPending}
                            onChange={(e) => {
                              const nextCat = e.target.value as TransactionCategory;
                              updateMutation.mutate({
                                id: t.id,
                                input: { category: nextCat, needsReview: false },
                              });
                            }}
                            className={`rounded-full px-2.5 py-1 text-xs font-medium border focus:outline-none focus:ring-2 focus:ring-seed ${
                              t.category === 'UNCATEGORISED'
                                ? 'bg-warning-light text-warning border-warning/30'
                                : 'bg-[#DDE5DB] text-[#191D19] border-transparent'
                            }`}
                          >
                            {TRANSACTION_CATEGORIES.map((cat) => (
                              <option key={cat} value={cat}>
                                {CATEGORY_LABELS[cat]}
                              </option>
                            ))}
                          </select>
                        </td>
                        <td className="px-4 py-3 text-neutral-600">
                          {ACCOUNT_LABELS[t.accountTag] ?? t.accountTag}
                        </td>
                        <td className="px-4 py-3">
                          <span className="inline-block rounded-md bg-neutral-100 px-2 py-0.5 text-[11px] font-medium text-neutral-600">
                            {t.source}
                          </span>
                        </td>
                        <td
                          className={`px-4 py-3 text-right font-semibold whitespace-nowrap tabular-nums ${
                            t.kind === 'INCOME' ? 'text-income' : 'text-expense'
                          }`}
                        >
                          {formatSigned(Math.abs(t.amountMinor), t.kind)}
                        </td>
                        <td className="px-4 py-3 text-right whitespace-nowrap space-x-2">
                          <button
                            type="button"
                            onClick={() => {
                              setMutationError(null);
                              setModalTarget(t);
                            }}
                            className="text-xs font-medium text-seed hover:underline"
                          >
                            Edit
                          </button>
                          <button
                            type="button"
                            onClick={() => setDeleteConfirmId(t.id)}
                            className="text-xs font-medium text-expense hover:underline"
                          >
                            Delete
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <div className="md:hidden divide-y divide-neutral-100">
                {filtered.map((t) => (
                  <article key={t.id} className="p-4 space-y-2.5">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="font-medium truncate">{t.merchant}</p>
                        <p className="text-xs text-neutral-500">
                          {new Date(t.occurredAt).toLocaleDateString()} ·{' '}
                          {ACCOUNT_LABELS[t.accountTag] ?? t.accountTag} · {t.source}
                        </p>
                        {t.note ? <p className="text-xs text-neutral-500 truncate mt-0.5">{t.note}</p> : null}
                      </div>
                      <p
                        className={`font-semibold whitespace-nowrap tabular-nums ${
                          t.kind === 'INCOME' ? 'text-income' : 'text-expense'
                        }`}
                      >
                        {formatSigned(Math.abs(t.amountMinor), t.kind)}
                      </p>
                    </div>
                    <div className="flex items-center justify-between gap-3 text-xs">
                      <select
                        aria-label={`Category for ${t.merchant}`}
                        value={t.category}
                        disabled={updateMutation.isPending}
                        onChange={(e) => {
                          const nextCat = e.target.value as TransactionCategory;
                          updateMutation.mutate({
                            id: t.id,
                            input: { category: nextCat, needsReview: false },
                          });
                        }}
                        className={`rounded-full px-2.5 py-1 text-xs font-medium border ${
                          t.category === 'UNCATEGORISED'
                            ? 'bg-warning-light text-warning border-warning/30'
                            : 'bg-[#DDE5DB] text-[#191D19] border-transparent'
                        }`}
                      >
                        {TRANSACTION_CATEGORIES.map((cat) => (
                          <option key={cat} value={cat}>
                            {CATEGORY_LABELS[cat]}
                          </option>
                        ))}
                      </select>
                      <div className="flex gap-4">
                        <button
                          type="button"
                          onClick={() => setModalTarget(t)}
                          className="font-medium text-seed"
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          onClick={() => setDeleteConfirmId(t.id)}
                          className="font-medium text-expense"
                        >
                          Delete
                        </button>
                      </div>
                    </div>
                  </article>
                ))}
              </div>
            </>
          )}
        </div>
      </section>

      {modalTarget !== undefined ? (
        <TransactionModal
          initial={modalTarget}
          busy={createMutation.isPending || updateMutation.isPending}
          error={mutationError}
          onClose={() => setModalTarget(undefined)}
          onCreate={async (input) => {
            await createMutation.mutateAsync(input);
          }}
          onUpdate={async (id, input) => {
            await updateMutation.mutateAsync({ id, input });
          }}
        />
      ) : null}

      {deleteConfirmId ? (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
          <div className="w-full max-w-sm rounded-2xl bg-white p-6 shadow-xl space-y-4">
            <h3 className="text-base font-semibold">Delete transaction?</h3>
            <p className="text-sm text-neutral-600">
              This removes the transaction from the dashboard and syncs the deletion to your phone.
            </p>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setDeleteConfirmId(null)}
                className="rounded-lg border border-neutral-300 px-3 py-1.5 text-sm"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={deleteMutation.isPending}
                onClick={() => deleteMutation.mutate(deleteConfirmId)}
                className="rounded-lg bg-expense px-3 py-1.5 text-sm text-white"
              >
                {deleteMutation.isPending ? 'Deleting…' : 'Delete'}
              </button>
            </div>
          </div>
        </div>
      ) : null}

      {showSecurityModal && token ? (
        <AccountSecurityModal token={token} onClose={() => setShowSecurityModal(false)} />
      ) : null}

      <button
        type="button"
        onClick={() => {
          setMutationError(null);
          setModalTarget(null);
        }}
        className="md:hidden fixed bottom-5 right-5 z-20 rounded-full bg-seed px-5 py-3 text-sm font-semibold text-white shadow-lg hover:bg-seed-dark"
      >
        + Add
      </button>
    </main>
  );
}

function KpiCard({
  label,
  value,
  subtext,
  accent,
}: {
  label: string;
  value: string;
  subtext?: string;
  accent: string;
}) {
  return (
    <div className={`rounded-2xl shadow-sm p-4 ${accent}`}>
      <p className="text-xs opacity-80">{label}</p>
      <p className="text-xl sm:text-2xl font-bold mt-1 tabular-nums">{value}</p>
      {subtext ? <p className="text-[11px] opacity-75 mt-0.5 tabular-nums">{subtext}</p> : null}
    </div>
  );
}

function BalanceChart({ transactions }: { transactions: ApiTransaction[] }) {
  function localDayKey(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  const today = new Date();
  const start = new Date(today);
  start.setDate(start.getDate() - 13);

  const buckets = new Map<string, number>();
  for (let i = 0; i < 14; i++) {
    const day = new Date(start);
    day.setDate(start.getDate() + i);
    buckets.set(localDayKey(day), 0);
  }

  for (const t of transactions) {
    const day = localDayKey(new Date(t.occurredAt));
    if (buckets.has(day)) {
      buckets.set(day, (buckets.get(day) ?? 0) + t.amountMinor / 100);
    }
  }

  const data = Array.from(buckets.entries()).map(([date, amount]) => ({ date, amount }));

  return (
    <div className="bg-white rounded-2xl border border-[#DDE5DB] shadow-sm p-5">
      <h2 className="font-semibold mb-3">Last 14 days (net)</h2>
      <div className="h-56">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={data}>
            <CartesianGrid strokeDasharray="3 3" stroke="#eee" />
            <XAxis dataKey="date" tickFormatter={(d: string) => d.slice(5)} />
            <YAxis tickFormatter={(v: number) => `${v.toFixed(0)}৳`} width={60} />
            <Tooltip formatter={(value: number) => formatMinor(Math.round(value * 100))} />
            <Bar dataKey="amount" fill="#1F6F3F" radius={[4, 4, 0, 0]} />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}

function CategoryChart({
  data,
  selectedCategory,
  onSelectCategory,
}: {
  data: { category: TransactionCategory; name: string; amount: number }[];
  selectedCategory: TransactionCategory | 'ALL';
  onSelectCategory: (cat: TransactionCategory) => void;
}) {
  return (
    <div className="bg-white rounded-2xl border border-[#DDE5DB] shadow-sm p-5">
      <h2 className="font-semibold mb-3">Expenses by category (tap slice to filter)</h2>
      {data.length === 0 ? (
        <p className="text-sm text-neutral-500">No expense entries in this view.</p>
      ) : (
        <div className="flex flex-col sm:flex-row items-center gap-4">
          <div className="h-52 w-full sm:w-52 flex-shrink-0">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={data}
                  dataKey="amount"
                  nameKey="name"
                  innerRadius={44}
                  outerRadius={76}
                  paddingAngle={2}
                  onClick={(entry: { category?: TransactionCategory }) => {
                    if (entry.category) onSelectCategory(entry.category);
                  }}
                >
                  {data.map((entry, idx) => (
                    <Cell
                      key={entry.category}
                      fill={CHART_PALETTE[idx % CHART_PALETTE.length]}
                      opacity={
                        selectedCategory === 'ALL' || selectedCategory === entry.category ? 1 : 0.35
                      }
                      className="cursor-pointer"
                    />
                  ))}
                </Pie>
                <Tooltip formatter={(value: number) => formatMinor(Math.round(value * 100))} />
              </PieChart>
            </ResponsiveContainer>
          </div>
          <div className="w-full space-y-1.5 text-xs">
            {data.slice(0, 6).map((entry, idx) => (
              <button
                key={entry.category}
                type="button"
                onClick={() => onSelectCategory(entry.category)}
                className={`w-full flex items-center justify-between rounded-lg px-2 py-1 hover:bg-[#FBFDF8] ${
                  selectedCategory === entry.category ? 'bg-seed-light/60 font-semibold' : ''
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <span
                    className="h-2.5 w-2.5 rounded-full flex-shrink-0"
                    style={{ backgroundColor: CHART_PALETTE[idx % CHART_PALETTE.length] }}
                  />
                  <span className="truncate">{entry.name}</span>
                </span>
                <span className="tabular-nums text-neutral-700">
                  {formatMinor(Math.round(entry.amount * 100))}
                </span>
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
