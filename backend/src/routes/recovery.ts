import type { FastifyInstance } from 'fastify';
import { eq, sql } from 'drizzle-orm';
import { z } from 'zod';
import type { Database } from '../db/index.js';
import { users } from '../db/schema.js';
import { DUMMY_PASSWORD_HASH, hashPassword, verifyPassword } from '../security/password.js';
import { verifyAuthenticatedUser } from '../security/jwtAuth.js';
import {
  generateRecoveryCode,
  hashRecoveryCode,
  verifyRecoveryCode,
} from '../security/recoveryCode.js';

const ResetPasswordSchema = z.object({
  email: z.string().email().max(254).toLowerCase(),
  recoveryCode: z.string().min(8).max(64),
  newPassword: z.string().min(8).max(128),
});

const ChangePasswordSchema = z.object({
  currentPassword: z.string().min(1).max(128),
  newPassword: z.string().min(8).max(128),
});

export async function recoveryRoutes(
  app: FastifyInstance,
  opts: { db: Database },
): Promise<void> {
  const { db } = opts;

  app.post('/api/v1/auth/reset-password', async (req, reply) => {
    const body = ResetPasswordSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }

    const [user] = await db
      .select()
      .from(users)
      .where(eq(users.email, body.data.email))
      .limit(1);

    if (!user?.recoveryCodeHash) {
      await verifyRecoveryCode(body.data.recoveryCode, DUMMY_PASSWORD_HASH);
      return reply.code(401).send({ error: 'invalid_recovery_code' });
    }

    const valid = await verifyRecoveryCode(body.data.recoveryCode, user.recoveryCodeHash);
    if (!valid) {
      return reply.code(401).send({ error: 'invalid_recovery_code' });
    }

    const nextPasswordHash = await hashPassword(body.data.newPassword);
    const nextRecoveryCode = generateRecoveryCode();
    const nextRecoveryHash = await hashRecoveryCode(nextRecoveryCode);

    await db
      .update(users)
      .set({
        passwordHash: nextPasswordHash,
        recoveryCodeHash: nextRecoveryHash,
        tokenVersion: sql`${users.tokenVersion} + 1`,
      })
      .where(eq(users.id, user.id));

    return reply.code(200).send({
      ok: true,
      nextRecoveryCode,
    });
  });

  app.post('/api/v1/auth/regenerate-recovery', async (req, reply) => {
    await verifyAuthenticatedUser(db, req, reply);
    if (reply.sent) return;

    const userId = (req.user as { sub: string }).sub;
    const nextRecoveryCode = generateRecoveryCode();
    const nextRecoveryHash = await hashRecoveryCode(nextRecoveryCode);

    const updated = await db
      .update(users)
      .set({ recoveryCodeHash: nextRecoveryHash })
      .where(eq(users.id, userId))
      .returning({ id: users.id });

    if (updated.length === 0) {
      return reply.code(404).send({ error: 'not_found' });
    }

    return reply.code(200).send({ recoveryCode: nextRecoveryCode });
  });

  app.post('/api/v1/auth/change-password', async (req, reply) => {
    await verifyAuthenticatedUser(db, req, reply);
    if (reply.sent) return;

    const userId = (req.user as { sub: string }).sub;
    const body = ChangePasswordSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }

    const [user] = await db.select().from(users).where(eq(users.id, userId)).limit(1);
    if (!user) {
      return reply.code(404).send({ error: 'not_found' });
    }

    const matches = await verifyPassword(body.data.currentPassword, user.passwordHash);
    if (!matches) {
      return reply.code(401).send({ error: 'invalid_credentials' });
    }

    const newHash = await hashPassword(body.data.newPassword);
    await db
      .update(users)
      .set({
        passwordHash: newHash,
        tokenVersion: sql`${users.tokenVersion} + 1`,
      })
      .where(eq(users.id, userId));

    return reply.code(200).send({ ok: true });
  });
}
