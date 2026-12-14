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

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 3 Auditorium Slice (/api/theatres/:theatreId/auditoriums & /api/auditoriums)', () => {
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
      Auditorium.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Theatre.deleteMany({}),
      Auditorium.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role, status = 'ACTIVE') {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'AudPass123!';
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

  async function createTheatreForHost(hostToken, name = 'Grand Cinema') {
    const res = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${hostToken}`)
      .send({
        theatreName: name,
        theatreLatitude: 19.076,
        theatreLongitude: 72.8777,
        state: 'Maharashtra',
        addressLine: '100 Marine Lines',
        locality: 'Churchgate',
        pincode: '400020',
        city: 'Mumbai'
      });
    expect(res.status).toBe(201);
    return res.body;
  }

  it('enforces auth, RBAC, ownership, parent ACTIVE checks, and unique name conflicts', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const theatre = await createTheatreForHost(host1.token);

    // Unauthenticated requests -> 401
    expect(
      (
        await request(app)
          .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
          .send({ auditoriumName: 'Screen 1', rows: 10, columns: 15 })
      ).status
    ).toBe(401);
    expect(
      (await request(app).get(`/api/theatres/${theatre.theatreId}/auditoriums`)).status
    ).toBe(401);
    expect((await request(app).get('/api/auditoriums/1')).status).toBe(401);

    // Customer / non-owning host forbidden on create -> 403
    expect(
      (
        await request(app)
          .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
          .set('Authorization', `Bearer ${customer.token}`)
          .send({ auditoriumName: 'Screen 1', rows: 10, columns: 15 })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
          .set('Authorization', `Bearer ${host2.token}`)
          .send({ auditoriumName: 'Screen 1', rows: 10, columns: 15 })
      ).status
    ).toBe(403);

    // Invalid body / missing theatre -> 400 / 404
    expect(
      (
        await request(app)
          .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ auditoriumName: '   ', rows: 0, columns: 10 })
      ).status
    ).toBe(400);
    expect(
      (
        await request(app)
          .post('/api/theatres/99999/auditoriums')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ auditoriumName: 'Screen 1', rows: 10, columns: 15 })
      ).status
    ).toBe(404);

    // Host1 creates Screen 1 -> 201
    const created = await request(app)
      .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: '  Screen 1  ', rows: 10, columns: 15 });
    expect(created.status).toBe(201);
    expect(created.body).toMatchObject({
      theatreId: theatre.theatreId,
      auditoriumName: 'Screen 1',
      auditoriumStatus: 'ACTIVE',
      rows: 10,
      columns: 15
    });
    expect(typeof created.body.auditoriumId).toBe('number');

    // Duplicate name in same theatre -> 409 CONFLICT
    const duplicate = await request(app)
      .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 1', rows: 8, columns: 12 });
    expect(duplicate.status).toBe(409);
    expect(duplicate.body.code).toBe('CONFLICT');

    // Admin can create second auditorium in host1's theatre
    const adminCreated = await request(app)
      .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ auditoriumName: 'IMAX Laser', rows: 15, columns: 24 });
    expect(adminCreated.status).toBe(201);

    // Non-owner host2 and customer forbidden on update/deactivate/reactivate/delete/restore
    const audId = created.body.auditoriumId;
    expect(
      (
        await request(app)
          .put(`/api/auditoriums/${audId}`)
          .set('Authorization', `Bearer ${host2.token}`)
          .send({ auditoriumName: 'Hijacked', rows: 10, columns: 15 })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${audId}/deactivate`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${audId}/restore`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(403);

    // Deactivating parent theatre blocks new auditorium creation -> 409 CONFLICT
    const deactTheatre = await request(app)
      .post(`/api/theatres/${theatre.theatreId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(deactTheatre.status).toBe(204);

    const blockedCreate = await request(app)
      .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 3', rows: 8, columns: 8 });
    expect(blockedCreate.status).toBe(409);
  });

  it('supports visibility filtering, updates, three-state lifecycle, restore, and Theatre/Host cascades', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const theatre = await createTheatreForHost(host1.token, 'Nexus Cineplex');
    const screen1 = (
      await request(app)
        .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({ auditoriumName: 'Screen 1', rows: 10, columns: 12 })
    ).body;
    const screen2 = (
      await request(app)
        .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({ auditoriumName: 'Screen 2', rows: 8, columns: 10 })
    ).body;

    // Update Screen 1 dimensions and reject colliding name with Screen 2
    const collideUpdate = await request(app)
      .put(`/api/auditoriums/${screen1.auditoriumId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 2', rows: 12, columns: 14 });
    expect(collideUpdate.status).toBe(409);

    const updated = await request(app)
      .put(`/api/auditoriums/${screen1.auditoriumId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Audi 1 VIP', rows: 12, columns: 14 });
    expect(updated.status).toBe(200);
    expect(updated.body.auditoriumName).toBe('Audi 1 VIP');
    expect(updated.body.rows).toBe(12);
    expect(updated.body.columns).toBe(14);

    // Deactivate Screen 2 -> idempotent 204
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${screen2.auditoriumId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${screen2.auditoriumId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);

    // Customer & non-owner host see only Screen 1; owner host & admin see both; getById mirrors rules
    const custList = await request(app)
      .get(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${customer.token}`);
    expect(custList.status).toBe(200);
    expect(custList.body.map((a) => a.auditoriumId)).toEqual([screen1.auditoriumId]);

    const otherHostList = await request(app)
      .get(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host2.token}`);
    expect(otherHostList.body.map((a) => a.auditoriumId)).toEqual([screen1.auditoriumId]);

    const ownerList = await request(app)
      .get(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(ownerList.body.map((a) => a.auditoriumId)).toEqual([
      screen1.auditoriumId,
      screen2.auditoriumId
    ]);

    expect(
      (
        await request(app)
          .get(`/api/auditoriums/${screen2.auditoriumId}`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(404);
    expect(
      (
        await request(app)
          .get(`/api/auditoriums/${screen2.auditoriumId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(200);

    // Soft-delete Screen 2 -> hidden from owner host, visible only to admin
    expect(
      (
        await request(app)
          .delete(`/api/auditoriums/${screen2.auditoriumId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .delete(`/api/auditoriums/${screen2.auditoriumId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(404);
    expect(
      (
        await request(app)
          .delete(`/api/auditoriums/${screen2.auditoriumId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);

    const ownerListAfterDelete = await request(app)
      .get(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(ownerListAfterDelete.body.map((a) => a.auditoriumId)).toEqual([screen1.auditoriumId]);

    const adminListAfterDelete = await request(app)
      .get(`/api/theatres/${theatre.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(adminListAfterDelete.body).toHaveLength(2);
    expect(adminListAfterDelete.body[1].auditoriumStatus).toBe('DELETED');

    // Admin deactivating DELETED auditorium -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${screen2.auditoriumId}/deactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Deactivate parent theatre cascades INACTIVE to Screen 1 (Screen 2 remains DELETED)
    expect(
      (
        await request(app)
          .post(`/api/theatres/${theatre.theatreId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);

    const screen1AfterCascade = await Auditorium.findOne({ auditoriumId: screen1.auditoriumId }).lean();
    expect(screen1AfterCascade.auditoriumStatus).toBe('INACTIVE');

    // Reactivate/restore auditorium blocked while parent theatre is INACTIVE -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${screen1.auditoriumId}/reactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${screen2.auditoriumId}/restore`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Reactivate theatre -> auditoriums can be reactivated/restored individually
    expect(
      (
        await request(app)
          .post(`/api/theatres/${theatre.theatreId}/reactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(200);

    const reactivatedS1 = await request(app)
      .post(`/api/auditoriums/${screen1.auditoriumId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(reactivatedS1.status).toBe(200);
    expect(reactivatedS1.body.auditoriumStatus).toBe('ACTIVE');

    const restoredS2 = await request(app)
      .post(`/api/auditoriums/${screen2.auditoriumId}/restore`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(restoredS2.status).toBe(200);
    expect(restoredS2.body.auditoriumStatus).toBe('ACTIVE');

    // Host suspension cascades INACTIVE to theatre AND its active auditoriums
    const suspendHost = await request(app)
      .put(`/api/users/${host1.userId}/suspend`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(suspendHost.status).toBe(200);

    const s1AfterHostSuspend = await Auditorium.findOne({ auditoriumId: screen1.auditoriumId }).lean();
    const s2AfterHostSuspend = await Auditorium.findOne({ auditoriumId: screen2.auditoriumId }).lean();
    expect(s1AfterHostSuspend.auditoriumStatus).toBe('INACTIVE');
    expect(s2AfterHostSuspend.auditoriumStatus).toBe('INACTIVE');

    // Delete theatre cascades DELETED to auditoriums
    expect(
      (
        await request(app)
          .delete(`/api/theatres/${theatre.theatreId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);

    const s1AfterDelete = await Auditorium.findOne({ auditoriumId: screen1.auditoriumId }).lean();
    expect(s1AfterDelete.auditoriumStatus).toBe('DELETED');
  });
});
