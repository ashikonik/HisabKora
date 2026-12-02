export type TransactionKind = 'INCOME' | 'EXPENSE';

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

export type TransactionSource = 'MANUAL' | 'OCR' | 'SMS';

export const CATEGORY_LABELS: Record<TransactionCategory, string> = {
  FOOD: 'Food',
  TRANSPORT: 'Transport',
  UTILITIES: 'Utilities',
  SHOPPING: 'Shopping',
  MOBILE_RECHARGE: 'Mobile Recharge',
  HEALTH: 'Health',
  EDUCATION: 'Education',
  SALARY: 'Salary',
  RECEIVED_MONEY: 'Received Money',
  UNCATEGORISED: 'Uncategorised',
  OTHER: 'Other',
};

export const ACCOUNT_LABELS: Record<AccountTag, string> = {
  CASH: 'Pocket Cash',
  BKASH: 'bKash',
  NAGAD: 'Nagad',
  ROCKET: 'Rocket',
  UPAY: 'Upay',
  BANK: 'Bank Card',
  OTHER: 'Other',
};

export interface ApiTransaction {
  id: string;
  kind: TransactionKind;
  /** Signed minor units (paisa for BDT). Income positive, expense negative. */
  amountMinor: number;
  currency: string;
  merchant: string;
  category: TransactionCategory;
  accountTag: AccountTag;
  note: string | null;
  occurredAt: string;
  source: TransactionSource;
  txnId?: string | null;
  feeMinor?: number;
  reportedBalanceMinor?: number | null;
  needsReview?: boolean;
  updatedAt: string;
  deleted: boolean;
}

export interface TransactionsResponse {
  transactions: ApiTransaction[];
  serverTime: string;
}

export interface AuthResponse {
  token: string;
  user: {
    id: string;
    email: string;
  };
  recoveryCode?: string;
}

export interface CreateTransactionInput {
  kind: TransactionKind;
  amountMinor: number;
  merchant: string;
  category?: TransactionCategory;
  accountTag: AccountTag;
  note?: string | null;
  occurredAt: string;
  rememberCategory?: boolean;
}

export interface UpdateTransactionInput {
  kind?: TransactionKind;
  amountMinor?: number;
  merchant?: string;
  category?: TransactionCategory;
  accountTag?: AccountTag;
  note?: string | null;
  occurredAt?: string;
  needsReview?: boolean;
  rememberCategory?: boolean;
}
