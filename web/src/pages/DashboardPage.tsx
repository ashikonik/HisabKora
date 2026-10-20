import { useQuery } from '@tanstack/react-query';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { Link } from 'react-router-dom';
import { api } from '../lib/api';
import { useAuth } from '../auth/AuthContext';
import { balanceOf, formatMinor, formatSigned } from '../lib/money';
import type { ApiTransaction } from '../types';

export function DashboardPage() {
  const { user, token, signOut } = useAuth();

  const live = useQuery({
    queryKey: ['transactions', token],
    queryFn: () => {
      if (!token) throw new Error('unauthenticated');
      return api.transactions(token);
    },
    enabled: token !== null,
  });

  const data = (live.data?.transactions ?? []) as ApiTransaction[];
  const balance = balanceOf(data);
  const recent = data.slice(0, 50);

  return (
    <main className="min-h-screen bg-neutral-50 text-neutral-900">
      <header className="bg-seed text-white px-6 py-4 flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">HisabKora</h1>
          {user ? <p className="text-seed-light text-sm">{user.email}</p> : null}
        </div>
        <button
          type="button"
          onClick={signOut}
          className="text-sm bg-seed-dark px-3 py-1 rounded hover:bg-opacity-80"
        >
          Sign out
        </button>
      </header>

      <section className="max-w-3xl mx-auto p-6 space-y-6">
        <div className="bg-white rounded-xl shadow-sm p-6">
          <p className="text-sm text-neutral-500">Balance</p>
          <p className="text-4xl font-bold">{formatMinor(balance)}</p>
        </div>

        {data.length > 0 ? <BalanceChart transactions={data} /> : null}

        <div className="bg-white rounded-xl shadow-sm divide-y">
          {live.isLoading ? (
            <p className="p-6 text-neutral-500">Loading transactions…</p>
          ) : recent.length === 0 ? (
            <p className="p-6 text-neutral-500">
              No transactions yet. Open the HisabKora app and add one — it will appear here once sync is enabled.
            </p>
          ) : (
            recent.map((t) => (
              <article key={t.id} className="p-4 flex items-center justify-between">
                <div>
                  <p className="font-medium">{t.merchant}</p>
                  {t.note ? <p className="text-sm text-neutral-500">{t.note}</p> : null}
                  <p className="text-xs text-neutral-400">
                    {new Date(t.occurredAt).toLocaleString()}
                  </p>
                </div>
                <p
                  className={`font-semibold ${
                    t.kind === 'INCOME' ? 'text-income' : 'text-expense'
                  }`}
                >
                  {formatSigned(Math.abs(t.amountMinor), t.kind)}
                </p>
              </article>
            ))
          )}
        </div>

        <p className="text-sm text-neutral-500 text-center">
          <Link to="/login" className="underline">
            Back to sign in
          </Link>
        </p>
      </section>
    </main>
  );
}

interface BalanceChartProps {
  transactions: ApiTransaction[];
}

/**
 * Daily net (income − expense) bar chart for the most recent 14 days.
 *
 * Bucketing is done on the *local* calendar day so a transaction at
 * 11pm doesn't slide into tomorrow's bar. The axis label re-parses the
 * ISO string we built ourselves, so it stays a plain `YYYY-MM-DD`.
 */
function BalanceChart({ transactions }: BalanceChartProps) {
  /** `YYYY-MM-DD` in the viewer's local timezone, not UTC. */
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
    <div className="bg-white rounded-xl shadow-sm p-6">
      <h2 className="font-semibold mb-3">Last 14 days</h2>
      <div className="h-56">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={data}>
            <CartesianGrid strokeDasharray="3 3" stroke="#eee" />
            <XAxis dataKey="date" tickFormatter={(d) => d.slice(5)} />
            <YAxis
              tickFormatter={(v: number) => `${v.toFixed(0)}৳`}
              width={60}
            />
            <Tooltip
              formatter={(value: number) => formatMinor(Math.round(value * 100))}
              labelFormatter={(label: string) => label}
            />
            <Bar dataKey="amount" fill="#1F6F3F" />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}