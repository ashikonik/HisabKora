import crypto from 'node:crypto';
import type { FastifyInstance } from 'fastify';
import {
  and,
  asc,
  desc,
  eq,
  gt,
  gte,
  ilike,
  inArray,
  isNull,
  lte,
  or,
} from 'drizzle-orm';
import { z } from 'zod';
import type { Database } from '../db/index.js';
import { transactions, type TransactionRow } from '../db/schema.js';
import {
  ACCOUNT_TAGS,
  inferCategory,
  TRANSACTION_CATEGORIES,
  TRANSACTION_SOURCES,
} from '../domain/category.js';
import { resolveTransactionCategory, saveMerchantRule } from './categoryRules.js';
import { isPgUniqueViolation, verifyAuthenticatedUser } from '../security/jwtAuth.js';

const SafeSignedInt = z
  .number()
  .int()
  .min(-Number.MAX_SAFE_INTEGER)
  .max(Number.MAX_SAFE_INTEGER);

const TransactionWireFields = {
  kind: z.enum(['INCOME', 'EXPENSE']),
  amountMinor: SafeSignedInt,
  currency: z.string().length(3).default('BDT'),
  merchant: z.string().trim().min(1).max(120),
  category: z.enum(TRANSACTION_CATEGORIES).optional(),
  accountTag: z.enum(ACCOUNT_TAGS).default('CASH'),
  note: z.string().max(500).nullable().optional(),
  occurredAt: z.string().datetime(),
  source: z.enum(TRANSACTION_SOURCES).default('MANUAL'),
  txnId: z.string().max(120).nullable().optional(),
  feeMinor: z.number().int().min(0).max(Number.MAX_SAFE_INTEGER).default(0),
  reportedBalanceMinor: SafeSignedInt.nullable().optional(),
  needsReview: z.boolean().default(false),
};

const TransactionSchema = z.object({
  id: z.string().uuid(),
  ...TransactionWireFields,
});

const CreateTransactionSchema = z.object({
  id: z.string().uuid().optional(),
  ...TransactionWireFields,
});

const CreateWithRuleSchema = CreateTransactionSchema.extend({
  rememberCategory: z.boolean().default(false),
});

const PatchTransactionSchema = z.object({
  kind: z.enum(['INCOME', 'EXPENSE']).optional(),
  amountMinor: SafeSignedInt.optional(),
  currency: z.string().length(3).optional(),
  merchant: z.string().trim().min(1).max(120).optional(),
  category: z.enum(TRANSACTION_CATEGORIES).optional(),
  accountTag: z.enum(ACCOUNT_TAGS).optional(),
  note: z.string().max(500).nullable().optional(),
  occurredAt: z.string().datetime().optional(),
  needsReview: z.boolean().optional(),
  rememberCategory: z.boolean().default(false),
});

const IdParamSchema = z.object({
  id: z.string().uuid(),
});

const TombstoneSchema = z.object({
  id: z.string().uuid(),
  deleted: z.literal(true),
  updatedAt: z.string().datetime().optional(),
});

const UpsertSchema = TransactionSchema.extend({
  amountMinor: SafeSignedInt.refine((v) => v !== 0, 'amountMinor must be non-zero'),
  deleted: z.literal(false).optional(),
  updatedAt: z.string().datetime().optional(),
});

const SyncChangeSchema = z.union([TombstoneSchema, UpsertSchema]);

const SyncPushSchema = z.object({
  since: z.string().datetime().nullable().optional(),
  sinceId: z.string().uuid().nullable().optional(),
  changes: z.array(SyncChangeSchema).max(500),
  limit: z.coerce.number().int().min(1).max(500).default(500),
});

const ListQuerySchema = z.object({
  since: z.string().datetime().optional(),
  category: z.enum(TRANSACTION_CATEGORIES).optional(),
  accountTag: z.enum(ACCOUNT_TAGS).optional(),
  source: z.enum(TRANSACTION_SOURCES).optional(),
  needsReview: z.enum(['true', 'false']).optional(),
  from: z.string().datetime().optional(),
  to: z.string().datetime().optional(),
  q: z.string().max(120).optional(),
  limit: z.coerce.number().int().min(1).max(500).default(200),
  offset: z.coerce.number().int().min(0).default(0),
});

type ApiChange = z.infer<typeof SyncChangeSchema>;

