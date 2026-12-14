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

describe('Admin Delete User API (DELETE /api/users/:userId)', () => {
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
    fullName = 'Delete Target',
    email = uniqueEmail('del'),
    role = 'CUSTOMER',
    accountStatus = 'ACTIVE'
  } = {}) {
    const password = 'DeleteTest123!';
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    const user = await User.create({
      userId,
      userFullName: fullName,
      userDob: '1993-08-14',
      userEmail: email.toLowerCase(),
      passwordHash,
      userPhoneNumber: null,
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

    return { user, password, token };
  }

  it('enforces 401 AUTH_UNAUTHORIZED and 403 ACCESS_DENIED for non-admin callers', async () => {
    const { user: target, token: custToken } = await seedUser({ role: 'CUSTOMER' });
    const { token: hostToken } = await seedUser({ role: 'HOST' });

    const anon = await request(app).delete(`/api/users/${target.userId}`);
    expect(anon.status).toBe(401);
    expect(anon.body.code).toBe('AUTH_UNAUTHORIZED');

    const cust = await request(app)
      .delete(`/api/users/${target.userId}`)
      .set('Authorization', `Bearer ${custToken}`);
    expect(cust.status).toBe(403);
    expect(cust.body.code).toBe('ACCESS_DENIED');

    const host = await request(app)
      .delete(`/api/users/${target.userId}`)
      .set('Authorization', `Bearer ${hostToken}`);
    expect(host.status).toBe(403);
    expect(host.body.code).toBe('ACCESS_DENIED');
  });

  it('returns 400 VALIDATION_ERROR for invalid userId and 404 RESOURCE_NOT_FOUND for unknown userId', async () => {
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });

    const badId = await request(app)
      .delete('/api/users/not-a-number')
      .set('Authorization', `Bearer ${adminToken}`);
    expect(badId.status).toBe(400);
    expect(badId.body.code).toBe('VALIDATION_ERROR');

    const missing = await request(app)
      .delete('/api/users/99999999')
      .set('Authorization', `Bearer ${adminToken}`);
    expect(missing.status).toBe(404);
    expect(missing.body.code).toBe('RESOURCE_NOT_FOUND');
  });

  it('rejects deleting an ADMIN account with 409 CONFLICT', async () => {
    const { user: adminSelf, token: adminToken } = await seedUser({ role: 'ADMIN' });
    const { user: otherAdmin } = await seedUser({ role: 'ADMIN' });

    const delSelf = await request(app)
      .delete(`/api/users/${adminSelf.userId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delSelf.status).toBe(409);
    expect(delSelf.body.code).toBe('CONFLICT');
    expect(delSelf.body.message).toBe('Cannot delete or disable an administrator account');

    const delOther = await request(app)
      .delete(`/api/users/${otherAdmin.userId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delOther.status).toBe(409);
    expect(delOther.body.code).toBe('CONFLICT');
  });

  it('soft-deletes ACTIVE user, preserves row, increments authVersion once, revokes JWT permanently, and blocks login', async () => {
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });
    const { user, password, token: userToken } = await seedUser({ role: 'HOST' });

    // 1. Soft-delete ACTIVE -> DISABLED (authVersion 0 -> 1)
    const delRes = await request(app)
      .delete(`/api/users/${user.userId}`)
      .set('Authorization', `Bearer ${adminToken}`);

    expect(delRes.status).toBe(200);
    expect(delRes.body.userId).toBe(user.userId);
    expect(delRes.body.accountStatus).toBe('DISABLED');
    expect(delRes.body.passwordHash).toBeUndefined();

    // Row preserved in DB with DISABLED and authVersion 1
    let persisted = await User.findOne({ userId: user.userId }).lean();
    expect(persisted).toBeTruthy();
    expect(persisted.userAccountStatus).toBe('DISABLED');
    expect(persisted.authVersion).toBe(1);

    // Existing token rejected immediately
    const meRejected = await request(app)
      .get('/api/auth/me')
      .set('Authorization', `Bearer ${userToken}`);
    expect(meRejected.status).toBe(401);
    expect(meRejected.body.code).toBe('AUTH_UNAUTHORIZED');

    // Login blocked while DISABLED
    const loginBlocked = await request(app)
      .post('/api/auth/login')
      .send({ email: user.userEmail, password });
    expect(loginBlocked.status).toBe(401);
    expect(loginBlocked.body.code).toBe('AUTH_INVALID_CREDENTIALS');

    // 2. Idempotent repeat DELETE on DISABLED account does NOT increment authVersion (1 -> 1)
    const repeatDel = await request(app)
      .delete(`/api/users/${user.userId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(repeatDel.status).toBe(200);
    expect(repeatDel.body.accountStatus).toBe('DISABLED');
    persisted = await User.findOne({ userId: user.userId }).lean();
    expect(persisted.authVersion).toBe(1);

    // 3. Reactivating sets ACTIVE and increments authVersion (1 -> 2); pre-delete JWT stays invalid
    const reactRes = await request(app)
      .put(`/api/users/${user.userId}/reactivate`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(reactRes.status).toBe(200);
    expect(reactRes.body.accountStatus).toBe('ACTIVE');

    const oldTokenStillRejected = await request(app)
      .get('/api/auth/me')
      .set('Authorization', `Bearer ${userToken}`);
    expect(oldTokenStillRejected.status).toBe(401);

    // Fresh login succeeds after reactivation
    const freshLogin = await request(app)
      .post('/api/auth/login')
      .send({ email: user.userEmail, password });
    expect(freshLogin.status).toBe(200);
  });

  it('transitions SUSPENDED user to DISABLED and increments authVersion', async () => {
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });
    const { user } = await seedUser({ role: 'CUSTOMER', accountStatus: 'ACTIVE' });

    const suspendRes = await request(app)
      .put(`/api/users/${user.userId}/suspend`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(suspendRes.status).toBe(200);

    const delRes = await request(app)
      .delete(`/api/users/${user.userId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delRes.status).toBe(200);
    expect(delRes.body.accountStatus).toBe('DISABLED');

    const persisted = await User.findOne({ userId: user.userId }).lean();
    expect(persisted.authVersion).toBe(2);
  });
});
