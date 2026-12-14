import crypto from 'node:crypto';
import bcrypt from 'bcryptjs';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../../src/app.js';
import { parseEnv } from '../../src/config/env.js';
import { connectMongo, disconnectMongo } from '../../src/config/db.js';
import { createRedisClient } from '../../src/config/redis.js';
import { Counter, getNextSequence } from '../../src/common/models/counter.model.js';
import { User } from '../../src/modules/users/user.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Actuator Metrics & Info Endpoints (/actuator/metrics & /actuator/info)', () => {
  let app;
  let redis;
  let config;

  beforeAll(async () => {
    config = parseEnv(process.env);
    await connectMongo(config.mongoUri);
    redis = createRedisClient(config.redisUrl);
    app = createApp({ config, redis });
  });

  beforeEach(async () => {
    await Promise.all([User.deleteMany({}), Counter.deleteMany({})]);
  });

  afterAll(async () => {
    await Promise.all([User.deleteMany({}), Counter.deleteMany({})]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser(role) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `ActPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Actuator Admin',
        userDob: '1988-01-01',
        userEmail: email,
        passwordHash,
        userPhoneNumber: null,
        userRole: 'ADMIN',
        userAccountStatus: 'ACTIVE',
        authVersion: 0
      });
    } else {
      const endpoint =
        role === 'HOST' ? '/api/users/register/host' : '/api/users/register/customer';
      await request(app)
        .post(endpoint)
        .send({
          fullName: `Actuator ${role}`,
          dob: '1993-01-10',
          email,
          password,
          phoneNumber: null
        })
        .expect(201);
    }

    const loginRes = await request(app).post('/api/auth/login').send({ email, password }).expect(200);
    return loginRes.body.accessToken;
  }

  it('enforces ADMIN access rules on /actuator/metrics, /actuator/metrics/:name, /actuator/info, and blocks sensitive /actuator/* routes', async () => {
    const adminToken = await seedUser('ADMIN');
    const customerToken = await seedUser('CUSTOMER');
    const hostToken = await seedUser('HOST');

    // Public /actuator/health stays accessible
    await request(app).get('/actuator/health').expect(200);

    // Unauthenticated -> 401
    await request(app).get('/actuator/metrics').expect(401);
    await request(app).get('/actuator/metrics/process.uptime').expect(401);
    await request(app).get('/actuator/info').expect(401);
    await request(app).get('/actuator/env').expect(401);

    // Non-admin -> 403
    for (const token of [customerToken, hostToken]) {
      await request(app)
        .get('/actuator/metrics')
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
      await request(app)
        .get('/actuator/metrics/process.uptime')
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
      await request(app)
        .get('/actuator/info')
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
    }

    // Admin GET /actuator/metrics -> 200 { names: [...] } without leaking secrets
    const listRes = await request(app)
      .get('/actuator/metrics')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    expect(Array.isArray(listRes.body.names)).toBe(true);
    expect(listRes.body.names).toContain('process.uptime');
    expect(listRes.body.names).toContain('http.server.requests');

    const serialized = JSON.stringify(listRes.body).toLowerCase();
    expect(serialized).not.toContain('password');
    expect(serialized).not.toContain('secret');
    expect(serialized).not.toContain('credential');
    expect(serialized).not.toContain('apikey');
    expect(serialized).not.toContain('auth_version');

    // Admin GET /actuator/metrics/:name -> 200 detail & 404 when unavailable
    const uptimeRes = await request(app)
      .get('/actuator/metrics/process.uptime')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    expect(uptimeRes.body).toMatchObject({
      name: 'process.uptime',
      baseUnit: 'seconds'
    });
    expect(Array.isArray(uptimeRes.body.measurements)).toBe(true);
    expect(uptimeRes.body.measurements[0].statistic).toBe('VALUE');
    expect(uptimeRes.body.measurements[0].value).toBeGreaterThanOrEqual(0);

    const reqMetricRes = await request(app)
      .get('/actuator/metrics/http.server.requests')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    expect(reqMetricRes.body.name).toBe('http.server.requests');
    expect(Array.isArray(reqMetricRes.body.measurements)).toBe(true);
    expect(Array.isArray(reqMetricRes.body.availableTags)).toBe(true);

    // Unavailable metric & unmatched tag -> 404
    await request(app)
      .get('/actuator/metrics/does.not.exist')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(404);
    await request(app)
      .get('/actuator/metrics/http.server.requests?tag=status:999')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(404);

    // Admin GET /actuator/info -> 200 {} (env exposure disabled, no invented metadata)
    const infoRes = await request(app)
      .get('/actuator/info')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    expect(infoRes.body).toEqual({});

    // Unexposed actuator endpoints -> 404 for ADMIN
    await request(app)
      .get('/actuator/env')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(404);
    await request(app)
      .get('/actuator/beans')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(404);
  });
});
