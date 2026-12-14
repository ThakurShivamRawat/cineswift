import { PassThrough } from 'node:stream';
import { describe, expect, it } from 'vitest';
import { parseEnv } from '../../src/config/env.js';
import { createLogger } from '../../src/config/logger.js';

describe('Environment & Secret Validation', () => {
  const validRawEnv = {
    NODE_ENV: 'development',
    PORT: '8081',
    MONGO_URI: 'mongodb://127.0.0.1:27017/cineswift_mern_dev',
    REDIS_URL: 'redis://127.0.0.1:6379/0',
    JWT_SECRET: 'a_sufficiently_long_random_dev_signing_secret_32_plus',
    JWT_ISSUER: 'cineswift',
    JWT_EXPIRATION_SECONDS: '86400',
    CORS_ALLOWED_ORIGINS: 'http://localhost:3000,http://localhost:5174,http://localhost:5175'
  };

  it('parses valid environment configuration and defaults', () => {
    const cfg = parseEnv(validRawEnv);
    expect(cfg.port).toBe(8081);
    expect(cfg.jwtIssuer).toBe('cineswift');
    expect(cfg.jwtExpirationSeconds).toBe(86400);
    expect(cfg.corsAllowedOrigins).toEqual([
      'http://localhost:3000',
      'http://localhost:5174',
      'http://localhost:5175'
    ]);
  });

  it('rejects missing or short JWT_SECRET (< 32 chars)', () => {
    expect(() => parseEnv({ ...validRawEnv, JWT_SECRET: 'too-short' })).toThrow(/JWT_SECRET/i);
    const { JWT_SECRET, ...withoutSecret } = validRawEnv;
    expect(() => parseEnv(withoutSecret)).toThrow(/JWT_SECRET/i);
  });

  it('rejects placeholder or known weak JWT_SECRET values in production', () => {
    expect(() =>
      parseEnv({
        ...validRawEnv,
        NODE_ENV: 'production',
        JWT_SECRET: 'replace-with-a-secure-random-secret-at-least-32-chars'
      })
    ).toThrow(/JWT_SECRET/i);
  });

  it('rejects invalid PORT or invalid MONGO_URI', () => {
    expect(() => parseEnv({ ...validRawEnv, PORT: 'not-a-port' })).toThrow();
    expect(() => parseEnv({ ...validRawEnv, MONGO_URI: 'http://invalid-mongo' })).toThrow();
  });
});

describe('Safe Redacting Logger', () => {
  it('redacts authorization headers, passwords, tokens, and secrets', () => {
    const chunks = [];
    const stream = new PassThrough();
    stream.on('data', (chunk) => chunks.push(chunk.toString()));

    const logger = createLogger({ level: 'info', stream });
    logger.info({
      req: {
        headers: {
          authorization: 'Bearer sensitive.jwt.token',
          cookie: 'session=secret'
        }
      },
      password: 'PlainPassword123!',
      currentPassword: 'OldPassword123!',
      newPassword: 'NewPassword123!',
      accessToken: 'jwt.token.value',
      token: 'another.token'
    }, 'auth attempt');

    const output = chunks.join('');
    expect(output).not.toContain('sensitive.jwt.token');
    expect(output).not.toContain('PlainPassword123!');
    expect(output).not.toContain('OldPassword123!');
    expect(output).not.toContain('NewPassword123!');
    expect(output).not.toContain('jwt.token.value');
    expect(output).toContain('[REDACTED]');
  });
});
