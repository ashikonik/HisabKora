import type { FastifyInstance } from 'fastify';
import { and, asc, eq } from 'drizzle-orm';
import { z } from 'zod';
import type { Database } from '../db/index.js';
import { merchantCategoryRules } from '../db/schema.js';
import {
  normalizeMerchantKey,
  TRANSACTION_CATEGORIES,
  type TransactionCategory,
} from '../domain/category.js';
import { verifyAuthenticatedUser } from '../security/jwtAuth.js';

const UpsertRuleSchema = z.object({
  merchant: z.string().trim().min(1).max(120),
  category: z.enum(TRANSACTION_CATEGORIES),
});

export async function resolveTransactionCategory(
  db: Pick<Database, 'select'>,
  userId: string,
  params: {
    merchant: string;
    kind: 'INCOME' | 'EXPENSE';
    note?: string | null;
    requestedCategory?: TransactionCategory;
  },
  infer: (p: {
    merchant: string;
    kind: 'INCOME' | 'EXPENSE';
    note?: string | null;
  }) => TransactionCategory,
): Promise<TransactionCategory> {
  if (params.requestedCategory && params.requestedCategory !== 'UNCATEGORISED') {
    return params.requestedCategory;
  }
  const key = normalizeMerchantKey(params.merchant);
  if (key.length > 0) {
    const [rule] = await db
      .select({ category: merchantCategoryRules.category })
      .from(merchantCategoryRules)
      .where(
        and(
          eq(merchantCategoryRules.userId, userId),
          eq(merchantCategoryRules.merchantKey, key),
        ),
      )
      .limit(1);
    if (rule) {
      return rule.category as TransactionCategory;
    }
  }
  if (params.requestedCategory === 'UNCATEGORISED') {
    return 'UNCATEGORISED';
  }
  return infer(params);
}

export async function saveMerchantRule(
  db: Database,
  userId: string,
  merchant: string,
  category: TransactionCategory,
): Promise<void> {
  const merchantKey = normalizeMerchantKey(merchant);
  if (!merchantKey) return;
  const now = new Date();
  await db
    .insert(merchantCategoryRules)
    .values({
      userId,
      merchantKey,
      displayMerchant: merchant.trim(),
      category,
      updatedAt: now,
    })
    .onConflictDoUpdate({
      target: [merchantCategoryRules.userId, merchantCategoryRules.merchantKey],
      set: {
        displayMerchant: merchant.trim(),
        category,
        updatedAt: now,
      },
    });
}

export async function categoryRuleRoutes(
  app: FastifyInstance,
  opts: { db: Database },
): Promise<void> {
  const { db } = opts;

  app.addHook('onRequest', async (req, reply) => {
    await verifyAuthenticatedUser(db, req, reply);
  });

  app.get('/api/v1/category-rules', async (req) => {
    const userId = (req.user as { sub: string }).sub;
    const rows = await db
      .select()
      .from(merchantCategoryRules)
      .where(eq(merchantCategoryRules.userId, userId))
      .orderBy(asc(merchantCategoryRules.displayMerchant));

    return {
      rules: rows.map((r) => ({
        merchantKey: r.merchantKey,
        displayMerchant: r.displayMerchant,
        category: r.category,
        updatedAt: r.updatedAt.toISOString(),
      })),
    };
  });

  app.put('/api/v1/category-rules', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const body = UpsertRuleSchema.safeParse(req.body);
    if (!body.success) {
      return reply.code(400).send({ error: 'invalid_request', issues: body.error.issues });
    }
    await saveMerchantRule(db, userId, body.data.merchant, body.data.category);
    return reply.code(200).send({
      merchantKey: normalizeMerchantKey(body.data.merchant),
      displayMerchant: body.data.merchant.trim(),
      category: body.data.category,
    });
  });

  app.delete('/api/v1/category-rules/:merchantKey', async (req, reply) => {
    const userId = (req.user as { sub: string }).sub;
    const { merchantKey } = req.params as { merchantKey: string };
    // Fastify already URL-decodes route parameters once; calling
    // decodeURIComponent again throws URIError when keys contain literal '%'.
    const decodedKey = normalizeMerchantKey(merchantKey);
    const deleted = await db
      .delete(merchantCategoryRules)
      .where(
        and(
          eq(merchantCategoryRules.userId, userId),
          eq(merchantCategoryRules.merchantKey, decodedKey),
        ),
      )
      .returning({ merchantKey: merchantCategoryRules.merchantKey });

    if (deleted.length === 0) {
      return reply.code(404).send({ error: 'not_found' });
    }
    return reply.code(200).send({ deleted: true, merchantKey: decodedKey });
  });
}
