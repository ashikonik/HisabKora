/**
 * Password hashing helpers.
 *
 * Uses Node's built-in scrypt — no native deps, available on every
 * platform Node runs on. The parameters track OWASP recommendations as
 * of 2024: N=2^15 (32768), r=8, p=1, keylen=64.
 *
 * OpenSSL 3 caps scrypt memory at 32 MiB by default, which sits right on
 * the boundary of our required memory (N * r * 128 = 32 MiB). We pass an
 * explicit `maxmem` so the call never trips that cap regardless of the
 * host's OpenSSL build.
 *
 * A future slice may swap in argon2id if perf or memory hardening
 * requires it; the function signatures here let us do that without
 * touching call sites.
 */
import { randomBytes, scrypt, timingSafeEqual, type ScryptOptions } from 'node:crypto';
import { promisify } from 'node:util';

/**
 * Node's runtime scrypt accepts a 4th options argument; the bundled
 * @types/node 20 declaration doesn't, so we wrap it in a thin async
 * type that does.
 */
type ScryptAsync = (
  password: string,
  salt: Buffer,
  keylen: number,
  options: ScryptOptions,
) => Promise<Buffer>;

const scryptAsync = promisify(scrypt) as unknown as ScryptAsync;

const N = 1 << 15;
const R = 8;
const P = 1;
const KEY_LEN = 64;
const SALT_LEN = 16;

/**
 * Dummy hash using real OWASP scrypt parameters (`N=32768, r=8, p=1`) so
 * failed lookups for unknown emails/missing hashes spend the same scrypt cost
 * as genuine password/recovery-code verifications.
 */
export const DUMMY_PASSWORD_HASH =
  `scrypt$${N}$${R}$${P}$${'00'.repeat(SALT_LEN)}$${'00'.repeat(KEY_LEN)}`;

/**
 * Heap working set is N * r * 128 bytes. We add 1 MiB of headroom over
 * that floor so r / p / keylen tweaks don't immediately re-trip the cap.
 */
const SCRYPT_MAXMEM = 64 * 1024 * 1024;

function scryptOptions(n: number, r: number, p: number): ScryptOptions {
  return { N: n, r, p, maxmem: SCRYPT_MAXMEM };
}

export async function hashPassword(password: string): Promise<string> {
  const salt = randomBytes(SALT_LEN);
  const derived = (await scryptAsync(
    password,
    salt,
    KEY_LEN,
    scryptOptions(N, R, P),
  )) as Buffer;

  return `scrypt$${N}$${R}$${P}$${salt.toString('hex')}$${derived.toString('hex')}`;
}

export async function verifyPassword(
  password: string,
  stored: string,
): Promise<boolean> {
  const parts = stored.split('$');
  if (parts.length !== 6 || parts[0] !== 'scrypt') return false;

  const [, nStr, rStr, pStr, saltHex, hashHex] = parts as [string, string, string, string, string, string];
  const nParam = Number.parseInt(nStr, 10);
  const rParam = Number.parseInt(rStr, 10);
  const pParam = Number.parseInt(pStr, 10);
  if (
    !Number.isFinite(nParam) ||
    !Number.isFinite(rParam) ||
    !Number.isFinite(pParam)
  ) {
    return false;
  }

  const salt = Buffer.from(saltHex, 'hex');
  const expected = Buffer.from(hashHex, 'hex');

  // Sanity-floor the parameters so a malformed stored hash with a pathologically
  // small N / r can't trigger OpenSSL to throw before we get to the false
  // branch. A real hash will always have N ≥ 2^15 here.
  if (nParam < 2 || rParam < 1 || pParam < 1) return false;
  if (salt.length === 0 || expected.length === 0) return false;

  let derived: Buffer;
  try {
    derived = (await scryptAsync(
      password,
      salt,
      expected.length,
      scryptOptions(nParam, rParam, pParam),
    ));
  } catch {
    // OpenSSL refused the params — treat as a non-match instead of surfacing
    // the error. The caller still gets the same false for any unknown stored
    // hash, which is the security-correct outcome.
    return false;
  }

  if (derived.length !== expected.length) return false;
  return timingSafeEqual(derived, expected);
}
