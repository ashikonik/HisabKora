import { describe, it, expect } from 'vitest';
import { DUMMY_PASSWORD_HASH, hashPassword, verifyPassword } from '../../src/security/password.js';

describe('password', () => {
  it('hashes and verifies a password', async () => {
    const stored = await hashPassword('correct horse battery staple');
    expect(stored).toMatch(/^scrypt\$/);

    expect(await verifyPassword('correct horse battery staple', stored)).toBe(true);
  });

  it('rejects the wrong password', async () => {
    const stored = await hashPassword('right one');
    expect(await verifyPassword('wrong one', stored)).toBe(false);
  });

  it('rejects a malformed stored hash gracefully', async () => {
    expect(await verifyPassword('whatever', 'not-a-real-hash')).toBe(false);
    expect(await verifyPassword('whatever', 'plain$password')).toBe(false);
  });

  it('returns false for invalid dummy hash and real-parameter dummy hash', async () => {
    const lowParam = await verifyPassword('x', 'scrypt$1$1$1$00$00');
    const dummy = await verifyPassword('x', DUMMY_PASSWORD_HASH);
    expect(lowParam).toBe(false);
    expect(dummy).toBe(false);
  });
});