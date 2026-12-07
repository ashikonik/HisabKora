import type {
  ApiTransaction,
  AuthResponse,
  CreateTransactionInput,
  TransactionsResponse,
  UpdateTransactionInput,
} from '../types';

const BASE = (import.meta.env.VITE_API_URL as string | undefined) ?? 'http://localhost:3000';

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(
  path: string,
  options: RequestInit & { token?: string } = {},
): Promise<T> {
  const { token, ...init } = options;

  const res = await fetch(`${BASE}${path}`, {
    ...init,
    headers: {
      'content-type': 'application/json',
      ...(token ? { authorization: `Bearer ${token}` } : {}),
      ...(init.headers ?? {}),
    },
  });

  if (!res.ok) {
    let message = `${res.status} ${res.statusText}`;
    try {
      const body = (await res.json()) as { error?: string; message?: string };
      if (body.message) message = body.message;
      else if (body.error) message = body.error;
    } catch {
      /* keep HTTP status message */
    }
    throw new ApiError(message, res.status);
  }

  return (await res.json()) as T;
}

export const api = {
  health: () => request<{ status: string; time: string }>('/api/v1/health'),

  register: (email: string, password: string, displayName?: string) =>
    request<AuthResponse>('/api/v1/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, ...(displayName ? { displayName } : {}) }),
    }),

  login: (email: string, password: string) =>
    request<AuthResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    }),

  resetPassword: (email: string, recoveryCode: string, newPassword: string) =>
    request<{ ok: boolean; nextRecoveryCode?: string }>('/api/v1/auth/reset-password', {
      method: 'POST',
      body: JSON.stringify({ email, recoveryCode, newPassword }),
    }),

  regenerateRecovery: (token: string) =>
    request<{ recoveryCode: string }>('/api/v1/auth/regenerate-recovery', {
      method: 'POST',
      token,
    }),

  changePassword: (token: string, currentPassword: string, newPassword: string) =>
    request<{ ok: boolean }>('/api/v1/auth/change-password', {
      method: 'POST',
      token,
      body: JSON.stringify({ currentPassword, newPassword }),
    }),

  transactions: async (token: string): Promise<TransactionsResponse> => {
    const pageLimit = 500;
    const maxPages = 50;
    const all: TransactionsResponse['transactions'] = [];
    let offset = 0;
    let serverTime = new Date().toISOString();

    for (let page = 0; page < maxPages; page++) {
      const res = await request<TransactionsResponse>(
        `/api/v1/transactions?limit=${pageLimit}&offset=${offset}`,
        { token },
      );
      serverTime = res.serverTime;
      all.push(...res.transactions);
      if (res.transactions.length < pageLimit) break;
      offset += pageLimit;
    }

    return { transactions: all, serverTime };
  },

  createTransaction: (token: string, input: CreateTransactionInput) =>
    request<{ transaction: ApiTransaction }>('/api/v1/transactions', {
      method: 'POST',
      token,
      body: JSON.stringify(input),
    }),

  updateTransaction: (token: string, id: string, input: UpdateTransactionInput) =>
    request<{ transaction: ApiTransaction }>(`/api/v1/transactions/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      token,
      body: JSON.stringify(input),
    }),

  deleteTransaction: (token: string, id: string) =>
    request<{ deleted: boolean; id: string }>(`/api/v1/transactions/${encodeURIComponent(id)}`, {
      method: 'DELETE',
      token,
    }),
};
