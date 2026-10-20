/**
 * Shared wire types. These mirror the backend's `/api/v1/transactions`
 * response exactly, so the dashboard renders what the API returns without
 * a translation layer.
 */
export type TransactionKind = 'INCOME' | 'EXPENSE';

export interface ApiTransaction {
  id: string;
  kind: TransactionKind;
  /** Signed minor units (paisa for BDT). Income positive, expense negative. */
  amountMinor: number;
  currency: string;
  merchant: string;
  note: string | null;
  occurredAt: string;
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
}