export const TRANSACTION_CATEGORIES = [
  'FOOD',
  'TRANSPORT',
  'UTILITIES',
  'SHOPPING',
  'MOBILE_RECHARGE',
  'HEALTH',
  'EDUCATION',
  'SALARY',
  'RECEIVED_MONEY',
  'UNCATEGORISED',
  'OTHER',
] as const;

export type TransactionCategory = (typeof TRANSACTION_CATEGORIES)[number];

export const ACCOUNT_TAGS = [
  'CASH',
  'BKASH',
  'NAGAD',
  'ROCKET',
  'UPAY',
  'BANK',
  'OTHER',
] as const;

export type AccountTag = (typeof ACCOUNT_TAGS)[number];

export const TRANSACTION_SOURCES = ['MANUAL', 'OCR', 'SMS'] as const;
export type TransactionSource = (typeof TRANSACTION_SOURCES)[number];

export function normalizeMerchantKey(merchant: string): string {
  return merchant.trim().toLowerCase().replace(/\s+/g, ' ');
}

const KEYWORD_RULES: ReadonlyArray<{ category: TransactionCategory; pattern: RegExp }> = [
  {
    category: 'MOBILE_RECHARGE',
    pattern: /\b(recharge|top[\s-]?up|flexiload|grameenphone|gp|robi|banglalink|airtel|teletalk|skitto)\b/i,
  },
  {
    category: 'UTILITIES',
    pattern: /\b(desco|dpdc|nesco|wzpdcl|pdb|reb|titas|bakhrabad|karnaphuli|wasa|btcl|gas|electricity|water|broadband|wifi|internet|isp|link3|amber\s*it|carnival)\b/i,
  },
  {
    category: 'TRANSPORT',
    pattern: /\b(pathao|uber|obhai|shohoz|rickshaw|cng|bus|metro|mrt|train|railway|ticket|biman|us-bangla|novoair|fuel|petrol|octane|diesel|toll)\b/i,
  },
  {
    category: 'HEALTH',
    pattern: /\b(pharmacy|pharma|lazz|hospital|clinic|doctor|diagnostic|popular|square\s*hospital|evercare|labaid|medicine|dental|health)\b/i,
  },
  {
    category: 'EDUCATION',
    pattern: /\b(university|ewu|nsu|brac|du|buet|school|college|tuition|semester|book|rokomari|stationery|course|exam)\b/i,
  },
  {
    category: 'FOOD',
    pattern: /\b(foodpanda|foodi|hungrynaki|shawarma|kacchi|biryani|burger|pizza|cafe|coffee|restaurant|hotel|bakery|sweet|tea|cha|lunch|dinner|breakfast|dine)\b/i,
  },
  {
    category: 'SHOPPING',
    pattern: /\b(shwapno|agora|unimart|meena\s*bazar|prince\s*bazar|chaldal|daraz|pickaboo|aarong|yellow|ecstasy|mall|mart|super\s*shop|grocery|store|bazar)\b/i,
  },
];

/**
 * Deterministic category matcher aligned with the Android `CategoryResolver`.
 * Unmatched items intentionally fall back to `UNCATEGORISED` for review.
 */
export function inferCategory(params: {
  merchant: string;
  kind: 'INCOME' | 'EXPENSE';
  note?: string | null;
}): TransactionCategory {
  const haystack = `${params.merchant} ${params.note ?? ''}`.trim();

  if (params.kind === 'INCOME') {
    if (/\b(salary|payroll|wage|stipend)\b/i.test(haystack)) return 'SALARY';
    if (/\b(received|cash\s*in|freelance|remittance|bonus|refund)\b/i.test(haystack)) {
      return 'RECEIVED_MONEY';
    }
  }

  for (const rule of KEYWORD_RULES) {
    if (rule.pattern.test(haystack)) return rule.category;
  }

  return 'UNCATEGORISED';
}
