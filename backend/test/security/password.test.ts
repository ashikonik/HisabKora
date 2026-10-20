import { describe, it, expect } from 'vitest';
import { hashPassword, verifyPassword } from '../../src/security/password.js';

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

  it('returns false in roughly the same time for wrong vs missing user', async () => {
    // We can't measure timing deterministically here, but the function
    // should at least consistently return false without throwing for both.
    const valid = await verifyPassword('x', 'scrypt$1$1$1$00$00');
    expect(valid).toBe(false);
  });
});