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
import { buildDailySpendBuckets, computeAccountsSummary } from '../lib/accounts';
import { api } from '../lib/api';
import { buildTransactionsPdf } from '../lib/exportPdf';
import { buildTransactionsXlsx } from '../lib/exportXlsx';
import { formatMinor, formatSigned } from '../lib/money';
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
  '#0F4A24',
  '#1F6F3F',
  '#2E8B57',
  '#52B788',
  '#95D5B2',
  '#B7E4C7',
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
  if (Number.isNaN(d.getTime())) return 'invalid';
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

function formatMonthHeading(key: string): string {
  if (key === 'ALL') return 'All months';
  const [y, m] = key.split('-').map(Number);
  if (!y || !m) return key;
  return new Date(y, m - 1, 1).toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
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
      setMutationError(null);
      setDeleteConfirmId(null);
      void invalidate();
    },
    onError: (err) => {
      setDeleteConfirmId(null);
      setMutationError(err instanceof Error ? err.message : 'Failed to delete');
    },
  });

  const allTransactions = useMemo(
    () => (live.data?.transactions ?? []) as ApiTransaction[],
    [live.data],
  );

  const availableMonths = useMemo(() => {
    const months = new Set<string>();
    allTransactions.forEach((t) => {
      const k = monthKeyOf(t.occurredAt);
      if (k !== 'invalid') months.add(k);
    });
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

  const accountsSummary = useMemo(
    () => computeAccountsSummary(allTransactions),
    [allTransactions],
  );

  const incomeMinor = filtered
    .filter((t) => t.kind === 'INCOME')
    .reduce((sum, t) => sum + Math.max(0, Math.abs(t.amountMinor) - Math.max(0, t.feeMinor ?? 0)), 0);
  const expenseMinor = filtered
    .filter((t) => t.kind === 'EXPENSE')
    .reduce((sum, t) => sum + Math.abs(t.amountMinor) + Math.max(0, t.feeMinor ?? 0), 0);

  const hasPeriodOrSearchFilter =
    selectedMonth !== 'ALL' ||
    selectedCategory !== 'ALL' ||
    selectedSource !== 'ALL' ||
    search.trim().length > 0;
  const netBalance = hasPeriodOrSearchFilter
    ? incomeMinor - expenseMinor
    : selectedAccount !== 'ALL'
      ? (accountsSummary.accounts.find((a) => a.accountTag === selectedAccount)?.balanceMinor ??
        incomeMinor - expenseMinor)
      : accountsSummary.combinedBalanceMinor;

  const categoryBreakdown = useMemo(() => {
    const totalsMinor = new Map<TransactionCategory, number>();
    let totalSpentMinor = 0;
    for (const tx of filtered) {
      if (tx.kind !== 'EXPENSE') continue;
      const amtMinor = Math.abs(tx.amountMinor);
      totalSpentMinor += amtMinor;
      totalsMinor.set(tx.category, (totalsMinor.get(tx.category) ?? 0) + amtMinor);
    }
    return {
      totalSpent: totalSpentMinor / 100,
      items: Array.from(totalsMinor.entries())
        .map(([category, amountMinor]) => ({
          category,
          name: CATEGORY_LABELS[category] ?? category,
          amount: Number((amountMinor / 100).toFixed(2)),
          pct: totalSpentMinor > 0 ? Math.round((amountMinor / totalSpentMinor) * 100) : 0,
        }))
        .sort((a, b) => b.amount - a.amount),
    };
  }, [filtered]);

  const periodSlug = selectedMonth === 'ALL' ? 'all' : selectedMonth;
  const savingsRatePct =
    incomeMinor > 0 ? Math.round(((incomeMinor - expenseMinor) / incomeMinor) * 100) : null;
  const expenseSharePct =
    incomeMinor > 0 ? Math.round((expenseMinor / incomeMinor) * 100) : null;

  return (
    <main className="min-h-screen bg-[#FBFDF8] text-[#191D19] pb-24 md:pb-10">
      {/* Top Emerald Navigation Bar matching W2 & W4 */}
      <header className="sticky top-0 z-30 bg-seed text-white px-4 sm:px-6 py-3 shadow-sm">
        <div className="max-w-6xl mx-auto flex items-center justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            <h1 className="text-xl font-bold tracking-tight">HisabKora</h1>
            <span className="hidden sm:inline-flex items-center rounded-full bg-seed-dark px-3 py-1 text-xs font-medium text-seed-light">
              ✓ {live.isFetching ? 'Syncing…' : 'Synced'}
            </span>
          </div>

          {/* Desktop Action Cluster */}
          <div className="hidden md:flex items-center gap-3">
            <button
              type="button"
              onClick={() => {
                setMutationError(null);
                setModalTarget(null);
              }}
              className="rounded-xl bg-[#DDE5DB] px-5 py-2 text-xs font-semibold text-[#191D19] hover:bg-white transition-colors"
            >
              + Add Transaction
            </button>
            <button
              type="button"
              onClick={() =>
                triggerDownload(
                  buildTransactionsPdf(
                    filtered,
                    'HisabKora Monthly Report',
                    formatMonthHeading(selectedMonth),
                  ),
                  `hisabkora-report-${periodSlug}.pdf`,
                  'application/pdf',
                )
              }
              className="text-xs font-medium text-white/95 hover:text-seed-light px-1.5 py-1"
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
              className="text-xs font-medium text-white/95 hover:text-seed-light px-1.5 py-1"
            >
              Excel (.xlsx)
            </button>
            <button
              type="button"
              onClick={() => setShowSecurityModal(true)}
              className="text-xs font-medium text-white/95 hover:text-seed-light truncate max-w-[160px] px-1.5 py-1"
              title="Security & Offline Recovery"
            >
              {user?.email ?? 'Security'}
            </button>
            <button
              type="button"
              onClick={signOut}
              className="rounded-full bg-seed-dark px-3.5 py-1.5 text-xs font-medium text-white hover:bg-black/20"
            >
              Sign out
            </button>
          </div>

          {/* Mobile Circular Overflow Menu matching W4 */}
          <div className="relative md:hidden">
            <button
              type="button"
              aria-label="More actions"
              onClick={() => setMobileMenuOpen((v) => !v)}
              className="h-9 w-9 rounded-full bg-seed-dark text-white flex items-center justify-center text-base font-bold"
            >
              ⋮
            </button>
            {mobileMenuOpen ? (
              <div className="absolute right-0 mt-2 w-48 rounded-2xl bg-white text-[#191D19] shadow-lg border border-[#DDE5DB] py-1.5 z-40">
                <button
                  type="button"
                  onClick={() => {
                    setMobileMenuOpen(false);
                    triggerDownload(
                      buildTransactionsPdf(
                        filtered,
                        'HisabKora Monthly Report',
                        formatMonthHeading(selectedMonth),
                      ),
                      `hisabkora-report-${periodSlug}.pdf`,
                      'application/pdf',
                    );
                  }}
                  className="w-full text-left px-4 py-2 text-sm hover:bg-[#FBFDF8]"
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
                  className="w-full text-left px-4 py-2 text-sm hover:bg-[#FBFDF8]"
                >
                  Excel (.xlsx)
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setMobileMenuOpen(false);
                    setShowSecurityModal(true);
                  }}
                  className="w-full text-left px-4 py-2 text-sm hover:bg-[#FBFDF8]"
                >
                  Security &amp; Recovery
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setMobileMenuOpen(false);
                    signOut();
                  }}
                  className="w-full text-left px-4 py-2 text-sm text-expense border-t border-neutral-100 hover:bg-[#FBFDF8]"
                >
                  Sign out
                </button>
              </div>
            ) : null}
          </div>
        </div>
      </header>

      <section className="max-w-6xl mx-auto px-4 sm:px-6 pt-5 space-y-5">
        {/* Hero Headline matching W2 & W4 */}
        <div>
          <h2 className="text-2xl sm:text-[28px] font-bold tracking-tight text-[#191D19]">
            Your money, in focus.
          </h2>
          <p className="text-xs sm:text-sm text-[#414942] mt-1">
            {formatMonthHeading(selectedMonth)} · A clear view across all your wallets.
          </p>
        </div>

        {/* Mobile sync status pill matching W4 */}
        <div className="sm:hidden">
          <span className="inline-flex items-center rounded-full bg-[#DDE5DB] px-3 py-1 text-xs font-semibold text-seed">
            ✓ {live.isFetching ? 'Syncing…' : 'Synced'}
          </span>
        </div>

        {pendingRecoveryCode ? (
          <div className="rounded-2xl border border-seed bg-seed-light p-4 flex flex-wrap items-center justify-between gap-3">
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
              className="rounded-xl bg-seed px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-seed-dark"
            >
              I saved it
            </button>
          </div>
        ) : null}

        {live.isError ? (
          <div className="rounded-xl border border-expense/30 bg-red-50 px-4 py-2.5 flex items-center justify-between text-xs text-expense">
            <span>
              {live.error instanceof Error
                ? live.error.message
                : 'Could not load transactions from server.'}
            </span>
            <button type="button" onClick={() => void live.refetch()} className="font-semibold underline">
              Retry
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

        {/* 4 KPI Cards matching W2 & W4 */}
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5">
          <KpiCard
            label={hasPeriodOrSearchFilter ? 'Period Net' : 'Net Balance'}
            value={formatMinor(netBalance)}
            subtext={
              hasPeriodOrSearchFilter
                ? 'Filtered income − expense'
                : selectedAccount !== 'ALL'
                  ? `${ACCOUNT_LABELS[selectedAccount]} balance`
                  : 'Across your wallets'
            }
            accent="bg-seed-light text-[#00210F]"
          />
          <KpiCard
            label="Period Income"
            value={`+ ${formatMinor(incomeMinor)}`}
            subtext="Salary & other earnings"
            accent="bg-white border border-[#DDE5DB]/70 text-income"
          />
          <KpiCard
            label="Period Expense"
            value={`− ${formatMinor(expenseMinor)}`}
            subtext={
              expenseSharePct !== null ? `${expenseSharePct}% of period income` : 'Recorded spending'
            }
            accent="bg-white border border-[#DDE5DB]/70 text-expense"
          />
          <KpiCard
            label="Transactions"
            value={
              savingsRatePct !== null
                ? `${filtered.length} txns · ${savingsRatePct >= 0 ? '+' : ''}${savingsRatePct}% net`
                : `${filtered.length} txns`
            }
            subtext={
              savingsRatePct !== null && savingsRatePct >= 20
                ? 'A healthy savings rate'
                : 'Ledger activity'
            }
            accent="bg-white border border-[#DDE5DB]/70 text-[#191D19]"
          />
        </div>

        {/* Single-Row Capsule Filter Bar matching W2 */}
        <div className="flex flex-wrap items-center gap-2.5">
          <select
            aria-label="Filter by month"
            value={selectedMonth}
            onChange={(e) => setSelectedMonth(e.target.value)}
            className="rounded-full bg-[#DDE5DB] px-3.5 py-2 text-xs font-semibold text-seed focus:outline-none focus:ring-2 focus:ring-seed"
          >
            <option value="ALL">All months</option>
            {availableMonths.map((m) => (
              <option key={m} value={m}>
                {formatMonthHeading(m)}
              </option>
            ))}
          </select>

          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search merchant or note"
            className="flex-1 min-w-[200px] rounded-xl bg-[#DDE5DB]/75 px-4 py-2 text-xs sm:text-sm text-[#191D19] placeholder:text-[#414942] focus:outline-none focus:ring-2 focus:ring-seed"
          />

          <select
            aria-label="Filter by category"
            value={selectedCategory}
            onChange={(e) => setSelectedCategory(e.target.value as TransactionCategory | 'ALL')}
            className="rounded-full bg-white border border-[#DDE5DB] px-3.5 py-2 text-xs font-medium text-[#191D19] focus:outline-none focus:ring-2 focus:ring-seed"
          >
            <option value="ALL">All categories</option>
            {TRANSACTION_CATEGORIES.map((cat) => (
              <option key={cat} value={cat}>
                {CATEGORY_LABELS[cat]}
              </option>
            ))}
          </select>

          <select
            aria-label="Filter by account"
            value={selectedAccount}
            onChange={(e) => setSelectedAccount(e.target.value as AccountTag | 'ALL')}
            className="rounded-full bg-white border border-[#DDE5DB] px-3.5 py-2 text-xs font-medium text-[#191D19] focus:outline-none focus:ring-2 focus:ring-seed"
          >
            <option value="ALL">All accounts</option>
            {ACCOUNT_TAGS.map((tag) => (
              <option key={tag} value={tag}>
                {ACCOUNT_LABELS[tag]}
              </option>
            ))}
          </select>

          <div className="flex items-center gap-1.5 overflow-x-auto">
            {(['ALL', 'SMS', 'OCR', 'MANUAL'] as const).map((src) => (
              <button
                key={src}
                type="button"
                onClick={() => setSelectedSource(src)}
                className={`rounded-full px-3 py-1.5 text-xs font-semibold transition-colors whitespace-nowrap ${
                  selectedSource === src
                    ? 'bg-seed-light text-[#00210F]'
                    : 'bg-[#DDE5DB] text-[#191D19] hover:bg-[#d2dcd0]'
                }`}
              >
                {src === 'ALL' ? 'All' : src === 'MANUAL' ? 'Manual' : src}
              </button>
            ))}
          </div>
        </div>

        {/* Wallets Balance Strip aligned with Android AccountsScreen */}
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2.5">
          {accountsSummary.accounts.map((acc) => {
            const active = selectedAccount === acc.accountTag;
            return (
              <button
                key={acc.accountTag}
                type="button"
                onClick={() =>
                  setSelectedAccount((prev) => (prev === acc.accountTag ? 'ALL' : acc.accountTag))
                }
                className={`text-left rounded-xl p-3 border transition-colors ${
                  active
                    ? 'bg-seed-light border-seed text-[#00210F]'
                    : 'bg-white border-[#DDE5DB]/70 hover:border-seed/50 text-[#191D19]'
                }`}
              >
                <p className="text-[11px] font-semibold uppercase tracking-wide text-[#414942]">
                  {ACCOUNT_LABELS[acc.accountTag] ?? acc.accountTag}
                </p>
                <p className="mt-1 text-sm font-bold tabular-nums">{formatMinor(acc.balanceMinor)}</p>
                <p className="mt-0.5 text-[10px] text-[#414942] truncate">{acc.sourceLabel}</p>
              </button>
            );
          })}
        </div>

        {/* Charts Row matching W2 */}
        {filtered.length > 0 ? (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <BalanceChart
              transactions={filtered}
              selectedMonth={selectedMonth}
              periodLabel={formatMonthHeading(selectedMonth)}
            />
            <CategoryChart
              breakdown={categoryBreakdown}
              selectedCategory={selectedCategory}
              onSelectCategory={(cat) =>
                setSelectedCategory((prev) => (prev === cat ? 'ALL' : cat))
              }
              onClearCategory={() => setSelectedCategory('ALL')}
            />
          </div>
        ) : null}

        {/* Transactions Table / Cards Card */}
        <div className="bg-white rounded-2xl border border-[#DDE5DB]/70 overflow-hidden">
          <div className="px-5 py-4 border-b border-[#F0F4EE] flex items-center justify-between">
            <h3 className="text-base font-bold text-[#191D19]">Transactions</h3>
            <span className="text-xs font-medium text-[#414942]">
              {filtered.length} entries
            </span>
          </div>

          {live.isLoading ? (
            <p className="p-6 text-sm text-[#414942]">Loading transactions…</p>
          ) : filtered.length === 0 ? (
            <p className="p-6 text-sm text-[#414942]">
              No matching transactions. Click <strong>+ Add Transaction</strong> above or sync from
              the HisabKora app.
            </p>
          ) : (
            <>
              <div className="hidden md:block overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="text-xs text-[#414942] border-b border-[#F0F4EE]">
                    <tr>
                      <th className="px-5 py-3 font-medium">Date</th>
                      <th className="px-4 py-3 font-medium">Merchant &amp; Note</th>
                      <th className="px-4 py-3 font-medium">Category</th>
                      <th className="px-4 py-3 font-medium">Account</th>
                      <th className="px-4 py-3 font-medium">Source</th>
                      <th className="px-4 py-3 font-medium text-right">Amount</th>
                      <th className="px-5 py-3 font-medium text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#F0F4EE]">
                    {filtered.map((t) => (
                      <tr key={t.id} className="hover:bg-[#FBFDF8]">
                        <td className="px-5 py-3.5 whitespace-nowrap text-xs text-[#414942] tabular-nums">
                          {new Date(t.occurredAt).toLocaleDateString('en-GB')}
                        </td>
                        <td className="px-4 py-3.5">
                          <p className="font-semibold text-[#191D19]">{t.merchant}</p>
                          {t.note ? <p className="text-xs text-[#414942]">{t.note}</p> : null}
                          {t.txnId ? (
                            <p className="text-[11px] font-mono text-[#414942]/70">
                              TxnID: {t.txnId}
                            </p>
                          ) : null}
                        </td>
                        <td className="px-4 py-3.5">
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
                            className={`rounded-full px-3 py-1 text-xs font-semibold focus:outline-none focus:ring-2 focus:ring-seed ${
                              t.category === 'UNCATEGORISED'
                                ? 'bg-warning-light text-warning'
                                : 'bg-[#DDE5DB] text-[#191D19]'
                            }`}
                          >
                            {TRANSACTION_CATEGORIES.map((cat) => (
                              <option key={cat} value={cat}>
                                {CATEGORY_LABELS[cat]}
                              </option>
                            ))}
                          </select>
                        </td>
                        <td className="px-4 py-3.5 text-xs text-[#414942]">
                          {ACCOUNT_LABELS[t.accountTag] ?? t.accountTag}
                        </td>
                        <td className="px-4 py-3.5">
                          <span className="inline-block rounded-full bg-[#FBFDF8] border border-[#DDE5DB] px-2.5 py-0.5 text-[11px] font-semibold text-[#191D19]">
                            {t.source}
                          </span>
                        </td>
                        <td
                          className={`px-4 py-3.5 text-right font-bold whitespace-nowrap tabular-nums ${
                            t.kind === 'INCOME' ? 'text-income' : 'text-expense'
                          }`}
                        >
                          {formatSigned(Math.abs(t.amountMinor), t.kind)}
                        </td>
                        <td className="px-5 py-3.5 text-right whitespace-nowrap space-x-3">
                          <button
                            type="button"
                            onClick={() => {
                              setMutationError(null);
                              setModalTarget(t);
                            }}
                            className="text-xs font-semibold text-seed hover:underline"
                          >
                            Edit
                          </button>
                          <button
                            type="button"
                            onClick={() => setDeleteConfirmId(t.id)}
                            className="text-xs font-semibold text-expense hover:underline"
                          >
                            Delete
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <div className="md:hidden divide-y divide-[#F0F4EE]">
                {filtered.map((t) => (
                  <article key={t.id} className="p-4 space-y-2.5">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="font-semibold text-[#191D19] truncate">{t.merchant}</p>
                        <p className="text-xs text-[#414942]">
                          {new Date(t.occurredAt).toLocaleDateString('en-GB')} ·{' '}
                          {ACCOUNT_LABELS[t.accountTag] ?? t.accountTag} · {t.source}
                        </p>
                        {t.note ? (
                          <p className="text-xs text-[#414942] truncate mt-0.5">{t.note}</p>
                        ) : null}
                      </div>
                      <p
                        className={`font-bold whitespace-nowrap tabular-nums ${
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
                        className={`rounded-full px-3 py-1 text-xs font-semibold ${
                          t.category === 'UNCATEGORISED'
                            ? 'bg-warning-light text-warning'
                            : 'bg-[#DDE5DB] text-[#191D19]'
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
                          onClick={() => {
                            setMutationError(null);
                            setModalTarget(t);
                          }}
                          className="font-semibold text-seed"
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          onClick={() => setDeleteConfirmId(t.id)}
                          className="font-semibold text-expense"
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

        {/* Bottom Mint Snapshot Banner matching W2 */}
        <div className="hidden md:flex items-center justify-between rounded-2xl bg-seed-light px-5 py-3.5 text-xs font-semibold text-[#00210F]">
          <span>
            {formatMonthHeading(selectedMonth)} snapshot ·{' '}
            {savingsRatePct !== null
              ? savingsRatePct >= 0
                ? `You kept ${savingsRatePct}% of your income.`
                : `Spending exceeded income by ${-savingsRatePct}%.`
              : `${filtered.length} recorded transactions.`}
          </span>
          <button
            type="button"
            onClick={() =>
              triggerDownload(
                buildTransactionsPdf(
                  filtered,
                  'HisabKora Monthly Report',
                  formatMonthHeading(selectedMonth),
                ),
                `hisabkora-report-${periodSlug}.pdf`,
                'application/pdf',
              )
            }
            className="hover:underline"
          >
            View printable report →
          </button>
        </div>
      </section>

      {/* Mobile Sticky Split Bottom Action Bar matching W4 */}
      <div className="md:hidden fixed inset-x-0 bottom-0 z-20 bg-[#FBFDF8]/95 backdrop-blur border-t border-[#DDE5DB] px-4 py-3 grid grid-cols-2 gap-3">
        <button
          type="button"
          onClick={() =>
            triggerDownload(
              buildTransactionsPdf(
                filtered,
                'HisabKora Monthly Report',
                formatMonthHeading(selectedMonth),
              ),
              `hisabkora-report-${periodSlug}.pdf`,
              'application/pdf',
            )
          }
          className="rounded-xl bg-[#DDE5DB] py-3 text-sm font-semibold text-[#191D19]"
        >
          Export PDF
        </button>
        <button
          type="button"
          onClick={() => {
            setMutationError(null);
            setModalTarget(null);
          }}
          className="rounded-xl bg-seed py-3 text-sm font-semibold text-white"
        >
          + Add transaction
        </button>
      </div>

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
            <h3 className="text-base font-bold text-[#191D19]">Delete transaction?</h3>
            <p className="text-sm text-[#414942]">
              This removes the transaction from the dashboard and syncs the deletion to your phone.
            </p>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setDeleteConfirmId(null)}
                className="rounded-xl bg-[#DDE5DB] px-4 py-2 text-xs font-semibold text-[#191D19]"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={deleteMutation.isPending}
                onClick={() => deleteMutation.mutate(deleteConfirmId)}
                className="rounded-xl bg-expense px-4 py-2 text-xs font-semibold text-white"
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
    <div className={`rounded-2xl p-4 ${accent}`}>
      <p className="text-xs opacity-80 font-medium">{label}</p>
      <p className="text-lg sm:text-2xl font-bold mt-1.5 tabular-nums truncate">{value}</p>
      {subtext ? <p className="text-[11px] opacity-75 mt-1 truncate">{subtext}</p> : null}
    </div>
  );
}

function BalanceChart({
  transactions,
  selectedMonth,
  periodLabel,
}: {
  transactions: ApiTransaction[];
  selectedMonth: string;
  periodLabel: string;
}) {
  const data = buildDailySpendBuckets(transactions, selectedMonth);

  return (
    <div className="bg-white rounded-2xl border border-[#DDE5DB]/70 p-5">
      <div className="flex items-center justify-between mb-3">
        <h3 className="font-bold text-base text-[#191D19]">Daily spending</h3>
        <span className="rounded-full bg-[#FBFDF8] border border-[#DDE5DB] px-2.5 py-0.5 text-[11px] font-medium text-[#414942]">
          {periodLabel}
        </span>
      </div>
      <div className="h-52">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={data}>
            <CartesianGrid strokeDasharray="3 3" stroke="#F0F4EE" vertical={false} />
            <XAxis dataKey="date" tickFormatter={(d: string) => d.slice(5)} fontSize={11} />
            <YAxis tickFormatter={(v: number) => `৳${v.toFixed(0)}`} width={54} fontSize={11} />
            <Tooltip formatter={(value: number) => formatMinor(Math.round(value * 100))} />
            <Bar dataKey="amount" fill="#1F6F3F" radius={[4, 4, 0, 0]} />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}

function CategoryChart({
  breakdown,
  selectedCategory,
  onSelectCategory,
  onClearCategory,
}: {
  breakdown: {
    totalSpent: number;
    items: { category: TransactionCategory; name: string; amount: number; pct: number }[];
  };
  selectedCategory: TransactionCategory | 'ALL';
  onSelectCategory: (cat: TransactionCategory) => void;
  onClearCategory: () => void;
}) {
  return (
    <div className="bg-white rounded-2xl border border-[#DDE5DB]/70 p-5">
      <div className="flex items-center justify-between mb-3">
        <h3 className="font-bold text-base text-[#191D19]">Category breakdown</h3>
        {selectedCategory !== 'ALL' ? (
          <button
            type="button"
            onClick={onClearCategory}
            className="text-xs font-semibold text-seed hover:underline"
          >
            View all
          </button>
        ) : null}
      </div>

      {breakdown.items.length === 0 ? (
        <p className="text-sm text-[#414942]">No expense entries in this view.</p>
      ) : (
        <div className="flex flex-col sm:flex-row items-center gap-5">
          {/* Donut with centered total spend matching W2 */}
          <div className="relative h-48 w-48 flex-shrink-0 hidden sm:block">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={breakdown.items}
                  dataKey="amount"
                  nameKey="name"
                  innerRadius={54}
                  outerRadius={80}
                  paddingAngle={2}
                  onClick={(entry: { category?: TransactionCategory }) => {
                    if (entry.category) onSelectCategory(entry.category);
                  }}
                >
                  {breakdown.items.map((entry, idx) => (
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
            <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center text-center">
              <span className="text-sm font-bold text-[#191D19] tabular-nums">
                {formatMinor(Math.round(breakdown.totalSpent * 100))}
              </span>
              <span className="text-[11px] text-[#414942]">Spent</span>
            </div>
          </div>

          {/* Horizontal percentage progress bars matching W2 & W4 */}
          <div className="w-full space-y-2.5 text-xs">
            {breakdown.items.slice(0, 6).map((entry) => {
              const isSelected = selectedCategory === entry.category;
              return (
                <button
                  key={entry.category}
                  type="button"
                  onClick={() => onSelectCategory(entry.category)}
                  className={`w-full grid grid-cols-12 items-center gap-2 rounded-lg px-2 py-1 text-left transition-colors ${
                    isSelected ? 'bg-seed-light/50 font-semibold' : 'hover:bg-[#FBFDF8]'
                  }`}
                >
                  <span className="col-span-5 truncate text-[#191D19]">{entry.name}</span>
                  <div className="col-span-5 h-2 rounded-full bg-[#DDE5DB] overflow-hidden">
                    <div
                      className="h-full rounded-full bg-seed"
                      style={{ width: `${Math.max(entry.pct, 4)}%` }}
                    />
                  </div>
                  <span className="col-span-2 text-right font-semibold text-seed tabular-nums">
                    {entry.pct}%
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
