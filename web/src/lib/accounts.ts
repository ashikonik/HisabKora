import { localDateKey } from './money';
import type { AccountTag, ApiTransaction } from '../types';

export interface AccountBalance {
  accountTag: AccountTag;
  balanceMinor: number;
  sourceLabel: string;
  updatedAt: string | null;
  transactionCount: number;
}

export interface AccountsSummary {
  accounts: AccountBalance[];
  combinedBalanceMinor: number;
}

const DISPLAY_ORDER: readonly AccountTag[] = [
  'BKASH',
  'NAGAD',
  'ROCKET',
  'UPAY',
  'BANK',
  'CASH',
];

export function signedNetOfFeeMinor(tx: ApiTransaction): number {
  const magnitude = Math.abs(tx.amountMinor);
  const fee = Math.max(0, tx.feeMinor ?? 0);
  return tx.kind === 'INCOME' ? magnitude - fee : -(magnitude + fee);
}

function toEpochMs(iso: string): number {
  const ms = Date.parse(iso);
  return Number.isFinite(ms) ? ms : 0;
}

/**
 * Mirrors Android's `AccountsBalanceCalculator` 1:1:
 * anchors MFS/Bank wallets to the latest SMS `reportedBalanceMinor` plus
 * post-anchor non-SMS or balance-less SMS deltas (including `feeMinor`), and
 * computes `CASH` strictly from ledger sums.
 */
export function computeAccountsSummary(transactions: ApiTransaction[]): AccountsSummary {
  const grouped = new Map<AccountTag, ApiTransaction[]>();
  for (const tx of transactions) {
    const list = grouped.get(tx.accountTag) ?? [];
    list.push(tx);
    grouped.set(tx.accountTag, list);
  }

  const accounts: AccountBalance[] = DISPLAY_ORDER.map((tag) =>
    computeSingle(tag, grouped.get(tag) ?? []),
  );
  const otherRows = grouped.get('OTHER') ?? [];
  if (otherRows.length > 0) {
    accounts.push(computeSingle('OTHER', otherRows));
  }

  return {
    accounts,
    combinedBalanceMinor: accounts.reduce((sum, a) => sum + a.balanceMinor, 0),
  };
}

function computeSingle(tag: AccountTag, rows: ApiTransaction[]): AccountBalance {
  if (rows.length === 0) {
    return {
      accountTag: tag,
      balanceMinor: 0,
      sourceLabel: tag === 'CASH' ? 'From manual entries' : 'No activity yet',
      updatedAt: null,
      transactionCount: 0,
    };
  }

  const maxOccurredIso = (items: ApiTransaction[]): string =>
    items.reduce((best, cur) =>
      toEpochMs(cur.occurredAt) > toEpochMs(best) ? cur.occurredAt : best,
      items[0]!.occurredAt,
    );

  if (tag === 'CASH') {
    const allManual = rows.every((r) => r.source === 'MANUAL');
    return {
      accountTag: tag,
      balanceMinor: rows.reduce((sum, r) => sum + signedNetOfFeeMinor(r), 0),
      sourceLabel: allManual ? 'From manual entries' : 'From cash ledger',
      updatedAt: maxOccurredIso(rows),
      transactionCount: rows.length,
    };
  }

  const smsWithBalance = rows.filter(
    (r) => r.source === 'SMS' && r.reportedBalanceMinor !== undefined && r.reportedBalanceMinor !== null,
  );

  if (smsWithBalance.length > 0) {
    const anchor = smsWithBalance.reduce((best, cur) => {
      const curOcc = toEpochMs(cur.occurredAt);
      const bestOcc = toEpochMs(best.occurredAt);
      if (curOcc !== bestOcc) return curOcc > bestOcc ? cur : best;
      return toEpochMs(cur.updatedAt) > toEpochMs(best.updatedAt) ? cur : best;
    });

    const anchorTime = toEpochMs(anchor.occurredAt);
    const anchorUpdated = toEpochMs(anchor.updatedAt);

    const postAnchorRows = rows.filter((row) => {
      if (row.id === anchor.id) return false;
      const rowTime = toEpochMs(row.occurredAt);
      if (rowTime < anchorTime) return false;
      if (row.source !== 'SMS') return true;
      if (row.reportedBalanceMinor === undefined || row.reportedBalanceMinor === null) {
        if (rowTime > anchorTime) return true;
        return rowTime === anchorTime && toEpochMs(row.updatedAt) > anchorUpdated;
      }
      return false;
    });

    const newerDelta = postAnchorRows.reduce((sum, r) => sum + signedNetOfFeeMinor(r), 0);
    const latestActivity = maxOccurredIso([anchor, ...postAnchorRows]);
    return {
      accountTag: tag,
      balanceMinor: anchor.reportedBalanceMinor! + newerDelta,
      sourceLabel: 'From latest SMS',
      updatedAt: latestActivity,
      transactionCount: rows.length,
    };
  }

  return {
    accountTag: tag,
    balanceMinor: rows.reduce((sum, r) => sum + signedNetOfFeeMinor(r), 0),
    sourceLabel: 'From ledger entries',
    updatedAt: maxOccurredIso(rows),
    transactionCount: rows.length,
  };
}

export interface DailySpendPoint {
  date: string;
  amount: number;
}

/**
 * Builds daily EXPENSE spend buckets (excluding INCOME).
 * When `selectedMonth` is `YYYY-MM`, covers every calendar day of that month;
 * otherwise builds a trailing 14-day window ending at `referenceDate`.
 */
export function buildDailySpendBuckets(
  transactions: ApiTransaction[],
  selectedMonth: string,
  referenceDate: Date = new Date(),
): DailySpendPoint[] {
  const bucketsMinor = new Map<string, number>();

  if (selectedMonth !== 'ALL' && /^\d{4}-\d{2}$/.test(selectedMonth)) {
    const [yearNum, monthNum] = selectedMonth.split('-').map(Number);
    if (yearNum && monthNum) {
      const daysInMonth = new Date(yearNum, monthNum, 0).getDate();
      for (let d = 1; d <= daysInMonth; d++) {
        bucketsMinor.set(
          `${selectedMonth}-${String(d).padStart(2, '0')}`,
          0,
        );
      }
    }
  } else {
    const start = new Date(referenceDate);
    start.setDate(start.getDate() - 13);
    for (let i = 0; i < 14; i++) {
      const day = new Date(start);
      day.setDate(start.getDate() + i);
      bucketsMinor.set(localDateKey(day), 0);
    }
  }

  for (const t of transactions) {
    if (t.kind !== 'EXPENSE') continue;
    const key = localDateKey(t.occurredAt);
    if (bucketsMinor.has(key)) {
      bucketsMinor.set(key, (bucketsMinor.get(key) ?? 0) + Math.abs(t.amountMinor));
    }
  }

  return Array.from(bucketsMinor.entries()).map(([date, minor]) => ({
    date,
    amount: Number((minor / 100).toFixed(2)),
  }));
}
