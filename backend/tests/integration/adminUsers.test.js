import crypto from 'node:crypto';
import bcrypt from 'bcryptjs';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../../src/app.js';
import { parseEnv } from '../../src/config/env.js';
import { connectMongo, disconnectMongo } from '../../src/config/db.js';
import { createRedisClient } from '../../src/config/redis.js';
import { User } from '../../src/modules/users/user.model.js';
import { Counter, getNextSequence } from '../../src/common/models/counter.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 1b-2 Admin User Directory & User Details API', () => {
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
    await User.deleteMany({});
    await Counter.deleteMany({});
  });

  afterAll(async () => {
    await User.deleteMany({});
    await Counter.deleteMany({});
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser({
    fullName = 'Seed User',
    email = uniqueEmail('user'),
    role = 'CUSTOMER',
    accountStatus = 'ACTIVE',
    phoneNumber = null
  } = {}) {
    const password = 'AdminDirPass123!';
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    const user = await User.create({
      userId,
      userFullName: fullName,
      userDob: '1993-04-12',
      userEmail: email.toLowerCase(),
      passwordHash,
      userPhoneNumber: phoneNumber,
      userRole: role,
      userAccountStatus: accountStatus,
      authVersion: 0
    });

    let token = null;
    if (accountStatus === 'ACTIVE') {
      const login = await request(app).post('/api/auth/login').send({
        email: user.userEmail,
        password
      });
      expect(login.status).toBe(200);
      token = login.body.accessToken;
    }

    return { user, token };
  }

  describe('GET /api/users (and /api/users/)', () => {
    it('returns 401 AUTH_UNAUTHORIZED when unauthenticated and 403 ACCESS_DENIED for CUSTOMER/HOST', async () => {
      const anon = await request(app).get('/api/users');
      expect(anon.status).toBe(401);
      expect(anon.body.code).toBe('AUTH_UNAUTHORIZED');

      const { token: customerToken } = await seedUser({ role: 'CUSTOMER' });
      const custRes = await request(app)
        .get('/api/users')
        .set('Authorization', `Bearer ${customerToken}`);
      expect(custRes.status).toBe(403);
      expect(custRes.body.code).toBe('ACCESS_DENIED');

      const { token: hostToken } = await seedUser({ role: 'HOST' });
      const hostRes = await request(app)
        .get('/api/users/')
        .set('Authorization', `Bearer ${hostToken}`);
      expect(hostRes.status).toBe(403);
      expect(hostRes.body.code).toBe('ACCESS_DENIED');
    });

    it('returns full array sorted by userId ascending when no query filters or pagination are passed', async () => {
      const { user: u1, token: adminToken } = await seedUser({
        fullName: 'Root Admin',
        role: 'ADMIN'
      });
      const { user: u2 } = await seedUser({
        fullName: 'Alice Customer',
        role: 'CUSTOMER'
      });
      const { user: u3 } = await seedUser({
        fullName: 'Bob Host',
        role: 'HOST',
        accountStatus: 'SUSPENDED'
      });

      const res = await request(app)
        .get('/api/users')
        .set('Authorization', `Bearer ${adminToken}`);

      expect(res.status).toBe(200);
      expect(Array.isArray(res.body)).toBe(true);
      expect(res.body).toHaveLength(3);
      expect(res.body.map((u) => u.userId)).toEqual([u1.userId, u2.userId, u3.userId]);
      expect(res.body[0].passwordHash).toBeUndefined();
      expect(res.body[2].accountStatus).toBe('SUSPENDED');
    });

    it('returns PageResponse with search, role, status filtering, sorting, and pagination', async () => {
      const { token: adminToken } = await seedUser({
        fullName: 'Platform Admin',
        email: 'admin.dir@example.com',
        role: 'ADMIN'
      });
      await seedUser({
        fullName: 'Zara Customer',
        email: 'zara+tag@example.com',
        role: 'CUSTOMER',
        accountStatus: 'ACTIVE'
      });
      await seedUser({
        fullName: 'Aaron Host',
        email: 'aaron.host@example.com',
        role: 'HOST',
        accountStatus: 'ACTIVE'
      });
      await seedUser({
        fullName: 'Disabled Host',
        email: 'disabled.host@example.com',
        role: 'HOST',
        accountStatus: 'DISABLED'
      });

      // Search with regex special characters (+)
      const searchRes = await request(app)
        .get('/api/users')
        .query({ search: 'zara+tag' })
        .set('Authorization', `Bearer ${adminToken}`);

      expect(searchRes.status).toBe(200);
      expect(searchRes.body.content).toHaveLength(1);
      expect(searchRes.body.content[0].email).toBe('zara+tag@example.com');
      expect(searchRes.body.page).toBe(0);
      expect(searchRes.body.size).toBe(20);
      expect(searchRes.body.totalElements).toBe(1);
      expect(searchRes.body.totalPages).toBe(1);

      // Filter by role=HOST & status=ACTIVE
      const roleStatusRes = await request(app)
        .get('/api/users')
        .query({ role: 'HOST', status: 'ACTIVE' })
        .set('Authorization', `Bearer ${adminToken}`);

      expect(roleStatusRes.status).toBe(200);
      expect(roleStatusRes.body.content).toHaveLength(1);
      expect(roleStatusRes.body.content[0].email).toBe('aaron.host@example.com');

      // Pagination & sorting by fullName desc
      const pagedRes = await request(app)
        .get('/api/users')
        .query({ page: 0, size: 2, sortBy: 'fullName', sortDir: 'desc' })
        .set('Authorization', `Bearer ${adminToken}`);

      expect(pagedRes.status).toBe(200);
      expect(pagedRes.body.content).toHaveLength(2);
      expect(pagedRes.body.content[0].fullName).toBe('Zara Customer');
      expect(pagedRes.body.content[1].fullName).toBe('Platform Admin');
      expect(pagedRes.body.totalElements).toBe(4);
      expect(pagedRes.body.totalPages).toBe(2);
    });

    it('returns 400 VALIDATION_ERROR for invalid pagination or enum query params', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });

      const negPage = await request(app)
        .get('/api/users')
        .query({ page: -1 })
        .set('Authorization', `Bearer ${adminToken}`);
      expect(negPage.status).toBe(400);
      expect(negPage.body.code).toBe('VALIDATION_ERROR');

      const badSize = await request(app)
        .get('/api/users')
        .query({ size: 101 })
        .set('Authorization', `Bearer ${adminToken}`);
      expect(badSize.status).toBe(400);
      expect(badSize.body.code).toBe('VALIDATION_ERROR');

      const badRole = await request(app)
        .get('/api/users')
        .query({ role: 'NOT_A_ROLE' })
        .set('Authorization', `Bearer ${adminToken}`);
      expect(badRole.status).toBe(400);
      expect(badRole.body.code).toBe('VALIDATION_ERROR');
    });
  });

  describe('GET /api/users/:userId', () => {
    it('returns 401 AUTH_UNAUTHORIZED when unauthenticated and 403 ACCESS_DENIED for CUSTOMER/HOST', async () => {
      const { user: target, token: custToken } = await seedUser({ role: 'CUSTOMER' });
      const { token: hostToken } = await seedUser({ role: 'HOST' });

      const anon = await request(app).get(`/api/users/${target.userId}`);
      expect(anon.status).toBe(401);
      expect(anon.body.code).toBe('AUTH_UNAUTHORIZED');

      const cust = await request(app)
        .get(`/api/users/${target.userId}`)
        .set('Authorization', `Bearer ${custToken}`);
      expect(cust.status).toBe(403);
      expect(cust.body.code).toBe('ACCESS_DENIED');

      const host = await request(app)
        .get(`/api/users/${target.userId}`)
        .set('Authorization', `Bearer ${hostToken}`);
      expect(host.status).toBe(403);
      expect(host.body.code).toBe('ACCESS_DENIED');
    });

    it('returns non-sensitive UserResponse for ADMIN including suspended/disabled accounts', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });
      const { user: suspended } = await seedUser({
        fullName: 'Suspended Host',
        role: 'HOST',
        accountStatus: 'SUSPENDED',
        phoneNumber: '+15550105555'
      });

      const res = await request(app)
        .get(`/api/users/${suspended.userId}`)
        .set('Authorization', `Bearer ${adminToken}`);

      expect(res.status).toBe(200);
      expect(res.body.userId).toBe(suspended.userId);
      expect(res.body.fullName).toBe('Suspended Host');
      expect(res.body.email).toBe(suspended.userEmail);
      expect(res.body.phoneNumber).toBe('+15550105555');
      expect(res.body.role).toBe('HOST');
      expect(res.body.accountStatus).toBe('SUSPENDED');
      expect(res.body.passwordHash).toBeUndefined();
    });

    it('returns 404 RESOURCE_NOT_FOUND for unknown userId and 400 VALIDATION_ERROR for non-numeric userId', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });

      const missing = await request(app)
        .get('/api/users/99999999')
        .set('Authorization', `Bearer ${adminToken}`);
      expect(missing.status).toBe(404);
      expect(missing.body.code).toBe('RESOURCE_NOT_FOUND');

      const invalid = await request(app)
        .get('/api/users/not-an-id')
        .set('Authorization', `Bearer ${adminToken}`);
      expect(invalid.status).toBe(400);
      expect(invalid.body.code).toBe('VALIDATION_ERROR');
    });
  });
});
