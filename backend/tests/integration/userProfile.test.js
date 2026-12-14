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

describe('Phase 1b-1 Signed-In User Profile & Phone API', () => {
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

  async function registerAndLogin(role = 'CUSTOMER', phoneNumber = null) {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'ProfilePass123!';

    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Admin User',
        userDob: '1990-01-01',
        userEmail: email,
        passwordHash,
        userPhoneNumber: phoneNumber,
        userRole: 'ADMIN',
        userAccountStatus: 'ACTIVE',
        authVersion: 0
      });
    } else {
      const endpoint = role === 'HOST' ? '/api/users/register/host' : '/api/users/register/customer';
      const reg = await request(app).post(endpoint).send({
        fullName: `Test ${role}`,
        dob: '1995-03-15',
        email,
        password,
        phoneNumber
      });
      expect(reg.status).toBe(201);
    }

    const login = await request(app).post('/api/auth/login').send({ email, password });
    expect(login.status).toBe(200);
    return { email, password, token: login.body.accessToken };
  }

  describe('GET /api/users/me', () => {
    it('returns 401 AUTH_UNAUTHORIZED when unauthenticated', async () => {
      const res = await request(app).get('/api/users/me');
      expect(res.status).toBe(401);
      expect(res.body.code).toBe('AUTH_UNAUTHORIZED');
    });

    it('returns complete non-sensitive UserResponse for CUSTOMER, HOST, and ADMIN', async () => {
      for (const role of ['CUSTOMER', 'HOST', 'ADMIN']) {
        const { email, token } = await registerAndLogin(role, '+15550101234');
        const res = await request(app)
          .get('/api/users/me')
          .set('Authorization', `Bearer ${token}`);

        expect(res.status).toBe(200);
        expect(typeof res.body.userId).toBe('number');
        expect(res.body.email).toBe(email);
        expect(res.body.role).toBe(role);
        expect(res.body.accountStatus).toBe('ACTIVE');
        expect(res.body.phoneNumber).toBe('+15550101234');
        expect(res.body.createdAt).toBeTruthy();
        expect(res.body.updatedAt).toBeTruthy();
        expect(res.body.passwordHash).toBeUndefined();
      }
    });
  });

  describe('PATCH /api/users/me', () => {
    it('returns 401 AUTH_UNAUTHORIZED when unauthenticated', async () => {
      const res = await request(app).patch('/api/users/me').send({ fullName: 'Alice' });
      expect(res.status).toBe(401);
      expect(res.body.code).toBe('AUTH_UNAUTHORIZED');
    });

    it('updates fullName, dob, and phoneNumber while ignoring email/role tampering', async () => {
      const { email, token } = await registerAndLogin('CUSTOMER', null);

      const res = await request(app)
        .patch('/api/users/me')
        .set('Authorization', `Bearer ${token}`)
        .send({
          fullName: 'Alice Updated',
          dob: '1992-11-20',
          phoneNumber: '+1234567890',
          email: 'hacker@example.com',
          role: 'ADMIN'
        });

      expect(res.status).toBe(200);
      expect(res.body.fullName).toBe('Alice Updated');
      expect(res.body.dob).toBe('1992-11-20');
      expect(res.body.phoneNumber).toBe('+1234567890');
      expect(res.body.email).toBe(email);
      expect(res.body.role).toBe('CUSTOMER');
    });

    it('returns 400 VALIDATION_ERROR on invalid profile update fields', async () => {
      const { token } = await registerAndLogin('HOST', null);
      const tomorrow = new Date(Date.now() + 86400_000).toISOString().slice(0, 10);

      const res = await request(app)
        .patch('/api/users/me')
        .set('Authorization', `Bearer ${token}`)
        .send({
          fullName: '   ',
          dob: tomorrow,
          phoneNumber: 'invalid-phone'
        });

      expect(res.status).toBe(400);
      expect(res.body.code).toBe('VALIDATION_ERROR');
      expect(res.body.details.length).toBeGreaterThan(0);
    });
  });

  describe('PATCH /api/users/me/phone-number', () => {
    it('returns 401 AUTH_UNAUTHORIZED when unauthenticated', async () => {
      const res = await request(app)
        .patch('/api/users/me/phone-number')
        .send({ phoneNumber: '+1234567890' });
      expect(res.status).toBe(401);
      expect(res.body.code).toBe('AUTH_UNAUTHORIZED');
    });

    it('allows one-time addition when empty and rejects subsequent attempts with 409 CONFLICT', async () => {
      const { token } = await registerAndLogin('CUSTOMER', null);

      const first = await request(app)
        .patch('/api/users/me/phone-number')
        .set('Authorization', `Bearer ${token}`)
        .send({ phoneNumber: '+1234567890' });

      expect(first.status).toBe(200);
      expect(first.body.phoneNumber).toBe('+1234567890');

      const second = await request(app)
        .patch('/api/users/me/phone-number')
        .set('Authorization', `Bearer ${token}`)
        .send({ phoneNumber: '+1987654321' });

      expect(second.status).toBe(409);
      expect(second.body.code).toBe('CONFLICT');
      expect(second.body.message).toBe('Phone number has already been recorded and cannot be modified');
    });

    it('returns 400 VALIDATION_ERROR for blank or malformed phoneNumber', async () => {
      const { token } = await registerAndLogin('CUSTOMER', null);

      const blank = await request(app)
        .patch('/api/users/me/phone-number')
        .set('Authorization', `Bearer ${token}`)
        .send({ phoneNumber: '' });
      expect(blank.status).toBe(400);
      expect(blank.body.code).toBe('VALIDATION_ERROR');

      const invalid = await request(app)
        .patch('/api/users/me/phone-number')
        .set('Authorization', `Bearer ${token}`)
        .send({ phoneNumber: 'abc123' });
      expect(invalid.status).toBe(400);
      expect(invalid.body.code).toBe('VALIDATION_ERROR');
    });
  });

  describe('DELETE /api/users/me', () => {
    it('returns 401 AUTH_UNAUTHORIZED when unauthenticated', async () => {
      const res = await request(app).delete('/api/users/me');
      expect(res.status).toBe(401);
      expect(res.body.code).toBe('AUTH_UNAUTHORIZED');
    });

    it('returns 403 ACCESS_DENIED when ADMIN calls DELETE /api/users/me', async () => {
      const { token } = await registerAndLogin('ADMIN', null);

      const res = await request(app)
        .delete('/api/users/me')
        .set('Authorization', `Bearer ${token}`);

      expect(res.status).toBe(403);
      expect(res.body.code).toBe('ACCESS_DENIED');
    });

    it('self-disables CUSTOMER/HOST, preserves row, increments authVersion, and revokes tokens immediately', async () => {
      for (const role of ['CUSTOMER', 'HOST']) {
        const { email, password, token } = await registerAndLogin(role, null);

        const delRes = await request(app)
          .delete('/api/users/me')
          .set('Authorization', `Bearer ${token}`);

        expect(delRes.status).toBe(200);
        expect(delRes.body.accountStatus).toBe('DISABLED');

        const persisted = await User.findOne({ userEmail: email }).lean();
        expect(persisted).toBeTruthy();
        expect(persisted.userAccountStatus).toBe('DISABLED');
        expect(persisted.authVersion).toBe(1);

        const meAfter = await request(app)
          .get('/api/users/me')
          .set('Authorization', `Bearer ${token}`);
        expect(meAfter.status).toBe(401);
        expect(meAfter.body.code).toBe('AUTH_UNAUTHORIZED');

        const authMeAfter = await request(app)
          .get('/api/auth/me')
          .set('Authorization', `Bearer ${token}`);
        expect(authMeAfter.status).toBe(401);

        const loginAfter = await request(app)
          .post('/api/auth/login')
          .send({ email, password });
        expect(loginAfter.status).toBe(401);
        expect(loginAfter.body.code).toBe('AUTH_INVALID_CREDENTIALS');
      }
    });
  });
});
