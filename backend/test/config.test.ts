import { describe, it, expect } from 'vitest';
import { loadConfig } from '../src/config.js';

describe('config', () => {
  it('parses a complete valid env', () => {
    const cfg = loadConfig({
      DATABASE_URL: 'postgres://x:y@h:5432/d',
      JWT_SECRET: 'a-secret-of-sufficient-length',
    });

    expect(cfg.nodeEnv).toBe('development');
    expect(cfg.port).toBe(3000);
    expect(cfg.host).toBe('0.0.0.0');
    expect(cfg.jwtTtlSeconds).toBe(86_400);
    expect(cfg.corsOrigins).toEqual(['http://localhost:5173']);
  });

  it('rejects a too-short JWT secret', () => {
    expect(() =>
      loadConfig({ DATABASE_URL: 'postgres://x:y@h:1/d', JWT_SECRET: 'short' }),
    ).toThrow(/JWT_SECRET/);
  });

  it('rejects a missing DATABASE_URL', () => {
    expect(() => loadConfig({ JWT_SECRET: 'a-secret-of-sufficient-length' })).toThrow(
      /DATABASE_URL/,
    );
  });

  it('parses comma-separated CORS origins', () => {
    const cfg = loadConfig({
      DATABASE_URL: 'postgres://x',
      JWT_SECRET: 'a-secret-of-sufficient-length',
      CORS_ORIGINS: 'http://a.test,http://b.test ,  http://c.test',
    });
    expect(cfg.corsOrigins).toEqual(['http://a.test', 'http://b.test', 'http://c.test']);
  });
});