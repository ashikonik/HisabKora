import { drizzle, type PostgresJsDatabase } from 'drizzle-orm/postgres-js';
import postgres from 'postgres';
import type { Config } from '../config.js';
import * as schema from './schema.js';

export type Database = PostgresJsDatabase<typeof schema>;

/**
 * A pool of Postgres connections plus the Drizzle query layer.
 *
 * The pool is created lazily and cached, so importing this module in a
 * unit test that never touches the database does not open sockets.
 */
export function createDatabase(config: Config): {
  db: Database;
  close: () => Promise<void>;
} {
  const sql = postgres(config.databaseUrl, {
    max: 10,
    // Fail fast rather than hanging a request when Postgres is unreachable.
    connect_timeout: 10,
    idle_timeout: 20,
    onnotice: () => {},
  });

  const db = drizzle(sql, { schema });

  return {
    db,
    close: async () => {
      await sql.end({ timeout: 5 });
    },
  };
}