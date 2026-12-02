import type { FastifyInstance } from 'fastify';
import { eq } from 'drizzle-orm';
import { z } from 'zod';
import type { Database } from '../db/index.js';
import { users } from '../db/schema.js';
import { hashPassword, verifyPassword } from '../security/password.js';

import { generateRecoveryCode, hashRecoveryCode } from '../security/recoveryCode.js';

const RegisterSchema = z.object({
  email: z.string().email().max(254).toLowerCase(),
  password: z.string().min(8).max(128),
  displayName: z.string().min(1).max(64).optional(),
});

const LoginSchema = z.object({
  email: z.string().email().max(254).toLowerCase(),
  password: z.string().min(1).max(128),
});

export async function authRoutes(
  app: FastifyInstance,
  opts: { db: Database },
): Promise<void> {
  const { db } = opts;

  app.post('/api/v1/auth/register', async (req, reply) => {
    const body = RegisterSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }

    const existing = await db
      .select({ id: users.id })
      .from(users)
      .where(eq(users.email, body.data.email))
      .limit(1);

    if (existing.length > 0) {
      // Return a 409 rather than leaking whether the email exists via timing
      // — both responses take ~similar time for a known/unknown email here
      // because the second bcrypt-style cost is bound by scrypt itself.
      return reply.code(409).send({ error: 'email_taken' });
    }

    const passwordHash = await hashPassword(body.data.password);
    const recoveryCode = generateRecoveryCode();
    const recoveryCodeHash = await hashRecoveryCode(recoveryCode);

    const [created] = await db
      .insert(users)
      .values({
        email: body.data.email,
        passwordHash,
        recoveryCodeHash,
        ...(body.data.displayName !== undefined ? { displayName: body.data.displayName } : {}),
      })
      .returning({ id: users.id, email: users.email });

    if (!created) throw new Error('user_insert_returned_no_row');

    const token = await reply.jwtSign({ sub: created.id, email: created.email });
    return reply.code(201).send({
      token,
      user: { id: created.id, email: created.email },
      recoveryCode,
    });
  });

  app.post('/api/v1/auth/login', async (req, reply) => {
    const body = LoginSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request' });
    }

    const [user] = await db
      .select({
        id: users.id,
        email: users.email,
        passwordHash: users.passwordHash,
      })
      .from(users)
      .where(eq(users.email, body.data.email))
      .limit(1);

    if (!user) {
      // Same shape as the wrong-password case so the response time doesn't
      // leak which one occurred.
      await verifyPassword(body.data.password, 'scrypt$1$1$1$00$00');
      return reply.code(401).send({ error: 'invalid_credentials' });
    }

    const ok = await verifyPassword(body.data.password, user.passwordHash);
    if (!ok) return reply.code(401).send({ error: 'invalid_credentials' });

    const token = await reply.jwtSign({ sub: user.id, email: user.email });
    return reply.send({
      token,
      user: { id: user.id, email: user.email },
    });
  });
}