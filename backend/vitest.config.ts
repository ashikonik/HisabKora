import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    include: ['test/**/*.test.ts'],
    environment: 'node',
    // Integration tests talk to a real Postgres (via docker compose); give
    // them room to migrate and connect on a cold container.
    testTimeout: 30_000,
    hookTimeout: 30_000,
    // Postgres-backed suites share one database — run files serially so
    // they don't race on schema setup and table truncation.
    pool: 'forks',
    poolOptions: { forks: { singleFork: true } },
  },
});