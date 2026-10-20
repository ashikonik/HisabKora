/**
 * Money formatting for the web dashboard.
 *
 * Mirrors the Android `Money` object: minor units in, display string out,
 * with an explicit +/- sign so income/expense are distinguishable without
 * relying on colour.
 */
import type { TransactionKind } from '../types';

const GROUPED = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

export const TAKA = '৳';

export function formatMinor(minor: number): string {
  const magnitude = Math.abs(minor) / 100;
  return `${TAKA}${GROUPED.format(magnitude)}`;
}

export function formatSigned(minor: number, kind: TransactionKind): string {
  const sign = kind === 'INCOME' ? '+' : '−';
  return `${sign}${formatMinor(minor)}`;
}

/** Balance = SUM(amountMinor), matching the device and server semantics. */
export function balanceOf(transactions: { amountMinor: number }[]): number {
  return transactions.reduce((sum, t) => sum + t.amountMinor, 0);
}