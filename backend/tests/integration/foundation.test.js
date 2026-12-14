import request from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../../src/app.js';
import { parseEnv } from '../../src/config/env.js';
import { connectMongo, disconnectMongo } from '../../src/config/db.js';
import { createRedisClient } from '../../src/config/redis.js';

describe('Phase 0 Foundation & Security Controls', () => {
  let app;
  let redis;
  let config;

  beforeAll(async () => {
    config = parseEnv(process.env);
    await connectMongo(config.mongoUri);
    redis = createRedisClient(config.redisUrl);
    app = createApp({ config, redis });
  });

  afterAll(async () => {
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  it('GET /actuator/health returns UP with liveness and readiness groups', async () => {
    const res = await request(app).get('/actuator/health');
    expect(res.status).toBe(200);
    expect(res.body.status).toBe('UP');
    expect(res.body.groups).toEqual(['liveness', 'readiness']);
    expect(res.body.components).toHaveProperty('mongo');
    expect(res.body.components).toHaveProperty('redis');
  });

  it('applies CORS for allowed frontend origins and sets X-Request-ID', async () => {
    const res = await request(app)
      .options('/api/auth/login')
      .set('Origin', 'http://localhost:5175')
      .set('Access-Control-Request-Method', 'POST')
      .set('Access-Control-Request-Headers', 'Authorization,Content-Type,Idempotency-Key');

    expect([200, 204]).toContain(res.status);
    expect(res.headers['access-control-allow-origin']).toBe('http://localhost:5175');
    expect(res.headers['x-request-id']).toBeTruthy();

    const blocked = await request(app)
      .get('/actuator/health')
      .set('Origin', 'http://evil.example.com');
    expect(blocked.headers['access-control-allow-origin']).toBeUndefined();
  });

  it('returns 400 MALFORMED_REQUEST on malformed JSON payload', async () => {
    const res = await request(app)
      .post('/api/auth/login')
      .set('Content-Type', 'application/json')
      .send('{"email": "broken');

    expect(res.status).toBe(400);
    expect(res.body.code).toBe('MALFORMED_REQUEST');
    expect(res.body.message).toBe('Malformed JSON request body');
    expect(res.body.timestamp).toBeTruthy();
  });

  it('enforces JSON request-size limit (100kb)', async () => {
    const oversized = 'x'.repeat(150 * 1024);
    const res = await request(app)
      .post('/api/auth/login')
      .send({ email: 'a@b.com', password: oversized });

    expect(res.status).toBe(413);
    expect(res.body.code).toBe('VALIDATION_ERROR');
  });

  it('returns 404 RESOURCE_NOT_FOUND for unknown routes', async () => {
    const res = await request(app).get('/api/does-not-exist');
    expect(res.status).toBe(404);
    expect(res.body.code).toBe('RESOURCE_NOT_FOUND');
  });

  it('enforces auth rate limiting when threshold is exceeded', async () => {
    const strictApp = createApp({
      config: { ...config, authRateLimitMax: 2, rateLimitWindowMs: 60000 },
      redis
    });

    await request(strictApp).post('/api/auth/login').send({ email: 'x@example.com', password: 'Password123!' });
    await request(strictApp).post('/api/auth/login').send({ email: 'x@example.com', password: 'Password123!' });
    const limited = await request(strictApp)
      .post('/api/auth/login')
      .send({ email: 'x@example.com', password: 'Password123!' });

    expect(limited.status).toBe(429);
    expect(limited.body.code).toBe('RATE_LIMIT_EXCEEDED');
  });
});
