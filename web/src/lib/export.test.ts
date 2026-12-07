import { describe, expect, it } from 'vitest';
import { buildTransactionsPdf } from './exportPdf';
import { buildTransactionsXlsx } from './exportXlsx';
import type { ApiTransaction } from '../types';

const SAMPLE: ApiTransaction[] = [
  {
    id: '11111111-1111-4111-8111-111111111111',
    kind: 'INCOME',
    amountMinor: 2500000,
    currency: 'BDT',
    merchant: 'Monthly Salary',
    category: 'SALARY',
    accountTag: 'BANK',
    note: 'Oct payroll',
    occurredAt: '2026-10-01T10:00:00.000Z',
    source: 'SMS',
    updatedAt: '2026-10-01T10:00:00.000Z',
    deleted: false,
  },
  {
    id: '22222222-2222-4222-8222-222222222222',
    kind: 'EXPENSE',
    amountMinor: -39600,
    currency: 'BDT',
    merchant: 'Shawarma House',
    category: 'FOOD',
    accountTag: 'BKASH',
    note: null,
    occurredAt: '2026-10-12T13:30:00.000Z',
    source: 'OCR',
    updatedAt: '2026-10-12T13:30:00.000Z',
    deleted: false,
  },
];

describe('zero-dependency exports', () => {
  it('generates a valid PDF 1.4 document with transaction rows', () => {
    const bytes = buildTransactionsPdf(SAMPLE);
    const text = new TextDecoder().decode(bytes);
    expect(text.startsWith('%PDF-1.4\n')).toBe(true);
    expect(text.trimEnd().endsWith('%%EOF')).toBe(true);
    expect(text).toContain('Shawarma House');
    expect(text).toContain('Monthly Salary');
  });

  it('generates a valid PKZIP OOXML xlsx workbook containing Transactions and Summary sheets', () => {
    const bytes = buildTransactionsXlsx(SAMPLE);
    expect(bytes[0]).toBe(0x50); // P
    expect(bytes[1]).toBe(0x4b); // K
    const text = new TextDecoder().decode(bytes);
    expect(text).toContain('xl/worksheets/sheet1.xml');
    expect(text).toContain('xl/worksheets/sheet2.xml');
    expect(text).toContain('Shawarma House');
    expect(text).toContain('Food');
    expect(text).toContain('bKash');
  });

  it('strips illegal XML control characters in XLSX cells', () => {
    const bytes = buildTransactionsXlsx([
      {
        ...SAMPLE[0]!,
        merchant: 'Shop\u0000\u0007Name',
        note: 'Bad\u000BNote',
      },
    ]);
    const text = new TextDecoder().decode(bytes);
    expect(text).toContain('<t>ShopName</t>');
    expect(text).toContain('<t>BadNote</t>');
  });
});
