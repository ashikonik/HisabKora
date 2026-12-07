/**
 * Money & date formatting/parsing helpers for the web dashboard.
 *
 * Mirrors the Android `Money` and `TransactionMappers` rules: exact decimal-to-paisa
 * parsing without binary float drift, and explicit minus signs on negative balances.
 */
import type { TransactionKind } from '../types';

const GROUPED = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

export const TAKA = '৳';

export function formatMinor(minor: number): string {
  const magnitude = Math.abs(minor) / 100;
  const prefix = minor < 0 ? '−' : '';
  return `${prefix}${TAKA}${GROUPED.format(magnitude)}`;
}

export function formatSigned(minor: number, kind: TransactionKind): string {
  const sign = kind === 'INCOME' ? '+' : '−';
  const magnitude = Math.abs(minor) / 100;
  return `${sign}${TAKA}${GROUPED.format(magnitude)}`;
}

/** Balance = SUM(amountMinor), matching the device and server semantics. */
export function balanceOf(transactions: { amountMinor: number }[]): number {
  return transactions.reduce((sum, t) => sum + t.amountMinor, 0);
}

/**
 * Parses a human decimal string (e.g. "1,250.50", "1.005") into integer paisa
 * using exact string digits with HALF_UP rounding, returning `null` if invalid,
 * <= 0.004 (rounds to 0 paisa), or above JS MAX_SAFE_INTEGER.
 */
export function parseDecimalToMinor(raw: string): number | null {
  const cleaned = raw.replace(/,/g, '').trim();
  if (!/^\d+(?:\.\d+)?$/.test(cleaned)) return null;

  const [wholePart = '0', fracPart = ''] = cleaned.split('.');
  const padded = `${fracPart}000`;
  const baseFrac = Number.parseInt(padded.slice(0, 2), 10);
  const thirdDigit = Number.parseInt(padded[2] ?? '0', 10);

  const wholeMinor = BigInt(wholePart) * 100n;
  let totalMinor = wholeMinor + BigInt(baseFrac);
  if (thirdDigit >= 5) {
    totalMinor += 1n;
  }

  if (totalMinor <= 0n || totalMinor > BigInt(Number.MAX_SAFE_INTEGER)) {
    return null;
  }
  return Number(totalMinor);
}

/** Formats an ISO timestamp or Date in the user's local calendar date `YYYY-MM-DD`. */
export function localDateKey(isoOrDate: string | Date): string {
  const d = typeof isoOrDate === 'string' ? new Date(isoOrDate) : isoOrDate;
  if (Number.isNaN(d.getTime())) return 'invalid-date';
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}
