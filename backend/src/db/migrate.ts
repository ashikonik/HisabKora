/**
 * Applies the schema. Idempotent — safe to run on every container start,
 * which is how the Docker entrypoint keeps the database in step with the
 * API image.
 *
 * The DDL itself lives in `ddl.ts` so the integration suite can apply the
 * exact same statements without importing a module with top-level side
 * effects.
 */
import postgres from 'postgres';
import { loadConfig } from '../config.js';
import { applySchema } from './ddl.js';

const config = loadConfig();

const sql = postgres(config.databaseUrl, { max: 1, onnotice: () => {} });

async function main() {
  console.warn('[migrate] applying schema');
  await applySchema(sql);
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
