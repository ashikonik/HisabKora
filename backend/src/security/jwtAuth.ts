import { eq } from 'drizzle-orm';
import type { FastifyReply, FastifyRequest } from 'fastify';
import type { Database } from '../db/index.js';
import { users } from '../db/schema.js';

export type JwtUserPayload = {
  sub: string;
  email: string;
  ver?: number;
};

/**
 * Verifies the Bearer JWT and ensures `token_version` still matches the
 * user row so password changes/resets revoke older sessions immediately.
 */
export async function verifyAuthenticatedUser(
  db: Database,
  req: FastifyRequest,
  reply: FastifyReply,
): Promise<void> {
  try {
    await req.jwtVerify();
  } catch {
    return reply.code(401).send({ error: 'unauthorized' });
  }

  const payload = req.user as JwtUserPayload | undefined;
  if (!payload?.sub) {
    return reply.code(401).send({ error: 'unauthorized' });
  }

  const [user] = await db
    .select({ tokenVersion: users.tokenVersion })
    .from(users)
    .where(eq(users.id, payload.sub))
    .limit(1);

  if (!user || (payload.ver ?? 1) !== user.tokenVersion) {
    return reply.code(401).send({ error: 'unauthorized' });
  }
}

export function isPgUniqueViolation(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false;
  const code = (err as { code?: unknown; cause?: { code?: unknown } }).code
    ?? (err as { cause?: { code?: unknown } }).cause?.code;
  return code === '23505';
}
