import type { FastifyInstance } from 'fastify';
import { and, asc, desc, eq, gt, inArray, isNull, lte, or } from 'drizzle-orm';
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

/**
 * A tombstone needs only the id. The SQL row is soft-deleted, so the
 * client does not need to retain the full transaction body merely to
 * delete it — which matters because the local Room row is already gone.
 */
const TombstoneSchema = z.object({
  id: z.string().uuid(),
  deleted: z.literal(true),
  updatedAt: z.string().datetime().optional(),
});

const UpsertSchema = TransactionSchema.extend({
  deleted: z.literal(false).optional(),
  updatedAt: z.string().datetime().optional(),
});

const SyncChangeSchema = z.union([TombstoneSchema, UpsertSchema]);

const SyncPushSchema = z.object({
  /**
   * ISO timestamp — the device only sends rows changed since this point.
   * Optional because a first sync has no anchor and the Android client
   * omits null fields (`explicitNulls = false`).
   */
  since: z.string().datetime().nullable().optional(),
  /** Tie-breaker for rows sharing the same `updatedAt` at a page boundary. */
  sinceId: z.string().uuid().nullable().optional(),
  changes: z.array(SyncChangeSchema).max(500),
  /** Optional page size, mainly so the integration suite can exercise paging. */
  limit: z.coerce.number().int().min(1).max(500).default(500),
});

const SyncQuerySchema = z.object({
  since: z.string().datetime().optional(),
  limit: z.coerce.number().int().min(1).max(500).default(200),
});

type ApiChange = z.infer<typeof SyncChangeSchema>;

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

/**
 * The canonical storage sign is derived from `kind`, never trusted from
 * the wire. Old clients sent absolute amounts; the repair migration also
 * fixes rows that already landed that way.
 */
function signedAmountMinor(amountMinor: number, kind: 'INCOME' | 'EXPENSE'): bigint {
  const magnitude = BigInt(Math.abs(amountMinor));
  return kind === 'INCOME' ? magnitude : -magnitude;
}

