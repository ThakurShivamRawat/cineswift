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
import { Seat } from '../../src/modules/theatres/seat.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 3 Seats Slice (/api/sections/:sectionId/seats & /api/seats)', () => {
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
      Section.deleteMany({}),
      Seat.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Theatre.deleteMany({}),
      Auditorium.deleteMany({}),
      Section.deleteMany({}),
      Seat.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role, status = 'ACTIVE') {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'SeatPass123!';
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

  async function createHierarchy(hostToken) {
    const theatre = (
      await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreName: 'Metro IMAX',
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          state: 'Maharashtra',
          addressLine: '10 Apollo Bunder',
          locality: 'Colaba',
          pincode: '400001',
          city: 'Mumbai'
        })
    ).body;

    const aud = (
      await request(app)
        .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ auditoriumName: 'Screen 1', rows: 5, columns: 6 })
    ).body;

    const sec1 = (
      await request(app)
        .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ sectionName: 'Gold' })
    ).body;

    const sec2 = (
      await request(app)
        .post(`/api/auditoriums/${aud.auditoriumId}/sections`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ sectionName: 'Platinum' })
    ).body;

    return { theatre, aud, sec1, sec2 };
  }

  it('enforces auth, RBAC, ADMIN-only DELETE, grid bounds, auditorium shrink conflicts, and uniqueness', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const { aud, sec1, sec2 } = await createHierarchy(host1.token);

    // Unauthenticated -> 401
    expect(
      (
        await request(app)
          .post(`/api/sections/${sec1.sectionId}/seats`)
          .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
      ).status
    ).toBe(401);
    expect((await request(app).get(`/api/sections/${sec1.sectionId}/seats`)).status).toBe(401);
    expect((await request(app).get('/api/seats/1')).status).toBe(401);

    // Customer & non-owner host forbidden -> 403
    expect(
      (
        await request(app)
          .post(`/api/sections/${sec1.sectionId}/seats`)
          .set('Authorization', `Bearer ${customer.token}`)
          .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/sections/${sec1.sectionId}/seats`)
          .set('Authorization', `Bearer ${host2.token}`)
          .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
      ).status
    ).toBe(403);

    // Out-of-bounds 0-indexed coordinates (rows=5, cols=6 -> max gridRow=4, gridCol=5) -> 400 VALIDATION_ERROR
    const badRow = await request(app)
      .post(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'F', seatPosition: 1, gridRow: 5, gridCol: 0 });
    expect(badRow.status).toBe(400);
    expect(badRow.body.code).toBe('VALIDATION_ERROR');

    const badCol = await request(app)
      .post(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 7, gridRow: 0, gridCol: 6 });
    expect(badCol.status).toBe(400);
    expect(badCol.body.code).toBe('VALIDATION_ERROR');

    // Missing section -> 404
    expect(
      (
        await request(app)
          .post('/api/sections/99999/seats')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
      ).status
    ).toBe(404);

    // Create seat -> 201
    const seat1 = await request(app)
      .post(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: '  A  ', seatPosition: 1, gridRow: 3, gridCol: 4 });
    expect(seat1.status).toBe(201);
    expect(seat1.body).toMatchObject({
      sectionId: sec1.sectionId,
      rowName: 'A',
      seatPosition: 1,
      seatStatus: 'ACTIVE',
      gridRow: 3,
      gridCol: 4
    });
    expect(typeof seat1.body.seatId).toBe('number');

    // Duplicate grid coordinate even across different section in same auditorium -> 409 CONFLICT
    const gridCollision = await request(app)
      .post(`/api/sections/${sec2.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'P', seatPosition: 1, gridRow: 3, gridCol: 4 });
    expect(gridCollision.status).toBe(409);
    expect(gridCollision.body.code).toBe('CONFLICT');

    // Duplicate physical (rowName, seatPosition) in same section -> 409 CONFLICT
    const physicalCollision = await request(app)
      .post(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 1 });
    expect(physicalCollision.status).toBe(409);
    expect(physicalCollision.body.code).toBe('CONFLICT');

    // Same physical label A1 IS allowed in a different section (sec2) at a free grid cell
    const crossSecSameLabel = await request(app)
      .post(`/api/sections/${sec2.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 1 });
    expect(crossSecSameLabel.status).toBe(201);

    // Shrinking parent auditorium rows or columns below existing seats (gridRow=3, gridCol=4) -> 409 CONFLICT
    const shrinkRows = await request(app)
      .put(`/api/auditoriums/${aud.auditoriumId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 1', rows: 3, columns: 6 });
    expect(shrinkRows.status).toBe(409);

    const shrinkCols = await request(app)
      .put(`/api/auditoriums/${aud.auditoriumId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 1', rows: 5, columns: 4 });
    expect(shrinkCols.status).toBe(409);

    // Exact boundary fit (rows=4, cols=5 for gridRow=3, gridCol=4) succeeds -> 200
    const shrinkFit = await request(app)
      .put(`/api/auditoriums/${aud.auditoriumId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 1', rows: 4, columns: 5 });
    expect(shrinkFit.status).toBe(200);

    // Non-owner host & customer forbidden on update/deactivate/reactivate/restore; ADMIN-only delete
    const seat1Id = seat1.body.seatId;
    expect(
      (
        await request(app)
          .put(`/api/seats/${seat1Id}`)
          .set('Authorization', `Bearer ${host2.token}`)
          .send({ rowName: 'B', seatPosition: 1, gridRow: 1, gridCol: 1 })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/seats/${seat1Id}/deactivate`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .delete(`/api/seats/${seat1Id}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post(`/api/seats/${seat1Id}/restore`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(403);

    // Parent section inactive blocks creating seat -> 409 CONFLICT
    await request(app)
      .post(`/api/sections/${sec1.sectionId}/deactivate`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(
      (
        await request(app)
          .post(`/api/sections/${sec1.sectionId}/seats`)
          .set('Authorization', `Bearer ${admin.token}`)
          .send({ rowName: 'B', seatPosition: 2, gridRow: 1, gridCol: 2 })
      ).status
    ).toBe(409);
  });

  it('supports visibility, updates, lifecycle, restore conflict guards, and full hierarchy cascades', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const { theatre, aud, sec1 } = await createHierarchy(host1.token);

    const s1 = (
      await request(app)
        .post(`/api/sections/${sec1.sectionId}/seats`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
    ).body;
    const s2 = (
      await request(app)
        .post(`/api/sections/${sec1.sectionId}/seats`)
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ rowName: 'A', seatPosition: 2, gridRow: 0, gridCol: 1 })
    ).body;

    // Self-update without changing coordinates succeeds -> 200
    const selfUpdate = await request(app)
      .put(`/api/seats/${s1.seatId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 });
    expect(selfUpdate.status).toBe(200);

    // Update s1 colliding with s2 -> 409; valid move -> 200
    expect(
      (
        await request(app)
          .put(`/api/seats/${s1.seatId}`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ rowName: 'A', seatPosition: 2, gridRow: 1, gridCol: 0 })
      ).status
    ).toBe(409);

    const movedS1 = await request(app)
      .put(`/api/seats/${s1.seatId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'B', seatPosition: 1, gridRow: 1, gridCol: 0 });
    expect(movedS1.status).toBe(200);
    expect(movedS1.body).toMatchObject({
      rowName: 'B',
      seatPosition: 1,
      gridRow: 1,
      gridCol: 0
    });

    // Deactivate s2 -> visibility filtering
    expect(
      (
        await request(app)
          .post(`/api/seats/${s2.seatId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);

    const custList = await request(app)
      .get(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${customer.token}`);
    expect(custList.body.map((s) => s.seatId)).toEqual([s1.seatId]);

    const otherHostList = await request(app)
      .get(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${host2.token}`);
    expect(otherHostList.body.map((s) => s.seatId)).toEqual([s1.seatId]);

    const ownerList = await request(app)
      .get(`/api/sections/${sec1.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(ownerList.body.map((s) => s.seatId)).toEqual([s1.seatId, s2.seatId]);

    expect(
      (
        await request(app)
          .get(`/api/seats/${s2.seatId}`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(404);
    expect(
      (
        await request(app)
          .get(`/api/seats/${s2.seatId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(200);

    // Delete s2 -> deleted seat releases grid (0, 1) and label A2 for reuse
    expect(
      (
        await request(app)
          .delete(`/api/seats/${s2.seatId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);

    expect(
      (
        await request(app)
          .post(`/api/seats/${s2.seatId}/reactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(404);
    expect(
      (
        await request(app)
          .post(`/api/seats/${s2.seatId}/reactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Create s3 reusing s2's released coordinate (0,1) -> 201, then restore s2 hits 409 CONFLICT
    const s3 = (
      await request(app)
        .post(`/api/sections/${sec1.sectionId}/seats`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({ rowName: 'A', seatPosition: 2, gridRow: 0, gridCol: 1 })
    ).body;
    expect(s3.seatId).toBeGreaterThan(0);

    expect(
      (
        await request(app)
          .post(`/api/seats/${s2.seatId}/restore`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Delete s3 so s2 can now be restored -> 200 ACTIVE
    await request(app)
      .delete(`/api/seats/${s3.seatId}`)
      .set('Authorization', `Bearer ${admin.token}`);
    const restoredS2 = await request(app)
      .post(`/api/seats/${s2.seatId}/restore`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(restoredS2.status).toBe(200);
    expect(restoredS2.body.seatStatus).toBe('ACTIVE');

    // Deactivate Section -> cascades INACTIVE to seats; reactivate blocked while Section is INACTIVE
    expect(
      (
        await request(app)
          .post(`/api/sections/${sec1.sectionId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect((await Seat.findOne({ seatId: s1.seatId }).lean()).seatStatus).toBe('INACTIVE');
    expect(
      (
        await request(app)
          .post(`/api/seats/${s1.seatId}/reactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);

    // Reactivate Section & Seat -> Host suspension cascades Theatre -> Auditorium -> Section -> Seat INACTIVE
    await request(app)
      .post(`/api/sections/${sec1.sectionId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    await request(app)
      .post(`/api/seats/${s1.seatId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect((await Seat.findOne({ seatId: s1.seatId }).lean()).seatStatus).toBe('ACTIVE');

    expect(
      (
        await request(app)
          .put(`/api/users/${host1.userId}/suspend`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(200);
    expect((await Seat.findOne({ seatId: s1.seatId }).lean()).seatStatus).toBe('INACTIVE');

    // Delete Theatre -> cascades DELETED down to Auditorium -> Section -> Seat
    expect(
      (
        await request(app)
          .delete(`/api/theatres/${theatre.theatreId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);
    expect((await Seat.findOne({ seatId: s1.seatId }).lean()).seatStatus).toBe('DELETED');
    expect((await Seat.findOne({ seatId: s2.seatId }).lean()).seatStatus).toBe('DELETED');

    // Quick sanity on auditoriumId persistence
    const audSeat = await Seat.findOne({ seatId: s1.seatId }).lean();
    expect(audSeat.auditoriumId).toBe(aud.auditoriumId);
  });
});
