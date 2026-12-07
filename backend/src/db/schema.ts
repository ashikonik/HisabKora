import {
  bigint,
  boolean,
  index,
  integer,
  pgTable,
  primaryKey,
  text,
  timestamp,
  uniqueIndex,
  uuid,
} from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';

/**
 * Postgres schema. Mirrors the Android Room schema in spirit but is NOT
 * the source of truth — the device is. The `clientId` column is the
 * reconciliation key: a transaction keeps its device-generated UUID
 * across sync, so an offline-created row lands with the same id it had
 * on the phone and no client-side bookkeeping is needed.
 */
export const users = pgTable(
  'users',
  {
    id: uuid('id').primaryKey().defaultRandom(),
    email: text('email').notNull(),
    passwordHash: text('password_hash').notNull(),
    displayName: text('display_name'),
    recoveryCodeHash: text('recovery_code_hash'),
    tokenVersion: integer('token_version').notNull().default(1),
    createdAt: timestamp('created_at', { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => ({
    emailIdx: uniqueIndex('users_email_idx').on(t.email),
  }),
);

export const transactions = pgTable(
  'transactions',
  {
    /**
     * Client-generated UUID, produced on the device before the row was ever
     * synced. Primary key rather than a server sequence so offline-created
     * transactions keep their identity.
     */
    id: uuid('id').primaryKey(),
    userId: uuid('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    kind: text('kind').notNull(), // 'INCOME' | 'EXPENSE'
    amountMinor: bigint('amount_minor', { mode: 'bigint' }).notNull(),
    currency: text('currency').notNull().default('BDT'),
    merchant: text('merchant').notNull(),
    category: text('category').notNull().default('UNCATEGORISED'),
    accountTag: text('account_tag').notNull().default('CASH'),
    note: text('note'),
    occurredAt: timestamp('occurred_at', { withTimezone: true }).notNull(),
    source: text('source').notNull().default('MANUAL'), // MANUAL | OCR | SMS
    txnId: text('txn_id'),
    feeMinor: bigint('fee_minor', { mode: 'bigint' }).notNull().default(0n),
    reportedBalanceMinor: bigint('reported_balance_minor', { mode: 'bigint' }),
    needsReview: boolean('needs_review').notNull().default(false),
    deletedAt: timestamp('deleted_at', { withTimezone: true }),
    createdAt: timestamp('created_at', { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp('updated_at', { withTimezone: true }).notNull().defaultNow(),
    syncedAt: timestamp('synced_at', { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => ({
    userOccurredIdx: index('transactions_user_occurred_idx').on(t.userId, t.occurredAt),
    userActiveIdx: index('transactions_user_active_idx').on(t.userId, t.deletedAt),
    userUpdatedIdx: index('transactions_user_updated_idx').on(t.userId, t.updatedAt),
    userSyncedIdx: index('transactions_user_synced_idx').on(t.userId, t.syncedAt, t.id),
  }),
);

export const merchantCategoryRules = pgTable(
  'merchant_category_rules',
  {
    userId: uuid('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    merchantKey: text('merchant_key').notNull(),
    displayMerchant: text('display_merchant').notNull(),
    category: text('category').notNull(),
    updatedAt: timestamp('updated_at', { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => ({
    pk: primaryKey({ columns: [t.userId, t.merchantKey] }),
  }),
);

export const transactionsRelations = relations(transactions, ({ one }) => ({
  user: one(users, { fields: [transactions.userId], references: [users.id] }),
}));

export type UserRow = typeof users.$inferSelect;
export type TransactionRow = typeof transactions.$inferSelect;
export type NewTransactionRow = typeof transactions.$inferInsert;
export type MerchantCategoryRuleRow = typeof merchantCategoryRules.$inferSelect;