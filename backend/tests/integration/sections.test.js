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
import { Theatre } from '../../src/modules/theatres/theatre.model.js';
import { Auditorium } from '../../src/modules/theatres/auditorium.model.js';
import { Section } from '../../src/modules/theatres/section.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 3 Sections Slice (/api/auditoriums/:auditoriumId/sections & /api/sections)', () => {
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
      Theatre.deleteMany({}),
      Auditorium.deleteMany({}),
      Section.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Theatre.deleteMany({}),
      Auditorium.deleteMany({}),
      Section.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role, status = 'ACTIVE') {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'SecPass123!';
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    await User.create({
      userId,
      userFullName: `Test ${role}`,
      userDob: '1990-01-01',
      userEmail: email,
      passwordHash,
      userPhoneNumber: null,
      userRole: role,
      userAccountStatus: status,
      authVersion: 0
    });

    let token = null;
    if (status === 'ACTIVE') {
      const login = await request(app).post('/api/auth/login').send({ email, password });
      expect(login.status).toBe(200);
      token = login.body.accessToken;
    }

    return { userId, email, token };
  }

  async function createTheatreAndAuditorium(hostToken) {
    const theatre = (
      await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreName: 'Galaxy Plex',
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          state: 'Maharashtra',
          addressLine: '55 Linking Rd',
          locality: 'Bandra',
          pincode: '400050',
          city: 'Mumbai'
        })
    ).body;

    const aud = (
      await request(app)
        .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ auditoriumName: 'Screen 1', rows: 10, columns: 14 })
    ).body;

    return { theatre, aud };
  }

  it('enforces auth, RBAC, ownership, ADMIN-only DELETE, parent ACTIVE checks, and uppercase uniqueness', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const { theatre, aud } = await createTheatreAndAuditorium(host1.token);

    // Unauthenticated -> 401
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
          .send({ sectionName: 'Gold' })
      ).status
    ).toBe(401);
    expect((await request(app).get(`/api/auditoriums/${aud.auditoriumId}/sections`)).status).toBe(401);
    expect((await request(app).get('/api/sections/1')).status).toBe(401);

    // Customer & non-owning host forbidden on create -> 403
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
          .set('Authorization', `Bearer ${customer.token}`)
          .send({ sectionName: 'Gold' })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
          .set('Authorization', `Bearer ${host2.token}`)
          .send({ sectionName: 'Gold' })
      ).status
    ).toBe(403);

    // Blank name -> 400, missing auditorium -> 404
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ sectionName: '   ' })
      ).status
    ).toBe(400);
    expect(
      (
        await request(app)
          .post('/api/auditoriums/99999/sections')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ sectionName: 'Gold' })
      ).status
    ).toBe(404);

    // Host1 creates section -> stored/returned normalized UPPERCASE
    const created = await request(app)
      .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: '  Premium  ' });
    expect(created.status).toBe(201);
    expect(created.body).toMatchObject({
      auditoriumId: aud.auditoriumId,
      sectionName: 'PREMIUM',
      sectionStatus: 'ACTIVE'
    });
    expect(typeof created.body.sectionId).toBe('number');

    // Case-insensitive duplicate in same auditorium -> 409 CONFLICT
    const duplicate = await request(app)
      .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'premium' });
    expect(duplicate.status).toBe(409);
    expect(duplicate.body.code).toBe('CONFLICT');

    // Non-owner host & customer forbidden on update/deactivate/reactivate/restore
    const sectionId = created.body.sectionId;
    expect(
      (
        await request(app)
          .put(`/api/sections/${sectionId}`)
          .set('Authorization', `Bearer ${host2.token}`)
          .send({ sectionName: 'VIP' })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/sections/${sectionId}/deactivate`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/sections/${sectionId}/restore`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(403);

    // DELETE /api/sections/:sectionId is ADMIN-only (even owner HOST receives 403 ACCESS_DENIED)
    const hostDelete = await request(app)
      .delete(`/api/sections/${sectionId}`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(hostDelete.status).toBe(403);
    expect(hostDelete.body.code).toBe('ACCESS_DENIED');

    // Deactivating parent auditorium blocks new section creation -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ sectionName: 'Silver' })
      ).status
    ).toBe(409);

    // Reactivate auditorium & deactivate parent theatre -> blocks section creation -> 409 CONFLICT
    await request(app)
      .post(`/api/auditoriums/${aud.auditoriumId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    await request(app)
      .post(`/api/theatres/${theatre.theatreId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`);

    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
          .set('Authorization', `Bearer ${admin.token}`)
          .send({ sectionName: 'Balcony' })
      ).status
    ).toBe(409);
  });

  it('supports visibility filtering, three-state lifecycle, restore rules, and Theatre/Auditorium/Host cascades', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const { theatre, aud } = await createTheatreAndAuditorium(host1.token);

    const s1 = (
      await request(app)
        .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({ sectionName: 'Silver' })
    ).body;
    const s2 = (
      await request(app)
        .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ sectionName: 'Gold' })
    ).body;

    // Update s1 -> uppercased; colliding name with s2 -> 409
    expect(
      (
        await request(app)
          .put(`/api/sections/${s1.sectionId}`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ sectionName: 'gold' })
      ).status
    ).toBe(409);

    const updatedS1 = await request(app)
      .put(`/api/sections/${s1.sectionId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: '  Platinum  ' });
    expect(updatedS1.status).toBe(200);
    expect(updatedS1.body.sectionName).toBe('PLATINUM');

    // Deactivate s2 -> idempotent 204
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);

    // Visibility rules on list & getById
    const custList = await request(app)
      .get(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${customer.token}`);
    expect(custList.status).toBe(200);
    expect(custList.body.map((s) => s.sectionId)).toEqual([s1.sectionId]);

    const nonOwnerList = await request(app)
      .get(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host2.token}`);
    expect(nonOwnerList.body.map((s) => s.sectionId)).toEqual([s1.sectionId]);

    const ownerList = await request(app)
      .get(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(ownerList.body.map((s) => s.sectionId)).toEqual([s1.sectionId, s2.sectionId]);

    expect(
      (
        await request(app)
          .get(`/api/sections/${s2.sectionId}`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(404);
    expect(
      (
        await request(app)
          .get(`/api/sections/${s2.sectionId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(200);

    // Restore non-DELETED section -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/restore`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // ADMIN deletes s2 -> idempotent 204, hidden from owner host
    expect(
      (
        await request(app)
          .delete(`/api/sections/${s2.sectionId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .delete(`/api/sections/${s2.sectionId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);

    const ownerListAfterDelete = await request(app)
      .get(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(ownerListAfterDelete.body.map((s) => s.sectionId)).toEqual([s1.sectionId]);

    const adminListAfterDelete = await request(app)
      .get(`/api/auditoriums/${aud.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(adminListAfterDelete.body.map((s) => s.sectionStatus)).toEqual(['ACTIVE', 'DELETED']);

    // Reactivate on DELETED: 404 for non-admin, 409 for ADMIN
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/reactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(404);
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/reactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Deactivate on DELETED: 404 for non-admin, 409 for ADMIN
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/deactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Deactivate parent auditorium cascades INACTIVE to s1 (s2 stays DELETED)
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${aud.auditoriumId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect((await Section.findOne({ sectionId: s1.sectionId }).lean()).sectionStatus).toBe(
      'INACTIVE'
    );
    expect((await Section.findOne({ sectionId: s2.sectionId }).lean()).sectionStatus).toBe(
      'DELETED'
    );

    // Reactivate / restore section blocked while parent auditorium is INACTIVE -> 409
    expect(
      (
        await request(app)
          .post(`/api/sections/${s1.sectionId}/reactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .post(`/api/sections/${s2.sectionId}/restore`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Reactivate auditorium -> s1 reactivates, s2 restores
    await request(app)
      .post(`/api/auditoriums/${aud.auditoriumId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);

    const reactivatedS1 = await request(app)
      .post(`/api/sections/${s1.sectionId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(reactivatedS1.status).toBe(200);
    expect(reactivatedS1.body.sectionStatus).toBe('ACTIVE');

    const restoredS2 = await request(app)
      .post(`/api/sections/${s2.sectionId}/restore`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(restoredS2.status).toBe(200);
    expect(restoredS2.body.sectionStatus).toBe('ACTIVE');

    // Host suspension cascades INACTIVE down to Theatre -> Auditorium -> Section
    expect(
      (
        await request(app)
          .put(`/api/users/${host1.userId}/suspend`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(200);
    expect((await Section.findOne({ sectionId: s1.sectionId }).lean()).sectionStatus).toBe(
      'INACTIVE'
    );

    // Delete parent theatre cascades DELETED down to Theatre -> Auditorium -> Section
    expect(
      (
        await request(app)
          .delete(`/api/theatres/${theatre.theatreId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);
    expect((await Section.findOne({ sectionId: s1.sectionId }).lean()).sectionStatus).toBe(
      'DELETED'
    );
    expect((await Section.findOne({ sectionId: s2.sectionId }).lean()).sectionStatus).toBe(
      'DELETED'
    );
  });
});