function toApi(row: TransactionRow) {
  return {
    id: row.id,
    kind: row.kind as 'INCOME' | 'EXPENSE',
    amountMinor: Number(row.amountMinor),
    currency: row.currency,
    merchant: row.merchant,
    category: row.category,
    accountTag: row.accountTag,
    note: row.note,
    occurredAt: row.occurredAt.toISOString(),
    source: row.source,
    txnId: row.txnId,
    feeMinor: Number(row.feeMinor),
    reportedBalanceMinor:
      row.reportedBalanceMinor !== null ? Number(row.reportedBalanceMinor) : null,
    needsReview: row.needsReview,
    updatedAt: row.updatedAt.toISOString(),
    deleted: row.deletedAt !== null,
  };
}

function signedAmountMinor(amountMinor: number | bigint, kind: 'INCOME' | 'EXPENSE'): bigint {
  const magnitude =
    typeof amountMinor === 'bigint'
      ? amountMinor < 0n
        ? -amountMinor
        : amountMinor
      : BigInt(Math.abs(amountMinor));
  return kind === 'INCOME' ? magnitude : -magnitude;
}

function escapeIlikePattern(raw: string): string {
  return raw.replace(/[\\%_]/g, '\\$&');
}

function changeTimestamp(change: ApiChange, serverNow: Date): Date {
  const requested = change.updatedAt ? new Date(change.updatedAt) : serverNow;
  return requested > serverNow ? serverNow : requested;
}

