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

describe('Admin Account Actions (Suspend, Reactivate, Reset Password)', () => {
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
    fullName = 'Action Target',
    email = uniqueEmail('user'),
    password = 'InitialAction123!',
    role = 'CUSTOMER',
    accountStatus = 'ACTIVE'
  } = {}) {
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    const user = await User.create({
      userId,
      userFullName: fullName,
      userDob: '1994-06-15',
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

  describe('Authorization, Validation & Not-Found Guards', () => {
    it('enforces 401 AUTH_UNAUTHORIZED and 403 ACCESS_DENIED across suspend, reactivate, and reset-password', async () => {
      const { user: target } = await seedUser({ role: 'CUSTOMER' });
      const { token: custToken } = await seedUser({ role: 'CUSTOMER' });
      const { token: hostToken } = await seedUser({ role: 'HOST' });

      const actions = [
        { method: 'put', path: `/api/users/${target.userId}/suspend`, body: undefined },
        { method: 'put', path: `/api/users/${target.userId}/reactivate`, body: undefined },
        {
          method: 'post',
          path: `/api/users/${target.userId}/reset-password`,
          body: { newPassword: 'NewPassword123!' }
        }
      ];

      for (const act of actions) {
        const anon = await request(app)[act.method](act.path).send(act.body);
        expect(anon.status).toBe(401);
        expect(anon.body.code).toBe('AUTH_UNAUTHORIZED');

        const cust = await request(app)
          [act.method](act.path)
          .set('Authorization', `Bearer ${custToken}`)
          .send(act.body);
        expect(cust.status).toBe(403);
        expect(cust.body.code).toBe('ACCESS_DENIED');

        const host = await request(app)
          [act.method](act.path)
          .set('Authorization', `Bearer ${hostToken}`)
          .send(act.body);
        expect(host.status).toBe(403);
        expect(host.body.code).toBe('ACCESS_DENIED');
      }
    });

    it('returns 400 VALIDATION_ERROR for invalid :userId and 404 RESOURCE_NOT_FOUND for unknown :userId', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });

      expect(
        (await request(app).put('/api/users/bad-id/suspend').set('Authorization', `Bearer ${adminToken}`)).status
      ).toBe(400);
      expect(
        (await request(app).put('/api/users/bad-id/reactivate').set('Authorization', `Bearer ${adminToken}`)).status
      ).toBe(400);
      expect(
        (
          await request(app)
            .post('/api/users/bad-id/reset-password')
            .set('Authorization', `Bearer ${adminToken}`)
            .send({ newPassword: 'ValidPassword123!' })
        ).status
      ).toBe(400);

      const susp404 = await request(app)
        .put('/api/users/99999999/suspend')
        .set('Authorization', `Bearer ${adminToken}`);
      expect(susp404.status).toBe(404);
      expect(susp404.body.code).toBe('RESOURCE_NOT_FOUND');

      const react404 = await request(app)
        .put('/api/users/99999999/reactivate')
        .set('Authorization', `Bearer ${adminToken}`);
      expect(react404.status).toBe(404);
      expect(react404.body.code).toBe('RESOURCE_NOT_FOUND');

      const reset404 = await request(app)
        .post('/api/users/99999999/reset-password')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ newPassword: 'ValidPassword123!' });
      expect(reset404.status).toBe(404);
      expect(reset404.body.code).toBe('RESOURCE_NOT_FOUND');
    });
  });

  describe('PUT /api/users/:userId/suspend & /reactivate', () => {
    it('suspends user, increments authVersion once, revokes tokens permanently even after reactivation, and allows fresh login', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });
      const { user, password, token: userToken } = await seedUser({ role: 'CUSTOMER' });

      // 1. Suspend ACTIVE -> SUSPENDED (authVersion 0 -> 1)
      const suspendRes = await request(app)
        .put(`/api/users/${user.userId}/suspend`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(suspendRes.status).toBe(200);
      expect(suspendRes.body.accountStatus).toBe('SUSPENDED');
      expect(suspendRes.body.passwordHash).toBeUndefined();

      let dbUser = await User.findOne({ userId: user.userId }).lean();
      expect(dbUser.userAccountStatus).toBe('SUSPENDED');
      expect(dbUser.authVersion).toBe(1);

      // Token rejected immediately
      const meDuringSuspend = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${userToken}`);
      expect(meDuringSuspend.status).toBe(401);
      expect(meDuringSuspend.body.code).toBe('AUTH_UNAUTHORIZED');

      // Login rejected while suspended
      const loginDuringSuspend = await request(app)
        .post('/api/auth/login')
        .send({ email: user.userEmail, password });
      expect(loginDuringSuspend.status).toBe(401);

      // 2. Idempotent repeat suspend does NOT increment authVersion (1 -> 1)
      const repeatSuspend = await request(app)
        .put(`/api/users/${user.userId}/suspend`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(repeatSuspend.status).toBe(200);
      expect(repeatSuspend.body.accountStatus).toBe('SUSPENDED');
      dbUser = await User.findOne({ userId: user.userId }).lean();
      expect(dbUser.authVersion).toBe(1);

      // 3. Reactivate SUSPENDED -> ACTIVE (authVersion 1 -> 2)
      const reactivateRes = await request(app)
        .put(`/api/users/${user.userId}/reactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(reactivateRes.status).toBe(200);
      expect(reactivateRes.body.accountStatus).toBe('ACTIVE');
      dbUser = await User.findOne({ userId: user.userId }).lean();
      expect(dbUser.authVersion).toBe(2);

      // Pre-suspension token stays permanently rejected
      const oldTokenAfterReactivate = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${userToken}`);
      expect(oldTokenAfterReactivate.status).toBe(401);

      // 4. Idempotent repeat reactivate does NOT increment authVersion (2 -> 2)
      const repeatReactivate = await request(app)
        .put(`/api/users/${user.userId}/reactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(repeatReactivate.status).toBe(200);
      dbUser = await User.findOne({ userId: user.userId }).lean();
      expect(dbUser.authVersion).toBe(2);

      // 5. Fresh login succeeds and works on /api/auth/me
      const freshLogin = await request(app)
        .post('/api/auth/login')
        .send({ email: user.userEmail, password });
      expect(freshLogin.status).toBe(200);
      const freshMe = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${freshLogin.body.accessToken}`);
      expect(freshMe.status).toBe(200);
    });

    it('rejects suspending or reactivating an ADMIN account with 409 CONFLICT', async () => {
      const { user: admin1, token: adminToken } = await seedUser({ role: 'ADMIN' });

      const suspAdmin = await request(app)
        .put(`/api/users/${admin1.userId}/suspend`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(suspAdmin.status).toBe(409);
      expect(suspAdmin.body.code).toBe('CONFLICT');

      const reactAdmin = await request(app)
        .put(`/api/users/${admin1.userId}/reactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(reactAdmin.status).toBe(409);
      expect(reactAdmin.body.code).toBe('CONFLICT');
    });

    it('rejects reactivation with 409 CONFLICT if another ACTIVE account uses the same email', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });
      const sharedEmail = uniqueEmail('shared_reactivate');
      const { user: suspendedUser } = await seedUser({
        email: sharedEmail,
        role: 'HOST',
        accountStatus: 'SUSPENDED'
      });
      await seedUser({
        email: sharedEmail,
        role: 'CUSTOMER',
        accountStatus: 'ACTIVE'
      });

      const res = await request(app)
        .put(`/api/users/${suspendedUser.userId}/reactivate`)
        .set('Authorization', `Bearer ${adminToken}`);

      expect(res.status).toBe(409);
      expect(res.body.code).toBe('CONFLICT');
    });
  });

  describe('POST /api/users/:userId/reset-password', () => {
    it('validates newPassword and rejects resetting another ADMIN password with 409 CONFLICT', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });
      const { user: otherAdmin } = await seedUser({ role: 'ADMIN' });
      const { user: target } = await seedUser({ role: 'CUSTOMER' });

      const invalidPwd = await request(app)
        .post(`/api/users/${target.userId}/reset-password`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ newPassword: 'short' });
      expect(invalidPwd.status).toBe(400);
      expect(invalidPwd.body.code).toBe('VALIDATION_ERROR');

      const resetOtherAdmin = await request(app)
        .post(`/api/users/${otherAdmin.userId}/reset-password`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ newPassword: 'OtherAdminNew123!' });
      expect(resetOtherAdmin.status).toBe(409);
      expect(resetOtherAdmin.body.code).toBe('CONFLICT');
      expect(resetOtherAdmin.body.message).toContain('Cannot reset password for another administrator');
    });

    it('resets target user password, increments authVersion, revokes old tokens, and allows login with new password', async () => {
      const { token: adminToken } = await seedUser({ role: 'ADMIN' });
      const { user, password: oldPassword, token: userToken } = await seedUser({ role: 'CUSTOMER' });
      const assignedPassword = 'AdminAssignedPass456!';

      const res = await request(app)
        .post(`/api/users/${user.userId}/reset-password`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ newPassword: assignedPassword });

      expect(res.status).toBe(200);
      expect(res.body.userId).toBe(user.userId);
      expect(res.body.passwordHash).toBeUndefined();

      const dbUser = await User.findOne({ userId: user.userId }).lean();
      expect(dbUser.authVersion).toBe(1);

      // Existing token invalidated immediately
      const oldMe = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${userToken}`);
      expect(oldMe.status).toBe(401);

      // Old password fails; assigned password succeeds
      const oldLogin = await request(app)
        .post('/api/auth/login')
        .send({ email: user.userEmail, password: oldPassword });
      expect(oldLogin.status).toBe(401);

      const newLogin = await request(app)
        .post('/api/auth/login')
        .send({ email: user.userEmail, password: assignedPassword });
      expect(newLogin.status).toBe(200);
      expect(newLogin.body.accessToken).toBeTruthy();
    });

    it('allows an ADMIN to reset their own password and revokes their current token', async () => {
      const { user: admin, password: oldPass, token: adminToken } = await seedUser({ role: 'ADMIN' });
      const newAdminPass = 'SelfAdminReset789!';

      const res = await request(app)
        .post(`/api/users/${admin.userId}/reset-password`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ newPassword: newAdminPass });

      expect(res.status).toBe(200);
      const oldMe = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${adminToken}`);
      expect(oldMe.status).toBe(401);

      const oldLogin = await request(app)
        .post('/api/auth/login')
        .send({ email: admin.userEmail, password: oldPass });
      expect(oldLogin.status).toBe(401);

      const newLogin = await request(app)
        .post('/api/auth/login')
        .send({ email: admin.userEmail, password: newAdminPass });
      expect(newLogin.status).toBe(200);
    });
  });
});
