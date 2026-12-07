import Fastify, { type FastifyInstance } from 'fastify';
import cors from '@fastify/cors';
import jwt from '@fastify/jwt';
import sensible from '@fastify/sensible';
import { createRequire } from 'node:module';
import type { Config } from './config.js';
import { createDatabase, type Database } from './db/index.js';
import { authRoutes } from './routes/auth.js';
import { categoryRuleRoutes } from './routes/categoryRules.js';
import { recoveryRoutes } from './routes/recovery.js';
import { transactionRoutes } from './routes/transactions.js';

const require = createRequire(import.meta.url);

/**
 * Returns true when the `pino-pretty` package is reachable. We resolve
 * it dynamically so the prod image (which prunes dev-deps) doesn't
 * crash trying to load an absent transport at startup.
 */
function hasPinoPretty(): boolean {
  try {
    require.resolve('pino-pretty');
    return true;
  } catch {
    return false;
  }
}

export type BuildOpts = {
  config: Config;
  db: Database;
  log?: boolean;
};

export async function buildApp({ config, db, log = false }: BuildOpts): Promise<FastifyInstance> {
  // In dev (NODE_ENV !== 'production') we use pino-pretty if it's
  // installed — keeps local output readable. In prod the runtime image
  // has dev-deps pruned, so we always fall back to raw pino JSON, which
  // is what container log collectors want anyway.
  const usePretty =
    log && config.nodeEnv !== 'production' && hasPinoPretty();
  const app = Fastify({
    logger: log
      ? usePretty
        ? { level: config.logLevel, transport: { target: 'pino-pretty' } }
        : { level: config.logLevel }
      : false,
    disableRequestLogging: !log,
    trustProxy: true,
  });

  await app.register(sensible);
  await app.register(cors, {
    origin: (origin, cb) => {
      if (origin === undefined) {
        cb(null, true);
        return;
      }
      if (config.corsOrigins.includes('*') || config.corsOrigins.includes(origin)) {
        cb(null, true);
        return;
      }
      cb(null, false);
    },
    credentials: true,
  });

  await app.register(jwt, {
    secret: config.jwtSecret,
    sign: { expiresIn: config.jwtTtlSeconds },
  });

  if (config.nodeEnv !== 'test') {
    const windowMs = 60_000;
    const maxHits = 30;
    const buckets = new Map<string, number[]>();
    const guarded = new Set([
      '/api/v1/auth/login',
      '/api/v1/auth/register',
      '/api/v1/auth/reset-password',
    ]);
    app.addHook('onRequest', async (req, reply) => {
      const path = req.url.split('?')[0] ?? req.url;
      if (!guarded.has(path)) return;
      const now = Date.now();
      const key = `${req.ip}:${path}`;
      const hits = (buckets.get(key) ?? []).filter((t) => now - t < windowMs);
      if (hits.length >= maxHits) {
        return reply.code(429).send({ error: 'rate_limited' });
      }
      hits.push(now);
      buckets.set(key, hits);
    });
  }

  app.get('/api/v1/health', async () => ({
    status: 'ok',
    ok: true,
    time: new Date().toISOString(),
  }));

  await app.register(authRoutes, { db, prefix: '' });
  await app.register(recoveryRoutes, { db, prefix: '' });
  await app.register(transactionRoutes, { db, prefix: '' });
  await app.register(categoryRuleRoutes, { db, prefix: '' });

  return app;
}

export async function runServer(config: Config): Promise<void> {
  const { db, close } = createDatabase(config);
  const app = await buildApp({ config, db, log: true });

  try {
    await app.listen({ port: config.port, host: config.host });
  } catch (err) {
    app.log.error(err);
    await close();
    process.exit(1);
  }

  for (const signal of ['SIGINT', 'SIGTERM'] as const) {
    process.once(signal, async () => {
      app.log.info(`Received ${signal}, shutting down`);
      await app.close();
      await close();
      process.exit(0);
    });
  }
}