function changeTimestamp(change: ApiChange, serverNow: Date): Date {
  const requested = change.updatedAt ? new Date(change.updatedAt) : serverNow;
  // Client clocks are untrusted. A timestamp in the future would otherwise
  // win every conflict forever and poison every other device's cursor.
  return requested > serverNow ? serverNow : requested;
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
    const sinceDate = q.data.since ? new Date(q.data.since) : null;

    // The user-facing list hides soft-deleted rows. Sync still includes
    // them so a device that never saw a tombstone can reconcile.
    const rows = await db
      .select()
      .from(transactions)
      .where(
        and(
          eq(transactions.userId, userId),
          isNull(transactions.deletedAt),
          ...(sinceDate ? [gt(transactions.updatedAt, sinceDate)] : []),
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
    const serverNow = new Date();

    for (const change of body.data.changes) {
      const incomingUpdatedAt = changeTimestamp(change, serverNow);

      // Look up by id alone. The primary key is global, so a user who
      // pushes another user's UUID must be rejected before the upsert —
      // filtering this SELECT by userId would hide the collision and let
      // ON CONFLICT reassign ownership.
      const [existing] = await db
        .select({ userId: transactions.userId, updatedAt: transactions.updatedAt })
        .from(transactions)
        .where(eq(transactions.id, change.id))
        .limit(1);

      if (existing && existing.userId !== userId) {
        conflicts.push({ id: change.id, reason: 'id_collision' });
        continue;
      }

      if (existing && existing.updatedAt > incomingUpdatedAt) {
        // The server already knows about this id and has a newer version.
        // Reject the change; the client should re-pull and reconcile.
        conflicts.push({ id: change.id, reason: 'server_newer' });
        continue;
      }

      if (change.deleted === true) {
        // Soft delete — preserve the row for tombstone replay.
        const deleted = await db
          .update(transactions)
          .set({ deletedAt: serverNow, updatedAt: incomingUpdatedAt })
          .where(
            and(
              eq(transactions.userId, userId),
              eq(transactions.id, change.id),
              lte(transactions.updatedAt, incomingUpdatedAt),
            ),
          )
          .returning({ id: transactions.id });
        if (deleted.length === 0 && existing) {
          conflicts.push({ id: change.id, reason: 'server_newer' });
          continue;
        }
        applied.push(change.id);
        continue;
      }

      // Last-write-wins on merchant/note/amount/occurredAt using the
      // client-provided updatedAt. A future slice adds field-level conflict
      // resolution; for now the server accepts a change that is at least as
      // new as the copy it holds. `setWhere` is the guard on DO UPDATE —
      // `targetWhere` only narrows the conflict target.
      const occurredAt = new Date(change.occurredAt);
      const written = await db
        .insert(transactions)
        .values({
          id: change.id,
          userId,
          kind: change.kind,
          amountMinor: signedAmountMinor(change.amountMinor, change.kind),
          currency: change.currency,
          merchant: change.merchant,
          note: change.note ?? null,
          occurredAt,
          updatedAt: incomingUpdatedAt,
        })
        .onConflictDoUpdate({
          target: transactions.id,
          setWhere: and(
            eq(transactions.userId, userId),
            lte(transactions.updatedAt, incomingUpdatedAt),
          ),
          set: {
            kind: change.kind,
            amountMinor: signedAmountMinor(change.amountMinor, change.kind),
            currency: change.currency,
            merchant: change.merchant,
            note: change.note ?? null,
            occurredAt,
            deletedAt: null,
            updatedAt: incomingUpdatedAt,
          },
        })
        .returning({ id: transactions.id });

      if (written.length === 0) {
        conflicts.push({ id: change.id, reason: 'server_newer' });
        continue;
      }
      applied.push(change.id);
    }

    // Reply with rows the client may not yet know about. Filtering happens
    // in SQL *before* the limit; otherwise 500 old rows can crowd out the
    // one changed row the device actually needs.
    const rawSince = body.data.since ? new Date(body.data.since) : null;
    const sinceDate = rawSince && rawSince > serverNow ? serverNow : rawSince;
    const sinceId = body.data.sinceId ?? null;
    const afterCursor = sinceDate
      ? sinceId
        ? or(
            gt(transactions.updatedAt, sinceDate),
            and(
              eq(transactions.updatedAt, sinceDate),
              gt(transactions.id, sinceId),
            ),
          )
        : gt(transactions.updatedAt, sinceDate)
      : undefined;

    const remoteRows = await db
      .select()
      .from(transactions)
      .where(
        and(
          eq(transactions.userId, userId),
          ...(afterCursor ? [afterCursor] : []),
        ),
      )
      // Ascending so a truncated page advances the cursor monotonically.
      // Tombstones are included deliberately: a device that has never seen
      // the row still needs the delete to converge.
      .orderBy(asc(transactions.updatedAt), asc(transactions.id))
      .limit(body.data.limit);

    // A conflict is only actionable if the client receives the server's
    // winning row. It may predate the client's `since` cursor, so append it
    // explicitly rather than relying on the page query to include it.
    const conflictIds = conflicts.map((c) => c.id);
    const conflictRows = conflictIds.length > 0
      ? await db
          .select()
          .from(transactions)
          .where(
            and(
              eq(transactions.userId, userId),
              inArray(transactions.id, conflictIds),
            ),
          )
      : [];
    const returnedIds = new Set(remoteRows.map((row) => row.id));
    const responseRows = [
      ...remoteRows,
      ...conflictRows.filter((row) => !returnedIds.has(row.id)),
    ];

    // The continuation cursor is the composite `(updatedAt, id)` of the
    // last row in the page. A timestamp alone would permanently skip rows
    // that share a millisecond with the page boundary.
    const last = remoteRows.length > 0
      ? remoteRows[remoteRows.length - 1]!
      : null;
    const serverTime = last?.updatedAt ?? sinceDate ?? serverNow;
    const serverId = last?.id ?? sinceId;

    return reply.code(200).send({
      applied,
      conflicts,
      transactions: responseRows.map(toApi),
      serverTime: serverTime.toISOString(),
      serverId,
    });
  });
}
