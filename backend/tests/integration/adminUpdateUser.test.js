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

describe('Admin Update User API (PUT /api/users/:userId)', () => {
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
    fullName = 'Target User',
    email = uniqueEmail('upd'),
    role = 'CUSTOMER',
    accountStatus = 'ACTIVE',
    phoneNumber = '+15550100000'
  } = {}) {
    const password = 'UpdateTest123!';
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    const user = await User.create({
      userId,
      userFullName: fullName,
      userDob: '1994-05-10',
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

  it('enforces 401 AUTH_UNAUTHORIZED and 403 ACCESS_DENIED for non-admin callers', async () => {
    const { user: target, token: custToken } = await seedUser({ role: 'CUSTOMER' });
    const { token: hostToken } = await seedUser({ role: 'HOST' });

    const body = {
      fullName: 'New Name',
      dob: '1992-01-01',
      email: uniqueEmail('new')
    };

    const anon = await request(app).put(`/api/users/${target.userId}`).send(body);
    expect(anon.status).toBe(401);
    expect(anon.body.code).toBe('AUTH_UNAUTHORIZED');

    const cust = await request(app)
      .put(`/api/users/${target.userId}`)
      .set('Authorization', `Bearer ${custToken}`)
      .send(body);
    expect(cust.status).toBe(403);
    expect(cust.body.code).toBe('ACCESS_DENIED');

    const host = await request(app)
      .put(`/api/users/${target.userId}`)
      .set('Authorization', `Bearer ${hostToken}`)
      .send(body);
    expect(host.status).toBe(403);
    expect(host.body.code).toBe('ACCESS_DENIED');
  });

  it('returns 400 VALIDATION_ERROR on invalid userId or invalid body and 404 RESOURCE_NOT_FOUND when missing', async () => {
    const { user: target } = await seedUser({ role: 'CUSTOMER' });
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });

    const badId = await request(app)
      .put('/api/users/not-a-number')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: 'Valid Name',
        dob: '1990-01-01',
        email: uniqueEmail('valid')
      });
    expect(badId.status).toBe(400);
    expect(badId.body.code).toBe('VALIDATION_ERROR');

    const badBody = await request(app)
      .put(`/api/users/${target.userId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: '',
        dob: '2099-01-01',
        email: 'invalid-email'
      });
    expect(badBody.status).toBe(400);
    expect(badBody.body.code).toBe('VALIDATION_ERROR');
    expect(badBody.body.details.length).toBeGreaterThan(0);

    const notFound = await request(app)
      .put('/api/users/99999999')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: 'Valid Name',
        dob: '1990-01-01',
        email: uniqueEmail('missing')
      });
    expect(notFound.status).toBe(404);
    expect(notFound.body.code).toBe('RESOURCE_NOT_FOUND');
  });

  it('rejects modifying an ADMIN account with 409 CONFLICT', async () => {
    const { user: otherAdmin } = await seedUser({ role: 'ADMIN' });
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });

    const res = await request(app)
      .put(`/api/users/${otherAdmin.userId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: 'Tampered Admin',
        dob: '1990-01-01',
        email: uniqueEmail('adm_tamper')
      });

    expect(res.status).toBe(409);
    expect(res.body.code).toBe('CONFLICT');
    expect(res.body.message).toBe('Cannot modify an administrator account');
  });

  it('preserves active-email uniqueness invariant (409 USER_EMAIL_ALREADY_EXISTS) while allowing same-user email casing', async () => {
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });
    const { user: userA } = await seedUser({ role: 'CUSTOMER', accountStatus: 'ACTIVE' });
    const { user: userB } = await seedUser({ role: 'HOST', accountStatus: 'ACTIVE' });

    // Changing userB email to userA's active email (uppercase + whitespace) -> 409 USER_EMAIL_ALREADY_EXISTS
    const dupRes = await request(app)
      .put(`/api/users/${userB.userId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: 'User B Updated',
        dob: '1992-05-10',
        email: `  ${userA.userEmail.toUpperCase()}  `,
        phoneNumber: '+1234567890'
      });

    expect(dupRes.status).toBe(409);
    expect(dupRes.body.code).toBe('USER_EMAIL_ALREADY_EXISTS');

    // Keeping userB's own email with uppercase variation succeeds
    const sameEmailRes = await request(app)
      .put(`/api/users/${userB.userId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: 'User B Updated',
        dob: '1992-05-10',
        email: `  ${userB.userEmail.toUpperCase()}  `,
        phoneNumber: '+19998887777'
      });

    expect(sameEmailRes.status).toBe(200);
    expect(sameEmailRes.body.email).toBe(userB.userEmail);
    expect(sameEmailRes.body.fullName).toBe('User B Updated');
  });

  it('updates editable fields, ignores role/status tampering, and leaves authVersion unchanged', async () => {
    const { token: adminToken } = await seedUser({ role: 'ADMIN' });
    const { user: target } = await seedUser({ role: 'CUSTOMER', accountStatus: 'ACTIVE' });
    const newEmail = uniqueEmail('updated_target');

    const res = await request(app)
      .put(`/api/users/${target.userId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        fullName: '  Alice AdminEdited  ',
        dob: '1991-12-01',
        email: `  ${newEmail.toUpperCase()}  `,
        phoneNumber: null,
        role: 'ADMIN',
        accountStatus: 'SUSPENDED'
      });

    expect(res.status).toBe(200);
    expect(res.body.userId).toBe(target.userId);
    expect(res.body.fullName).toBe('Alice AdminEdited');
    expect(res.body.dob).toBe('1991-12-01');
    expect(res.body.email).toBe(newEmail);
    expect(res.body.phoneNumber).toBeNull();
    expect(res.body.role).toBe('CUSTOMER');
    expect(res.body.accountStatus).toBe('ACTIVE');
    expect(res.body.passwordHash).toBeUndefined();

    const reloaded = await User.findOne({ userId: target.userId }).lean();
    expect(reloaded.authVersion).toBe(0);
  });
});