export async function transactionRoutes(
  app: FastifyInstance,
  opts: { db: Database },
): Promise<void> {
  const { db } = opts;

  app.addHook('onRequest', async (req, reply) => {
    if (req.url === '/api/v1/health') return;
    await verifyAuthenticatedUser(db, req, reply);
  });

  app.get('/api/v1/transactions', async (req, reply) => {
    const q = ListQuerySchema.safeParse(req.query);
    if (!q.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: q.error.issues });
    }

    const userId = (req.user as { sub: string }).sub;
    const escapedQuery = q.data.q && q.data.q.trim().length > 0
      ? escapeIlikePattern(q.data.q.trim())
      : null;
    const filters = [
      eq(transactions.userId, userId),
      isNull(transactions.deletedAt),
      ...(q.data.since ? [gt(transactions.syncedAt, new Date(q.data.since))] : []),
      ...(q.data.category ? [eq(transactions.category, q.data.category)] : []),
      ...(q.data.accountTag ? [eq(transactions.accountTag, q.data.accountTag)] : []),
      ...(q.data.source ? [eq(transactions.source, q.data.source)] : []),
      ...(q.data.needsReview !== undefined
        ? [eq(transactions.needsReview, q.data.needsReview === 'true')]
        : []),
      ...(q.data.from ? [gte(transactions.occurredAt, new Date(q.data.from))] : []),
      ...(q.data.to ? [lte(transactions.occurredAt, new Date(q.data.to))] : []),
      ...(escapedQuery !== null
        ? [
            or(
              ilike(transactions.merchant, `%${escapedQuery}%`),
              ilike(transactions.note, `%${escapedQuery}%`),
            ),
          ]
        : []),
    ];

    const rows = await db
      .select()
      .from(transactions)
      .where(and(...filters))
      .orderBy(desc(transactions.occurredAt), desc(transactions.id))
      .limit(q.data.limit)
      .offset(q.data.offset);

    return {
      transactions: rows.map(toApi),
      serverTime: new Date().toISOString(),
    };
  });

  app.post('/api/v1/transactions', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const body = CreateWithRuleSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }
    if (body.data.amountMinor === 0) {
      return reply.code(400).send({ error: 'invalid_request', message: 'amountMinor must be non-zero' });
    }

    const id = body.data.id ?? crypto.randomUUID();
    const [existing] = await db
      .select({ id: transactions.id })
      .from(transactions)
      .where(eq(transactions.id, id))
      .limit(1);
    if (existing) {
      return reply.code(409).send({ error: 'id_collision' });
    }

    const category = await resolveTransactionCategory(
      db,
      userId,
      {
        merchant: body.data.merchant,
        kind: body.data.kind,
        note: body.data.note,
        requestedCategory: body.data.category,
      },
      inferCategory,
    );

    const now = new Date();
    let created: TransactionRow | undefined;
    try {
      [created] = await db
        .insert(transactions)
        .values({
          id,
          userId,
          kind: body.data.kind,
          amountMinor: signedAmountMinor(body.data.amountMinor, body.data.kind),
          currency: body.data.currency,
          merchant: body.data.merchant.trim(),
          category,
          accountTag: body.data.accountTag,
          note: body.data.note?.trim() || null,
          occurredAt: new Date(body.data.occurredAt),
          source: body.data.source,
          txnId: body.data.txnId ?? null,
          feeMinor: BigInt(body.data.feeMinor),
          reportedBalanceMinor:
            body.data.reportedBalanceMinor !== undefined && body.data.reportedBalanceMinor !== null
              ? BigInt(body.data.reportedBalanceMinor)
              : null,
          needsReview: body.data.needsReview,
          updatedAt: now,
          syncedAt: now,
        })
        .returning();
    } catch (err) {
      if (isPgUniqueViolation(err)) {
        return reply.code(409).send({ error: 'id_collision' });
      }
      throw err;
    }

    if (!created) throw new Error('transaction_insert_failed');

    if (body.data.rememberCategory && category !== 'UNCATEGORISED') {
      await saveMerchantRule(db, userId, body.data.merchant, category);
    }

    return reply.code(201).send({ transaction: toApi(created) });
  });

  app.patch('/api/v1/transactions/:id', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const params = IdParamSchema.safeParse(req.params);
    if (!params.success) {
      return reply.code(400).send({ error: 'invalid_id' });
    }
    const body = PatchTransactionSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }

    const [current] = await db
      .select()
      .from(transactions)
      .where(
        and(
          eq(transactions.id, params.data.id),
          eq(transactions.userId, userId),
          isNull(transactions.deletedAt),
        ),
      )
      .limit(1);

    if (!current) {
      return reply.code(404).send({ error: 'not_found' });
    }

    const nextKind = (body.data.kind ?? current.kind) as 'INCOME' | 'EXPENSE';
    const nextAmount =
      body.data.amountMinor !== undefined
        ? signedAmountMinor(body.data.amountMinor, nextKind)
        : signedAmountMinor(current.amountMinor, nextKind);
    if (nextAmount === 0n) {
      return reply.code(400).send({ error: 'invalid_request', message: 'amountMinor must be non-zero' });
    }

    const nextMerchant = body.data.merchant?.trim() ?? current.merchant;
    const nextCategory = body.data.category ?? current.category;
    const now = new Date();

    const [updated] = await db
      .update(transactions)
      .set({
        kind: nextKind,
        amountMinor: nextAmount,
        currency: body.data.currency ?? current.currency,
        merchant: nextMerchant,
        category: nextCategory,
        accountTag: body.data.accountTag ?? current.accountTag,
        note: body.data.note !== undefined ? (body.data.note?.trim() || null) : current.note,
        occurredAt: body.data.occurredAt ? new Date(body.data.occurredAt) : current.occurredAt,
        needsReview: body.data.needsReview ?? current.needsReview,
        updatedAt: now,
        syncedAt: now,
      })
      .where(
        and(
          eq(transactions.id, params.data.id),
          eq(transactions.userId, userId),
          isNull(transactions.deletedAt),
        ),
      )
      .returning();

    if (!updated) {
      return reply.code(404).send({ error: 'not_found' });
    }

    if (body.data.rememberCategory && nextCategory !== 'UNCATEGORISED') {
      await saveMerchantRule(
        db,
        userId,
        nextMerchant,
        nextCategory as (typeof TRANSACTION_CATEGORIES)[number],
      );
    }

    return reply.code(200).send({ transaction: toApi(updated) });
  });

  app.delete('/api/v1/transactions/:id', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const params = IdParamSchema.safeParse(req.params);
    if (!params.success) {
      return reply.code(400).send({ error: 'invalid_id' });
    }

    const now = new Date();
    const deleted = await db
      .update(transactions)
      .set({ deletedAt: now, updatedAt: now, syncedAt: now })
      .where(
        and(
          eq(transactions.id, params.data.id),
          eq(transactions.userId, userId),
          isNull(transactions.deletedAt),
        ),
      )
      .returning({ id: transactions.id });

    if (deleted.length === 0) {
      return reply.code(404).send({ error: 'not_found' });
    }

    return reply.code(200).send({ deleted: true, id: params.data.id });
  });

  app.post('/api/v1/transactions/sync', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const body = SyncPushSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }

    const serverNow = new Date();
    const { applied, conflicts } = await db.transaction(async (tx) => {
      const batchApplied: string[] = [];
      const batchConflicts: { id: string; reason: string }[] = [];

      for (const change of body.data.changes) {
        const incomingUpdatedAt = changeTimestamp(change, serverNow);

        const [existing] = await tx
          .select({
            userId: transactions.userId,
            updatedAt: transactions.updatedAt,
            deletedAt: transactions.deletedAt,
          })
          .from(transactions)
          .where(eq(transactions.id, change.id))
          .limit(1);

        if (existing && existing.userId !== userId) {
          batchConflicts.push({ id: change.id, reason: 'id_collision' });
          continue;
        }

        if (existing && existing.updatedAt > incomingUpdatedAt) {
          batchConflicts.push({ id: change.id, reason: 'server_newer' });
          continue;
        }

        if (change.deleted === true) {
          if (!existing) {
            // Device deleted an offline-only transaction before ever syncing it;
            // acknowledge as applied so its local sync_state drains cleanly.
            batchApplied.push(change.id);
            continue;
          }
          const deleted = await tx
            .update(transactions)
            .set({
              deletedAt: serverNow,
              updatedAt: incomingUpdatedAt,
              syncedAt: serverNow,
            })
            .where(
              and(
                eq(transactions.userId, userId),
                eq(transactions.id, change.id),
                lte(transactions.updatedAt, incomingUpdatedAt),
              ),
            )
            .returning({ id: transactions.id });
          if (deleted.length === 0) {
            batchConflicts.push({ id: change.id, reason: 'server_newer' });
            continue;
          }
          batchApplied.push(change.id);
          continue;
        }

        // Prevent offline pre-delete edits from resurrecting a deleted row unless
        // the edit clearly happened after the deletion timestamp.
        if (existing?.deletedAt && existing.updatedAt >= incomingUpdatedAt) {
          batchConflicts.push({ id: change.id, reason: 'server_newer' });
          continue;
        }

        const trimmedMerchant = change.merchant.trim();
        const cleanNote = change.note?.trim() || null;
        const category = await resolveTransactionCategory(
          tx,
          userId,
          {
            merchant: trimmedMerchant,
            kind: change.kind,
            note: cleanNote,
            requestedCategory: change.category,
          },
          inferCategory,
        );

        const occurredAt = new Date(change.occurredAt);
        const reportedBalance =
          change.reportedBalanceMinor !== undefined && change.reportedBalanceMinor !== null
            ? BigInt(change.reportedBalanceMinor)
            : null;

        const written = await tx
          .insert(transactions)
          .values({
            id: change.id,
            userId,
            kind: change.kind,
            amountMinor: signedAmountMinor(change.amountMinor, change.kind),
            currency: change.currency,
            merchant: trimmedMerchant,
            category,
            accountTag: change.accountTag,
            note: cleanNote,
            occurredAt,
            source: change.source,
            txnId: change.txnId ?? null,
            feeMinor: BigInt(change.feeMinor),
            reportedBalanceMinor: reportedBalance,
            needsReview: change.needsReview,
            updatedAt: incomingUpdatedAt,
            syncedAt: serverNow,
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
              merchant: trimmedMerchant,
              category,
              accountTag: change.accountTag,
              note: cleanNote,
              occurredAt,
              source: change.source,
              txnId: change.txnId ?? null,
              feeMinor: BigInt(change.feeMinor),
              reportedBalanceMinor: reportedBalance,
              needsReview: change.needsReview,
              deletedAt: null,
              updatedAt: incomingUpdatedAt,
              syncedAt: serverNow,
            },
          })
          .returning({ id: transactions.id });

        if (written.length === 0) {
          batchConflicts.push({ id: change.id, reason: 'server_newer' });
          continue;
        }
        batchApplied.push(change.id);
      }

      return { applied: batchApplied, conflicts: batchConflicts };
    });

    const rawSince = body.data.since ? new Date(body.data.since) : null;
    const sinceDate = rawSince && rawSince > serverNow ? serverNow : rawSince;
    const sinceId = body.data.sinceId ?? null;
    const afterCursor = sinceDate
      ? sinceId
        ? or(
            gt(transactions.syncedAt, sinceDate),
            and(
              eq(transactions.syncedAt, sinceDate),
              gt(transactions.id, sinceId),
            ),
          )
        : gt(transactions.syncedAt, sinceDate)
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
      .orderBy(asc(transactions.syncedAt), asc(transactions.id))
      .limit(body.data.limit);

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

    const last = remoteRows.length > 0
      ? remoteRows[remoteRows.length - 1]!
      : null;
    const serverTime = last?.syncedAt ?? sinceDate ?? serverNow;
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
