import { randomBytes } from 'node:crypto';
import { hashPassword, verifyPassword } from './password.js';

export function generateRecoveryCode(): string {
  const hex = randomBytes(8).toString('hex').toUpperCase();
  return `HKRC-${hex.slice(0, 4)}-${hex.slice(4, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}`;
}

export function normalizeRecoveryCode(raw: string): string {
  const cleaned = raw.trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (cleaned.length === 20 && cleaned.startsWith('HKRC')) {
    return `HKRC-${cleaned.slice(4, 8)}-${cleaned.slice(8, 12)}-${cleaned.slice(12, 16)}-${cleaned.slice(16, 20)}`;
  }
  return raw.trim().toUpperCase();
}

export async function hashRecoveryCode(code: string): Promise<string> {
  return hashPassword(normalizeRecoveryCode(code));
}

export async function verifyRecoveryCode(code: string, storedHash: string): Promise<boolean> {
  return verifyPassword(normalizeRecoveryCode(code), storedHash);
}
