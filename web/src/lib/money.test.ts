import { describe, it, expect } from 'vitest';
import {
  balanceOf,
  formatMinor,
  formatSigned,
  localDateKey,
  parseDecimalToMinor,
} from './money';

describe('money', () => {
  it('formats minor units with grouping', () => {
    expect(formatMinor(123_456)).toBe('৳1,234.56');
  });

  it('preserves minus sign for negative net balances', () => {
    expect(formatMinor(-50_000)).toBe('−৳500.00');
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

  it('parses decimal text to paisa with exact HALF_UP rounding and rejects sub-paisa', () => {
    expect(parseDecimalToMinor('1250.50')).toBe(125_050);
    expect(parseDecimalToMinor('1.005')).toBe(101);
    expect(parseDecimalToMinor('0.005')).toBe(1);
    expect(parseDecimalToMinor('0.004')).toBeNull();
    expect(parseDecimalToMinor('0')).toBeNull();
    expect(parseDecimalToMinor('-50')).toBeNull();
    expect(parseDecimalToMinor('abc')).toBeNull();
  });

  it('formats invalid timestamps safely in localDateKey', () => {
    expect(localDateKey('not-a-date')).toBe('invalid-date');
  });
});
