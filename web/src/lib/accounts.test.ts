import { describe, expect, it } from 'vitest';
import { buildDailySpendBuckets, computeAccountsSummary } from './accounts';
import type { ApiTransaction } from '../types';

function tx(overrides: Partial<ApiTransaction>): ApiTransaction {
  return {
    id: overrides.id ?? '11111111-1111-4111-8111-111111111111',
    kind: overrides.kind ?? 'EXPENSE',
    amountMinor: overrides.amountMinor ?? -10_000,
    currency: 'BDT',
    merchant: overrides.merchant ?? 'Test',
    category: overrides.category ?? 'OTHER',
    accountTag: overrides.accountTag ?? 'CASH',
    note: null,
    occurredAt: overrides.occurredAt ?? '2026-10-10T10:00:00.000Z',
    source: overrides.source ?? 'MANUAL',
    feeMinor: overrides.feeMinor ?? 0,
    reportedBalanceMinor: overrides.reportedBalanceMinor ?? null,
    updatedAt: overrides.updatedAt ?? overrides.occurredAt ?? '2026-10-10T10:00:00.000Z',
    deleted: false,
    ...overrides,
  };
}

describe('computeAccountsSummary', () => {
  it('anchors non-cash wallets to latest SMS reportedBalanceMinor plus post-anchor deltas net of fees', () => {
    const summary = computeAccountsSummary([
      tx({
        id: '1',
        kind: 'EXPENSE',
        amountMinor: -50_000,
        accountTag: 'BKASH',
        source: 'SMS',
        occurredAt: '2026-10-10T10:00:00.000Z',
        reportedBalanceMinor: 500_000,
      }),
      // Post-anchor SMS lacking reportedBalanceMinor must still adjust balance (including fee)
      tx({
        id: '2',
        kind: 'EXPENSE',
        amountMinor: -20_000,
        feeMinor: 500,
        accountTag: 'BKASH',
        source: 'SMS',
        occurredAt: '2026-10-10T11:00:00.000Z',
        reportedBalanceMinor: null,
      }),
      // Manual entry at exact same timestamp as anchor must also be applied
      tx({
        id: '3',
        kind: 'EXPENSE',
        amountMinor: -10_000,
        feeMinor: 0,
        accountTag: 'BKASH',
        source: 'MANUAL',
        occurredAt: '2026-10-10T10:00:00.000Z',
      }),
      tx({
        id: '4',
        kind: 'INCOME',
        amountMinor: 100_000,
        feeMinor: 200,
        accountTag: 'CASH',
        source: 'MANUAL',
        occurredAt: '2026-10-10T09:00:00.000Z',
      }),
    ]);

    const bkash = summary.accounts.find((a) => a.accountTag === 'BKASH');
    const cash = summary.accounts.find((a) => a.accountTag === 'CASH');
    // 500,000 - (20,000 + 500) - 10,000 = 469,500
    expect(bkash?.balanceMinor).toBe(469_500);
    // 100,000 - 200 = 99,800
    expect(cash?.balanceMinor).toBe(99_800);
    expect(summary.combinedBalanceMinor).toBe(569_300);
  });
});

describe('buildDailySpendBuckets', () => {
  it('excludes INCOME transactions and covers all days of selectedMonth', () => {
    const txs = [
      tx({
        id: 'inc',
        kind: 'INCOME',
        amountMinor: 500_000,
        occurredAt: '2026-02-05T12:00:00.000Z',
      }),
      tx({
        id: 'exp',
        kind: 'EXPENSE',
        amountMinor: -12_500,
        occurredAt: '2026-02-05T12:00:00.000Z',
      }),
    ];

    const buckets = buildDailySpendBuckets(txs, '2026-02');
    expect(buckets).toHaveLength(28);
    expect(buckets.find((b) => b.date === '2026-02-05')?.amount).toBe(125);
    expect(buckets.reduce((sum, b) => sum + b.amount, 0)).toBe(125);
  });
});
