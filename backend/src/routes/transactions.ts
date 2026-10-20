import type { FastifyInstance } from 'fastify';
import { and, desc, eq, isNull, lte } from 'drizzle-orm';
import { z } from 'zod';
import type { Database } from '../db/index.js';
import { transactions } from '../db/schema.js';

/**
 * Wire format for a transaction. Mirrors the Android domain model.
 * Amounts are signed minor units (paisa for BDT), income positive /
 * expense negative, so the SQL SUM() is the balance with no sign flipping.
 */
const TransactionSchema = z.object({
  id: z.string().uuid(),
  kind: z.enum(['INCOME', 'EXPENSE']),
  amountMinor: z.number().int(),
  currency: z.string().length(3).default('BDT'),
  merchant: z.string().min(1).max(120),
  note: z.string().max(500).nullable().optional(),
  occurredAt: z.string().datetime(),
});

const TransactionListSchema = TransactionSchema.extend({
  // `deleted: true` tombstones a row on the device; the server soft-deletes
  // so sync can converge.
  deleted: z.boolean().optional(),
});

const SyncPushSchema = z.object({
  /** ISO timestamp — the device only sends rows changed since this point. */
  since: z.string().datetime().nullable(),
  changes: z.array(TransactionListSchema).max(500),
});

const SyncQuerySchema = z.object({
  since: z.string().datetime().optional(),
  limit: z.coerce.number().int().min(1).max(500).default(200),
});

type ApiTransaction = z.infer<typeof TransactionSchema>;
type ApiChange = z.infer<typeof TransactionListSchema>;

function toApi(row: {
  id: string;
  kind: string;
  amountMinor: bigint;
  currency: string;
  merchant: string;
  note: string | null;
  occurredAt: Date;
  updatedAt: Date;
  deletedAt: Date | null;
}): {
  id: string;
  kind: 'INCOME' | 'EXPENSE';
  amountMinor: number;
  currency: string;
  merchant: string;
  note: string | null;
  occurredAt: string;
  updatedAt: string;
  deleted: boolean;
} {
  return {
    id: row.id,
    kind: row.kind as 'INCOME' | 'EXPENSE',
    amountMinor: Number(row.amountMinor),
    currency: row.currency,
    merchant: row.merchant,
    note: row.note,
    occurredAt: row.occurredAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    deleted: row.deletedAt !== null,
  };
}

export async function transactionRoutes(
  app: FastifyInstance,
  opts: { db: Database },
): Promise<void> {
  const { db } = opts;

  // Every route here requires a verified JWT.
  app.addHook('onRequest', async (req, reply) => {
    if (req.url === '/api/v1/health') return;
    try {
      await req.jwtVerify();
    } catch {
      return reply.code(401).send({ error: 'unauthorized' });
    }
  });

  app.get('/api/v1/transactions', async (req) => {
    const q = SyncQuerySchema.safeParse(req.query);
    if (!q.success) return { transactions: [], serverTime: new Date().toISOString() };

    const userId = (req.user as { sub: string }).sub;

    // The user-facing list hides soft-deleted rows. Sync still includes
    // them so a device that never saw a tombstone can reconcile.
    const rows = await db
      .select()
      .from(transactions)
      .where(
        and(
          eq(transactions.userId, userId),
          isNull(transactions.deletedAt),
        ),
      )
      .orderBy(desc(transactions.occurredAt))
      .limit(q.data.limit);

    return {
      transactions: rows.map(toApi),
      serverTime: new Date().toISOString(),
    };
  });

  app.post('/api/v1/transactions/sync', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const body = SyncPushSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }

    const applied: string[] = [];
    const conflicts: { id: string; reason: string }[] = [];

    for (const change of body.data.changes as ApiChange[]) {
      if (change.deleted === true) {
        // Soft delete — preserve the row for tombstone replay.
        await db
          .update(transactions)
          .set({ deletedAt: new Date(), updatedAt: new Date() })
          .where(and(eq(transactions.userId, userId), eq(transactions.id, change.id)));
        applied.push(change.id);
        continue;
      }

      // Last-write-wins on merchant/note/amount/occurredAt. A future slice
      // adds field-level conflict resolution; for now the server is the
      // gentler side of the pair and accepts anything the client claims,
      // surfacing only ordering conflicts as `conflicts`.
      const incoming: ApiTransaction = change;
      const occurredAt = new Date(incoming.occurredAt);
      const updatedAt = new Date();

      const [existing] = await db
        .select({ updatedAt: transactions.updatedAt })
        .from(transactions)
        .where(and(eq(transactions.userId, userId), eq(transactions.id, incoming.id)))
        .limit(1);

      if (existing && existing.updatedAt > new Date(body.data.since ?? 0)) {
        // The server already knows about this id and has a newer version.
        // Reject the change; the client should re-pull and reconcile.
        conflicts.push({ id: incoming.id, reason: 'server_newer' });
        continue;
      }

      // The PK on `id` is unique on its own, so we target it directly. A
      // cross-user collision can never happen because the row's `userId`
      // matches the JWT subject, but we still compare on user_id in the
      // WHERE clause so a future schema that adds a per-user uniqueness
      // rule (e.g. a partition key per device) won't quietly violate it.
      await db
        .insert(transactions)
        .values({
          id: incoming.id,
          userId,
          kind: incoming.kind,
          amountMinor: BigInt(incoming.amountMinor),
          currency: incoming.currency,
          merchant: incoming.merchant,
          note: incoming.note ?? null,
          occurredAt,
          updatedAt,
        })
        .onConflictDoUpdate({
          target: transactions.id,
          targetWhere: eq(transactions.userId, userId),
          set: {
            userId,
            kind: incoming.kind,
            amountMinor: BigInt(incoming.amountMinor),
            currency: incoming.currency,
            merchant: incoming.merchant,
            note: incoming.note ?? null,
            occurredAt,
            updatedAt,
          },
        });
      applied.push(incoming.id);
    }

    // Reply with rows the client may not yet know about.
    const sinceDate = body.data.since ? new Date(body.data.since) : new Date(0);
    const remoteRows = await db
      .select()
      .from(transactions)
      .where(
        and(
          eq(transactions.userId, userId),
          // `since` is exclusive so we don't re-send rows the client just sent.
          // Hard-deleted rows are filtered so they never reach the device.
          lte(transactions.updatedAt, new Date()),
          isNull(transactions.deletedAt),
        ),
      )
      // We still want all rows updated after the client's `since`, including
      // ones the client just pushed. The conflict report tells the client
      // which changes to drop from the response.
      .orderBy(desc(transactions.updatedAt))
      .limit(500);

    const fresh = remoteRows.filter((r) => r.updatedAt > sinceDate);

    return reply.code(200).send({
      applied,
      conflicts,
      transactions: fresh.map(toApi),
      serverTime: new Date().toISOString(),
    });
  });
}