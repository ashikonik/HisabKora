import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { api } from '../lib/api';
import type { AuthResponse } from '../types';

interface AuthState {
  token: string | null;
  user: AuthResponse['user'] | null;
  pendingRecoveryCode: string | null;
  signIn: (email: string, password: string) => Promise<void>;
  register: (email: string, password: string) => Promise<void>;
  signOut: () => void;
  dismissRecoveryCode: () => void;
}

const AuthContext = createContext<AuthState | null>(null);

const TOKEN_KEY = 'hisabkora.token';
const USER_KEY = 'hisabkora.user';

export function AuthProvider({ children }: { children: ReactNode }) {
  // Restore the session on load so a refresh doesn't sign the user out.
  const [token, setToken] = useState<string | null>(() =>
    typeof localStorage === 'undefined' ? null : localStorage.getItem(TOKEN_KEY),
  );
  const [user, setUser] = useState<AuthResponse['user'] | null>(() => {
    if (typeof localStorage === 'undefined') return null;
    const raw = localStorage.getItem(USER_KEY);
    if (!raw) return null;
    try {
      return JSON.parse(raw) as AuthResponse['user'];
    } catch {
      return null;
    }
  });

  const [pendingRecoveryCode, setPendingRecoveryCode] = useState<string | null>(null);

  const persist = useCallback((res: AuthResponse) => {
    setToken(res.token);
    setUser(res.user);
    setPendingRecoveryCode(res.recoveryCode ?? null);
    localStorage.setItem(TOKEN_KEY, res.token);
    localStorage.setItem(USER_KEY, JSON.stringify(res.user));
  }, []);

  const signIn = useCallback(
    async (email: string, password: string) => {
      persist(await api.login(email, password));
    },
    [persist],
  );

  const register = useCallback(
    async (email: string, password: string) => {
      persist(await api.register(email, password));
    },
    [persist],
  );

  const signOut = useCallback(() => {
    setToken(null);
    setUser(null);
    setPendingRecoveryCode(null);
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
  }, []);

  const dismissRecoveryCode = useCallback(() => {
    setPendingRecoveryCode(null);
  }, []);

  const value = useMemo(
    () => ({
      token,
      user,
      pendingRecoveryCode,
      signIn,
      register,
      signOut,
      dismissRecoveryCode,
    }),
    [token, user, pendingRecoveryCode, signIn, register, signOut, dismissRecoveryCode],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}