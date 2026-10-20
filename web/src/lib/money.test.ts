import { describe, it, expect } from 'vitest';
import { balanceOf, formatMinor, formatSigned } from './money';

describe('money', () => {
  it('formats minor units with grouping', () => {
    expect(formatMinor(123_456)).toBe('৳1,234.56');
  });

  it('formats zero', () => {
    expect(formatMinor(0)).toBe('৳0.00');
  });

  it('adds an explicit sign by kind', () => {
    expect(formatSigned(25_000, 'INCOME')).toBe('+৳250.00');
    expect(formatSigned(25_000, 'EXPENSE')).toBe('−৳250.00');
  });

  it('balance is the sum of signed amounts', () => {
    expect(balanceOf([{ amountMinor: 25_000 }, { amountMinor: -4_075 }, { amountMinor: -925 }])).toBe(20_000);
    expect(balanceOf([])).toBe(0);
  });
});