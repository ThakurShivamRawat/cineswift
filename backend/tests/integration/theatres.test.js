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

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 3 Theatre Module Core Slice (/api/theatres)', () => {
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
      Theatre.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Theatre.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role, status = 'ACTIVE') {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'TheatrePass123!';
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

  function makePayload(overrides = {}) {
    return {
      theatreName: 'PVR Forum Mall',
      theatreLatitude: 12.9352,
      theatreLongitude: 77.6245,
      state: 'Karnataka',
      addressLine: 'Hosur Road',
      locality: 'Koramangala',
      pincode: '560095',
      city: 'Bangalore',
      ...overrides
    };
  }

  it('enforces RBAC & ownership rules across create, getById, mine, update, deactivate, reactivate, delete, and restore', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    // Unauthenticated POST/mine/getById -> 401
    expect((await request(app).post('/api/theatres').send(makePayload())).status).toBe(401);
    expect((await request(app).get('/api/theatres/mine')).status).toBe(401);
    expect((await request(app).get('/api/theatres/1')).status).toBe(401);

    // CUSTOMER cannot create (403)
    expect(
      (await request(app).post('/api/theatres').set('Authorization', `Bearer ${customer.token}`).send(makePayload())).status
    ).toBe(403);

    // ADMIN creating without valid active HOST ownerUserId -> 400 VALIDATION_ERROR
    const adminNoOwner = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send(makePayload());
    expect(adminNoOwner.status).toBe(400);
    expect(adminNoOwner.body.code).toBe('VALIDATION_ERROR');

    const adminCustomerOwner = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send(makePayload({ ownerUserId: customer.userId }));
    expect(adminCustomerOwner.status).toBe(400);

    // HOST creates theatre -> 201 Created, ownerUserId forced to host1.userId
    const created = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host1.token}`)
      .send(makePayload({ ownerUserId: host2.userId }));
    expect(created.status).toBe(201);
    expect(typeof created.body.theatreId).toBe('number');
    expect(created.body.ownerUserId).toBe(host1.userId);
    expect(created.body.theatreStatus).toBe('ACTIVE');

    const theatreId = created.body.theatreId;

    // CUSTOMER GET /:id receives TheatrePublicResponse (no ownerUserId)
    const custDetail = await request(app)
      .get(`/api/theatres/${theatreId}`)
      .set('Authorization', `Bearer ${customer.token}`);
    expect(custDetail.status).toBe(200);
    expect(custDetail.body.theatreId).toBe(theatreId);
    expect(custDetail.body.ownerUserId).toBeUndefined();

    // HOST2 (non-owner) receives 403 ACCESS_DENIED on GET/PUT/deactivate/reactivate/DELETE
    expect(
      (await request(app).get(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${host2.token}`)).status
    ).toBe(403);
    expect(
      (await request(app).put(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${host2.token}`).send(makePayload({ theatreName: 'Hijack' }))).status
    ).toBe(403);
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/deactivate`).set('Authorization', `Bearer ${host2.token}`)).status
    ).toBe(403);
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/reactivate`).set('Authorization', `Bearer ${host2.token}`)).status
    ).toBe(403);
    expect(
      (await request(app).delete(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${host2.token}`)).status
    ).toBe(403);

    // HOST1 cannot transfer ownership (403); ADMIN can transfer ownership (200)
    expect(
      (await request(app)
        .put(`/api/theatres/${theatreId}`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send(makePayload({ ownerUserId: host2.userId }))).status
    ).toBe(403);

    const adminTransfer = await request(app)
      .put(`/api/theatres/${theatreId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send(makePayload({ theatreName: 'Transferred Cinema', ownerUserId: host2.userId }));
    expect(adminTransfer.status).toBe(200);
    expect(adminTransfer.body.ownerUserId).toBe(host2.userId);
    expect(adminTransfer.body.theatreName).toBe('Transferred Cinema');
  });

  it('supports public/host/admin listing, distinct active cities, and nearby Haversine search', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');

    // Theatre 1 in Bangalore (~1.4 km from 12.9352, 77.6245 -> MG Road)
    await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host1.token}`)
      .send(
        makePayload({
          theatreName: 'Bangalore Central',
          theatreLatitude: 12.9716,
          theatreLongitude: 77.5946,
          city: 'Bangalore'
        })
      );

    // Theatre 2 in Mumbai
    const t2 = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host2.token}`)
      .send(
        makePayload({
          theatreName: 'Mumbai IMAX',
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          city: 'Mumbai',
          state: 'Maharashtra',
          locality: 'Lower Parel',
          pincode: '400013'
        })
      );

    // Theatre 3 in Chennai (INACTIVE)
    const t3 = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host1.token}`)
      .send(
        makePayload({
          theatreName: 'Chennai Inactive',
          theatreLatitude: 13.0827,
          theatreLongitude: 80.2707,
          city: 'Chennai',
          state: 'Tamil Nadu',
          locality: 'T Nagar',
          pincode: '600017'
        })
      );
    await request(app)
      .post(`/api/theatres/${t3.body.theatreId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`);

    // GET /api/theatres/cities -> active distinct sorted cities only
    const citiesRes = await request(app).get('/api/theatres/cities');
    expect(citiesRes.status).toBe(200);
    expect(citiesRes.body).toEqual(['Bangalore', 'Mumbai']);

    // Public GET /api/theatres -> ACTIVE only, TheatrePublicResponse
    const pubList = await request(app).get('/api/theatres');
    expect(pubList.status).toBe(200);
    expect(pubList.body).toHaveLength(2);
    expect(pubList.body[0].ownerUserId).toBeUndefined();

    // Public filter by non-ACTIVE status -> []
    expect((await request(app).get('/api/theatres?status=INACTIVE')).body).toEqual([]);

    // Public search by city
    const pubCity = await request(app).get('/api/theatres?city=mumbai');
    expect(pubCity.status).toBe(200);
    expect(pubCity.body).toHaveLength(1);
    expect(pubCity.body[0].theatreId).toBe(t2.body.theatreId);

    // HOST GET /api/theatres -> returns only host1's theatres (active + inactive, excluding deleted)
    const hostList = await request(app)
      .get('/api/theatres')
      .set('Authorization', `Bearer ${host1.token}`);
    expect(hostList.status).toBe(200);
    expect(hostList.body).toHaveLength(2);

    // ADMIN GET /api/theatres?status=INACTIVE -> returns t3
    const adminFiltered = await request(app)
      .get('/api/theatres?status=INACTIVE')
      .set('Authorization', `Bearer ${admin.token}`);
    expect(adminFiltered.status).toBe(200);
    expect(adminFiltered.body.map((t) => t.theatreId)).toEqual([t3.body.theatreId]);

    // GET /api/theatres/nearby around Bangalore (12.9716, 77.5946) within 15 km
    const nearby = await request(app).get(
      '/api/theatres/nearby?latitude=12.9716&longitude=77.5946&radiusKm=15'
    );
    expect(nearby.status).toBe(200);
    expect(nearby.body.totalElements).toBe(1);
    expect(nearby.body.content[0].theatreName).toBe('Bangalore Central');
    expect(nearby.body.content[0].distanceKm).toBe(0);
  });

  it('supports three-state lifecycle (ACTIVE/INACTIVE/DELETED), restore, and HostAccountDeactivatedEvent cascade', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const created = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host.token}`)
      .send(makePayload({ theatreName: 'Lifecycle Multiplex' }));
    const theatreId = created.body.theatreId;

    // Deactivate -> 204 (and idempotent repeat -> 204)
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/deactivate`).set('Authorization', `Bearer ${host.token}`)).status
    ).toBe(204);
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/deactivate`).set('Authorization', `Bearer ${host.token}`)).status
    ).toBe(204);

    // Reactivate -> 200 ACTIVE
    const reactivated = await request(app)
      .post(`/api/theatres/${theatreId}/reactivate`)
      .set('Authorization', `Bearer ${host.token}`);
    expect(reactivated.status).toBe(200);
    expect(reactivated.body.theatreStatus).toBe('ACTIVE');

    // Soft DELETE -> 204; non-admin sees 404 thereafter, ADMIN sees DELETED & can idempotently delete again
    expect(
      (await request(app).delete(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${host.token}`)).status
    ).toBe(204);
    expect(
      (await request(app).get(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${host.token}`)).status
    ).toBe(404);
    expect(
      (await request(app).delete(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${host.token}`)).status
    ).toBe(404);

    const adminDeleted = await request(app)
      .get(`/api/theatres/${theatreId}`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(adminDeleted.status).toBe(200);
    expect(adminDeleted.body.theatreStatus).toBe('DELETED');

    expect(
      (await request(app).delete(`/api/theatres/${theatreId}`).set('Authorization', `Bearer ${admin.token}`)).status
    ).toBe(204);
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/deactivate`).set('Authorization', `Bearer ${admin.token}`)).status
    ).toBe(409);

    // Restore: forbidden for HOST and CUSTOMER (403); succeeds for ADMIN (200)
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/restore`).set('Authorization', `Bearer ${host.token}`)).status
    ).toBe(403);
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/restore`).set('Authorization', `Bearer ${customer.token}`)).status
    ).toBe(403);

    const restored = await request(app)
      .post(`/api/theatres/${theatreId}/restore`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(restored.status).toBe(200);
    expect(restored.body.theatreStatus).toBe('ACTIVE');

    // Suspending HOST cascades INACTIVE to all owned theatres and blocks reactivation/restore until host reactivated
    expect(
      (await request(app).put(`/api/users/${host.userId}/suspend`).set('Authorization', `Bearer ${admin.token}`)).status
    ).toBe(200);

    const afterHostSuspend = await request(app)
      .get(`/api/theatres/${theatreId}`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(afterHostSuspend.body.theatreStatus).toBe('INACTIVE');

    // Admin reactivate theatre while host is SUSPENDED -> 409 CONFLICT
    expect(
      (await request(app).post(`/api/theatres/${theatreId}/reactivate`).set('Authorization', `Bearer ${admin.token}`)).status
    ).toBe(409);

    // Reactivate host, then theatre reactivation succeeds!
    await request(app).put(`/api/users/${host.userId}/reactivate`).set('Authorization', `Bearer ${admin.token}`);
    const afterHostReactivate = await request(app)
      .post(`/api/theatres/${theatreId}/reactivate`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect(afterHostReactivate.status).toBe(200);
    expect(afterHostReactivate.body.theatreStatus).toBe('ACTIVE');
  });
});
