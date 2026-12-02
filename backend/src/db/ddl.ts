/**
 * The schema, as idempotent raw SQL.
 *
 * Kept separate from `migrate.ts` so the integration suite can apply the
 * exact same DDL without importing a module that immediately runs `main()`.
 * Postgres is the only dependency; the tiny `SqlLike` seam keeps this
 * usable with either `postgres` directly or a caller-provided client.
 */
export type SqlLike = {
  unsafe(query: string): Promise<unknown>;
};

export const SCHEMA_STATEMENTS = [
  `
    CREATE TABLE IF NOT EXISTS users (
      id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
      email         TEXT NOT NULL,
      password_hash TEXT NOT NULL,
      display_name  TEXT,
      created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
    );
  `,
  `
    CREATE UNIQUE INDEX IF NOT EXISTS users_email_idx ON users (email);
  `,
  `
    CREATE TABLE IF NOT EXISTS transactions (
      id           UUID PRIMARY KEY,
      user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      kind         TEXT NOT NULL CHECK (kind IN ('INCOME','EXPENSE')),
      amount_minor BIGINT NOT NULL,
      currency     TEXT NOT NULL DEFAULT 'BDT',
      merchant     TEXT NOT NULL,
      note         TEXT,
      occurred_at  TIMESTAMPTZ NOT NULL,
      source       TEXT NOT NULL DEFAULT 'MANUAL',
      deleted_at   TIMESTAMPTZ,
      created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
      updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
    );
  `,
  `
    CREATE INDEX IF NOT EXISTS transactions_user_occurred_idx
      ON transactions (user_id, occurred_at);
  `,
  `
    CREATE INDEX IF NOT EXISTS transactions_user_active_idx
      ON transactions (user_id, deleted_at);
  `,
  `
    CREATE INDEX IF NOT EXISTS transactions_user_updated_idx
      ON transactions (user_id, updated_at);
  `,
  // Repair rows written by the old absolute-amount client. The canonical
  // storage representation is signed (income +, expense −), so a positive
  // expense is provably legacy data rather than a valid row. Idempotent:
  // after the first run every expense is negative and every income is
  // positive, so a second run matches zero rows.
  `
    UPDATE transactions
       SET amount_minor = -ABS(amount_minor)
     WHERE kind = 'EXPENSE' AND amount_minor > 0;
  `,
  `
    UPDATE transactions
       SET amount_minor = ABS(amount_minor)
     WHERE kind = 'INCOME' AND amount_minor < 0;
  `,
];

export async function applySchema(sql: SqlLike): Promise<void> {
  for (const statement of SCHEMA_STATEMENTS) {
    await sql.unsafe(statement);
  }
}
