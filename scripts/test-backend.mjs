import { existsSync, readFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const envFile = resolve(root, 'infra', '.env');

function loadDotEnv(path) {
  const vars = {};
  if (!existsSync(path)) return vars;
  for (const rawLine of readFileSync(path, 'utf8').split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) continue;
    const eq = line.indexOf('=');
    if (eq <= 0) continue;
    vars[line.slice(0, eq).trim()] = line.slice(eq + 1).trim();
  }
  return vars;
}

const fileVars = loadDotEnv(envFile);
const user = process.env.POSTGRES_USER ?? fileVars.POSTGRES_USER ?? 'hisabkora';
const pass = process.env.POSTGRES_PASSWORD ?? fileVars.POSTGRES_PASSWORD ?? 'hisabkora';
const port = process.env.HOST_PG_PORT ?? fileVars.HOST_PG_PORT ?? '55432';
const databaseUrl =
  process.env.DATABASE_URL ??
  `postgres://${encodeURIComponent(user)}:${encodeURIComponent(pass)}@localhost:${port}/hisabkora_test`;

const result = spawnSync('npm', ['--prefix', 'backend', 'run', 'test'], {
  cwd: root,
  stdio: 'inherit',
  env: { ...process.env, DATABASE_URL: databaseUrl },
});

process.exit(result.status ?? 1);
