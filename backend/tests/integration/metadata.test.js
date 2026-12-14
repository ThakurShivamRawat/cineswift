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
import {
  Certificate,
  Genre,
  Language,
  Projection
} from '../../src/modules/metadata/metadata.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 2a Metadata APIs (Genres, Languages, Certificates, Projections)', () => {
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
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Genre.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Projection.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Genre.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Projection.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role) {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'MetadataPass123!';
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    await User.create({
      userId,
      userFullName: `Test ${role}`,
      userDob: '1992-01-01',
      userEmail: email,
      passwordHash,
      userPhoneNumber: null,
      userRole: role,
      userAccountStatus: 'ACTIVE',
      authVersion: 0
    });

    const login = await request(app).post('/api/auth/login').send({ email, password });
    expect(login.status).toBe(200);
    return login.body.accessToken;
  }

  const resources = [
    {
      name: 'Genres',
      basePath: '/api/genres',
      idField: 'genreId',
      statusField: 'genreStatus',
      sortField: 'genreName',
      createFirst: { genreName: 'Thriller' },
      createSecond: { genreName: 'Action' },
      duplicateCreate: { genreName: '  thriller  ' },
      updateBody: { genreName: 'Sci-Fi' },
      invalidBody: { genreName: '' },
      expectedFirstDisplay: 'Thriller',
      expectedUpdatedDisplay: 'Sci-Fi'
    },
    {
      name: 'Languages',
      basePath: '/api/languages',
      idField: 'languageId',
      statusField: 'languageStatus',
      sortField: 'languageName',
      createFirst: { languageName: 'Telugu' },
      createSecond: { languageName: 'English' },
      duplicateCreate: { languageName: '  TELUGU ' },
      updateBody: { languageName: 'Hindi' },
      invalidBody: { languageName: '   ' },
      expectedFirstDisplay: 'Telugu',
      expectedUpdatedDisplay: 'Hindi'
    },
    {
      name: 'Certificates',
      basePath: '/api/certificates',
      idField: 'certificateId',
      statusField: 'certificateStatus',
      sortField: 'certificateSymbol',
      createFirst: { certificateSymbol: 'UA', certificateDescription: 'Parental Guidance' },
      createSecond: { certificateSymbol: 'A', certificateDescription: null },
      duplicateCreate: { certificateSymbol: ' ua ', certificateDescription: 'Dup' },
      updateBody: { certificateSymbol: 'U', certificateDescription: 'Universal' },
      invalidBody: { certificateSymbol: '' },
      expectedFirstDisplay: 'UA',
      expectedUpdatedDisplay: 'U'
    },
    {
      name: 'Projections',
      basePath: '/api/projections',
      idField: 'projectionId',
      statusField: 'projectionStatus',
      sortField: 'projectionName',
      createFirst: { projectionName: '  imax laser  ' },
      createSecond: { projectionName: '2d' },
      duplicateCreate: { projectionName: 'IMAX LASER' },
      updateBody: { projectionName: 'dolby atmos 4dx' },
      invalidBody: { projectionName: '' },
      expectedFirstDisplay: 'IMAX LASER',
      expectedUpdatedDisplay: 'DOLBY ATMOS 4DX'
    }
  ];

  describe.each(resources)('$name ($basePath)', (spec) => {
    it('enforces 401/403 on write operations and rejects invalid Bearer tokens on public GET', async () => {
      const custToken = await seedUserAndLogin('CUSTOMER');
      const hostToken = await seedUserAndLogin('HOST');

      const invalidTokenGet = await request(app)
        .get(spec.basePath)
        .set('Authorization', 'Bearer invalid.jwt.token');
      expect(invalidTokenGet.status).toBe(401);
      expect(invalidTokenGet.body.code).toBe('AUTH_UNAUTHORIZED');

      const anonPost = await request(app).post(spec.basePath).send(spec.createFirst);
      expect(anonPost.status).toBe(401);

      for (const token of [custToken, hostToken]) {
        expect(
          (await request(app).post(spec.basePath).set('Authorization', `Bearer ${token}`).send(spec.createFirst)).status
        ).toBe(403);
        expect(
          (await request(app).put(`${spec.basePath}/1`).set('Authorization', `Bearer ${token}`).send(spec.updateBody)).status
        ).toBe(403);
        expect(
          (await request(app).post(`${spec.basePath}/1/deactivate`).set('Authorization', `Bearer ${token}`)).status
        ).toBe(403);
        expect(
          (await request(app).post(`${spec.basePath}/1/reactivate`).set('Authorization', `Bearer ${token}`)).status
        ).toBe(403);
        expect(
          (await request(app).delete(`${spec.basePath}/1`).set('Authorization', `Bearer ${token}`)).status
        ).toBe(403);
      }
    });

    it('supports full ADMIN CRUD, normalized uniqueness (409), sorting, visibility filtering, and 400/404 errors', async () => {
      const adminToken = await seedUserAndLogin('ADMIN');
      const custToken = await seedUserAndLogin('CUSTOMER');

      // Validation error on create (400)
      const badCreate = await request(app)
        .post(spec.basePath)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.invalidBody);
      expect(badCreate.status).toBe(400);
      expect(badCreate.body.code).toBe('VALIDATION_ERROR');

      // Create first & second
      const created1 = await request(app)
        .post(spec.basePath)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.createFirst);
      expect(created1.status).toBe(201);
      expect(typeof created1.body[spec.idField]).toBe('number');
      expect(created1.body[spec.sortField]).toBe(spec.expectedFirstDisplay);
      expect(created1.body[spec.statusField]).toBe('ACTIVE');

      const created2 = await request(app)
        .post(spec.basePath)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.createSecond);
      expect(created2.status).toBe(201);

      const id1 = created1.body[spec.idField];
      const id2 = created2.body[spec.idField];

      // Duplicate normalized name/symbol -> 409 CONFLICT
      const dupRes = await request(app)
        .post(spec.basePath)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.duplicateCreate);
      expect(dupRes.status).toBe(409);
      expect(dupRes.body.code).toBe('CONFLICT');

      // Public GET list returns sorted ascending by name/symbol
      const publicList = await request(app).get(spec.basePath);
      expect(publicList.status).toBe(200);
      expect(Array.isArray(publicList.body)).toBe(true);
      expect(publicList.body.map((x) => x[spec.idField])).toEqual([id2, id1]);

      // Deactivate id1 -> 204 No Content (and idempotent repeat -> 204)
      const deact = await request(app)
        .post(`${spec.basePath}/${id1}/deactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(deact.status).toBe(204);

      const deactRepeat = await request(app)
        .post(`${spec.basePath}/${id1}/deactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(deactRepeat.status).toBe(204);

      // Public & Customer GET list/detail hide INACTIVE item
      const publicAfterDeact = await request(app).get(spec.basePath);
      expect(publicAfterDeact.body.map((x) => x[spec.idField])).toEqual([id2]);

      const custDetailInactive = await request(app)
        .get(`${spec.basePath}/${id1}`)
        .set('Authorization', `Bearer ${custToken}`);
      expect(custDetailInactive.status).toBe(404);
      expect(custDetailInactive.body.code).toBe('RESOURCE_NOT_FOUND');

      // Admin GET list/detail still see INACTIVE item
      const adminList = await request(app)
        .get(spec.basePath)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(adminList.body).toHaveLength(2);

      const adminDetailInactive = await request(app)
        .get(`${spec.basePath}/${id1}`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(adminDetailInactive.status).toBe(200);
      expect(adminDetailInactive.body[spec.statusField]).toBe('INACTIVE');

      // Reactivate id1 -> 200 ACTIVE (and idempotent repeat -> 200)
      const react = await request(app)
        .post(`${spec.basePath}/${id1}/reactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(react.status).toBe(200);
      expect(react.body[spec.statusField]).toBe('ACTIVE');

      const reactRepeat = await request(app)
        .post(`${spec.basePath}/${id1}/reactivate`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(reactRepeat.status).toBe(200);

      // Update id1 -> 200 OK; duplicate conflict against id2 -> 409
      const dupUpdate = await request(app)
        .put(`${spec.basePath}/${id1}`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.createSecond);
      expect(dupUpdate.status).toBe(409);
      expect(dupUpdate.body.code).toBe('CONFLICT');

      const updated = await request(app)
        .put(`${spec.basePath}/${id1}`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.updateBody);
      expect(updated.status).toBe(200);
      expect(updated.body[spec.sortField]).toBe(spec.expectedUpdatedDisplay);

      // Delete id1 -> 204, subsequent GET -> 404
      const deleted = await request(app)
        .delete(`${spec.basePath}/${id1}`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(deleted.status).toBe(204);

      const afterDelete = await request(app)
        .get(`${spec.basePath}/${id1}`)
        .set('Authorization', `Bearer ${adminToken}`);
      expect(afterDelete.status).toBe(404);
      expect(afterDelete.body.code).toBe('RESOURCE_NOT_FOUND');

      // Invalid ID param -> 400 VALIDATION_ERROR; missing ID -> 404 RESOURCE_NOT_FOUND
      const badId = await request(app).get(`${spec.basePath}/not-a-number`);
      expect(badId.status).toBe(400);
      expect(badId.body.code).toBe('VALIDATION_ERROR');

      const missingId = await request(app)
        .put(`${spec.basePath}/99999999`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send(spec.updateBody);
      expect(missingId.status).toBe(404);
      expect(missingId.body.code).toBe('RESOURCE_NOT_FOUND');
    });
  });
});
