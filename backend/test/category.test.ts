import { describe, expect, it } from 'vitest';
import { inferCategory, normalizeMerchantKey } from '../src/domain/category.js';

describe('category inference', () => {
  it('maps standard Bangladeshi merchants and utilities deterministically', () => {
    expect(inferCategory({ merchant: 'DESCO Prepaid', kind: 'EXPENSE' })).toBe('UTILITIES');
    expect(inferCategory({ merchant: 'Titas Gas Bill', kind: 'EXPENSE' })).toBe('UTILITIES');
    expect(inferCategory({ merchant: 'Grameenphone Recharge', kind: 'EXPENSE' })).toBe('MOBILE_RECHARGE');
    expect(inferCategory({ merchant: 'Shwapno Super Shop', kind: 'EXPENSE' })).toBe('SHOPPING');
    expect(inferCategory({ merchant: 'Pathao Ride', kind: 'EXPENSE' })).toBe('TRANSPORT');
    expect(inferCategory({ merchant: 'Shawarma House', kind: 'EXPENSE' })).toBe('FOOD');
    expect(inferCategory({ merchant: 'Lazz Pharma', kind: 'EXPENSE' })).toBe('HEALTH');
    expect(inferCategory({ merchant: 'Rokomari Book', kind: 'EXPENSE' })).toBe('EDUCATION');
  });

  it('classifies income keywords and leaves unknown merchants uncategorised', () => {
    expect(inferCategory({ merchant: 'October Salary', kind: 'INCOME' })).toBe('SALARY');
    expect(inferCategory({ merchant: 'Received from Rahim', kind: 'INCOME' })).toBe('RECEIVED_MONEY');
    expect(inferCategory({ merchant: 'Corner Tea Stall', kind: 'EXPENSE' })).toBe('FOOD');
    expect(inferCategory({ merchant: 'Unknown Vendor 42', kind: 'EXPENSE' })).toBe('UNCATEGORISED');
  });

  it('normalizes merchant keys consistently', () => {
    expect(normalizeMerchantKey('  Local   Corner  Shop ')).toBe('local corner shop');
  });
});
