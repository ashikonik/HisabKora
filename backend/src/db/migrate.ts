/**
 * Applies the schema. Idempotent — safe to run on every container start,
 * which is how the Docker entrypoint keeps the database in step with the
 * API image.
 *
 * Deliberately executes raw DDL rather than a migration library: for a
 * young schema this keeps the migration history legible in one file, and
 * Drizzle's typed query builder is not a DDL tool. If the schema starts
 * evolving in place (rather than by adding slices), swap in drizzle-kit's
 * migrator here.
 */
import postgres from 'postgres';
import { loadConfig } from '../config.js';

const config = loadConfig();

const sql = postgres(config.databaseUrl, { max: 1, onnotice: () => {} });

async function main() {
  console.warn('[migrate] applying schema');

  await sql.unsafe(`
    CREATE TABLE IF NOT EXISTS users (
      id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
      email         TEXT NOT NULL,
      password_hash TEXT NOT NULL,
      display_name  TEXT,
      created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
    );
  `);

  await sql.unsafe(`
    CREATE UNIQUE INDEX IF NOT EXISTS users_email_idx ON users (email);
  `);

  await sql.unsafe(`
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
  `);

  await sql.unsafe(`
    CREATE INDEX IF NOT EXISTS transactions_user_occurred_idx
      ON transactions (user_id, occurred_at);
  `);

  await sql.unsafe(`
    CREATE INDEX IF NOT EXISTS transactions_user_active_idx
      ON transactions (user_id, deleted_at);
  `);

  console.warn('[migrate] done');
}

main()
  .catch((err) => {
    console.error('[migrate] failed:', err);
    process.exit(1);
  })
  .finally(async () => {
    await sql.end({ timeout: 5 });
  });