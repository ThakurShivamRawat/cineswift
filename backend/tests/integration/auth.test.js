import crypto from 'node:crypto';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../../src/app.js';
import { parseEnv } from '../../src/config/env.js';
import { connectMongo, disconnectMongo } from '../../src/config/db.js';
import { createRedisClient } from '../../src/config/redis.js';
import { User } from '../../src/modules/users/user.model.js';
import { Counter } from '../../src/common/models/counter.model.js';
import { signAccessToken } from '../../src/modules/auth/jwt.service.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 1 Authentication & Registration API', () => {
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

  describe('POST /api/users/register/customer & /host', () => {
    it('registers CUSTOMER with 201 and does not expose passwordHash', async () => {
      const email = uniqueEmail('cust');
      const res = await request(app)
        .post('/api/users/register/customer')
        .send({
          fullName: 'Alice Customer',
          dob: '1998-04-15',
          email: `  ${email.toUpperCase()}  `,
          password: 'Password123!',
          phoneNumber: '+15550100001'
        });

      expect(res.status).toBe(201);
      expect(typeof res.body.userId).toBe('number');
      expect(res.body.fullName).toBe('Alice Customer');
      expect(res.body.dob).toBe('1998-04-15');
      expect(res.body.email).toBe(email);
      expect(res.body.phoneNumber).toBe('+15550100001');
      expect(res.body.role).toBe('CUSTOMER');
      expect(res.body.accountStatus).toBe('ACTIVE');
      expect(res.body.passwordHash).toBeUndefined();
      expect(res.body.createdAt).toBeTruthy();
      expect(res.body.updatedAt).toBeTruthy();
    });

    it('registers HOST with 201 and role HOST', async () => {
      const email = uniqueEmail('host');
      const res = await request(app)
        .post('/api/users/register/host')
        .send({
          fullName: 'Bob Host',
          dob: '1990-08-20',
          email,
          password: 'Password123!',
          phoneNumber: null
        });

      expect(res.status).toBe(201);
      expect(typeof res.body.userId).toBe('number');
      expect(res.body.role).toBe('HOST');
      expect(res.body.accountStatus).toBe('ACTIVE');
      expect(res.body.phoneNumber).toBeNull();
    });

    it('returns 409 USER_EMAIL_ALREADY_EXISTS on duplicate active email', async () => {
      const email = uniqueEmail('dup');
      const payload = {
        fullName: 'Charlie Dup',
        dob: '1995-01-01',
        email,
        password: 'Password123!'
      };

      const first = await request(app).post('/api/users/register/customer').send(payload);
      expect(first.status).toBe(201);

      const second = await request(app).post('/api/users/register/customer').send({
        ...payload,
        email: email.toUpperCase()
      });
      expect(second.status).toBe(409);
      expect(second.body.code).toBe('USER_EMAIL_ALREADY_EXISTS');
      expect(second.body.message).toBe('An account with this email already exists');
    });

    it('returns 400 VALIDATION_ERROR on invalid registration input', async () => {
      const res = await request(app)
        .post('/api/users/register/customer')
        .send({
          fullName: '',
          email: 'not-an-email',
          password: 'short'
        });

      expect(res.status).toBe(400);
      expect(res.body.code).toBe('VALIDATION_ERROR');
      expect(Array.isArray(res.body.details)).toBe(true);
      expect(res.body.details.length).toBeGreaterThan(0);
    });
  });

  describe('POST /api/auth/login', () => {
    it('logs in active user (normalizing email) and returns Bearer JWT', async () => {
      const email = uniqueEmail('login');
      const password = 'LoginPass123!';
      await request(app).post('/api/users/register/customer').send({
        fullName: 'Login User',
        dob: '1995-05-20',
        email,
        password
      });

      const res = await request(app)
        .post('/api/auth/login')
        .send({ email: `  ${email.toUpperCase()} `, password });

      expect(res.status).toBe(200);
      expect(typeof res.body.accessToken).toBe('string');
      expect(res.body.accessToken.length).toBeGreaterThan(20);
      expect(res.body.tokenType).toBe('Bearer');
      expect(res.body.expiresIn).toBe(86400);
    });

    it('returns 401 AUTH_INVALID_CREDENTIALS for wrong password, unknown email, disabled, or suspended accounts', async () => {
      const email = uniqueEmail('auth_neg');
      const password = 'SecretPass123!';
      await request(app).post('/api/users/register/customer').send({
        fullName: 'Neg User',
        dob: '1995-05-20',
        email,
        password
      });

      const wrongPwd = await request(app)
        .post('/api/auth/login')
        .send({ email, password: 'WrongPassword123!' });
      expect(wrongPwd.status).toBe(401);
      expect(wrongPwd.body.code).toBe('AUTH_INVALID_CREDENTIALS');

      const unknown = await request(app)
        .post('/api/auth/login')
        .send({ email: 'nonexistent@example.com', password });
      expect(unknown.status).toBe(401);
      expect(unknown.body.code).toBe('AUTH_INVALID_CREDENTIALS');

      await User.updateOne({ userEmail: email }, { $set: { userAccountStatus: 'DISABLED' } });
      const disabled = await request(app).post('/api/auth/login').send({ email, password });
      expect(disabled.status).toBe(401);
      expect(disabled.body.code).toBe('AUTH_INVALID_CREDENTIALS');

      await User.updateOne({ userEmail: email }, { $set: { userAccountStatus: 'SUSPENDED' } });
      const suspended = await request(app).post('/api/auth/login').send({ email, password });
      expect(suspended.status).toBe(401);
      expect(suspended.body.code).toBe('AUTH_INVALID_CREDENTIALS');
    });

    it('returns 400 VALIDATION_ERROR on invalid login payload', async () => {
      const res = await request(app)
        .post('/api/auth/login')
        .send({ email: 'not-an-email', password: '' });

      expect(res.status).toBe(400);
      expect(res.body.code).toBe('VALIDATION_ERROR');
      expect(res.body.details.length).toBeGreaterThan(0);
    });
  });

  describe('GET /api/auth/me', () => {
    it('returns userId, email, role with valid Bearer JWT and rejects missing/invalid/inactive tokens', async () => {
      const missing = await request(app).get('/api/auth/me');
      expect(missing.status).toBe(401);
      expect(missing.body.code).toBe('AUTH_UNAUTHORIZED');

      const invalid = await request(app)
        .get('/api/auth/me')
        .set('Authorization', 'Bearer invalid.jwt.token');
      expect(invalid.status).toBe(401);
      expect(invalid.body.code).toBe('AUTH_UNAUTHORIZED');

      const email = uniqueEmail('me');
      const password = 'MePass123!';
      const created = await request(app).post('/api/users/register/customer').send({
        fullName: 'Me User',
        dob: '1994-03-10',
        email,
        password
      });

      const loginRes = await request(app).post('/api/auth/login').send({ email, password });
      const token = loginRes.body.accessToken;

      const meRes = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${token}`);
      expect(meRes.status).toBe(200);
      expect(meRes.body).toEqual({
        userId: created.body.userId,
        email,
        role: 'CUSTOMER'
      });

      // Missing authVersion claim in token is rejected
      const tokenWithoutVersion = signAccessToken(
        { userId: created.body.userId, userEmail: email, userRole: 'CUSTOMER', authVersion: undefined },
        { secret: config.jwtSecret, issuer: config.jwtIssuer, expirationSeconds: config.jwtExpirationSeconds },
        { omitAuthVersion: true }
      );
      const noVersionRes = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${tokenWithoutVersion}`);
      expect(noVersionRes.status).toBe(401);
      expect(noVersionRes.body.code).toBe('AUTH_UNAUTHORIZED');

      // Disabled user token is rejected immediately
      await User.updateOne({ userId: created.body.userId }, { $set: { userAccountStatus: 'DISABLED' } });
      const disabledMe = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${token}`);
      expect(disabledMe.status).toBe(401);
      expect(disabledMe.body.code).toBe('AUTH_UNAUTHORIZED');
    });
  });

  describe('PUT /api/auth/password & authVersion token revocation', () => {
    it('validates auth, current password, and new password length, then revokes prior tokens on success', async () => {
      const email = uniqueEmail('pwd');
      const initialPassword = 'InitialPass123!';
      const newPassword = 'UpdatedPass456!';

      const unauth = await request(app)
        .put('/api/auth/password')
        .send({ currentPassword: initialPassword, newPassword });
      expect(unauth.status).toBe(401);
      expect(unauth.body.code).toBe('AUTH_UNAUTHORIZED');

      await request(app).post('/api/users/register/customer').send({
        fullName: 'Pwd User',
        dob: '1993-07-12',
        email,
        password: initialPassword
      });

      const loginA = await request(app).post('/api/auth/login').send({ email, password: initialPassword });
      const loginB = await request(app).post('/api/auth/login').send({ email, password: initialPassword });
      const tokenA = loginA.body.accessToken;
      const tokenB = loginB.body.accessToken;

      const wrongCurrent = await request(app)
        .put('/api/auth/password')
        .set('Authorization', `Bearer ${tokenA}`)
        .send({ currentPassword: 'WrongCurrent999!', newPassword });
      expect(wrongCurrent.status).toBe(401);
      expect(wrongCurrent.body.code).toBe('AUTH_INVALID_CREDENTIALS');
      expect(wrongCurrent.body.message).toBe('Current password is incorrect');

      const shortNew = await request(app)
        .put('/api/auth/password')
        .set('Authorization', `Bearer ${tokenA}`)
        .send({ currentPassword: initialPassword, newPassword: 'short' });
      expect(shortNew.status).toBe(400);
      expect(shortNew.body.code).toBe('VALIDATION_ERROR');

      const success = await request(app)
        .put('/api/auth/password')
        .set('Authorization', `Bearer ${tokenA}`)
        .send({ currentPassword: initialPassword, newPassword });
      expect(success.status).toBe(200);
      expect(success.body).toEqual({ message: 'Password changed successfully' });

      // Both prior tokens are immediately invalidated
      const checkA = await request(app).get('/api/auth/me').set('Authorization', `Bearer ${tokenA}`);
      const checkB = await request(app).get('/api/auth/me').set('Authorization', `Bearer ${tokenB}`);
      expect(checkA.status).toBe(401);
      expect(checkB.status).toBe(401);

      // Old password fails; new password succeeds
      const oldLogin = await request(app).post('/api/auth/login').send({ email, password: initialPassword });
      expect(oldLogin.status).toBe(401);

      const newLogin = await request(app).post('/api/auth/login').send({ email, password: newPassword });
      expect(newLogin.status).toBe(200);
      const meAfter = await request(app)
        .get('/api/auth/me')
        .set('Authorization', `Bearer ${newLogin.body.accessToken}`);
      expect(meAfter.status).toBe(200);
    });
  });
});
