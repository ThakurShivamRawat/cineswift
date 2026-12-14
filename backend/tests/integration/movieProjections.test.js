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
import { Projection } from '../../src/modules/metadata/metadata.model.js';
import { Movie } from '../../src/modules/movies/movie.model.js';
import { MovieRelease } from '../../src/modules/movies/movieRelease.model.js';
import { MovieProjection } from '../../src/modules/movies/movieProjection.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 2b Movie Projections API (/api/movies/:movieId/projections) & Projection Wiring', () => {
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
      Projection.deleteMany({}),
      Movie.deleteMany({}),
      MovieRelease.deleteMany({}),
      MovieProjection.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Projection.deleteMany({}),
      Movie.deleteMany({}),
      MovieRelease.deleteMany({}),
      MovieProjection.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role) {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'ProjPass123!';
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

  async function seedProjection(name, status = 'ACTIVE') {
    const upper = name.trim().toUpperCase();
    const projectionId = await getNextSequence('projections');
    return Projection.create({
      projectionId,
      projectionName: upper,
      normalizedName: upper.toLowerCase(),
      projectionStatus: status
    });
  }

  async function seedMovie(title, status = 'ACTIVE') {
    const movieId = await getNextSequence('movies');
    return Movie.create({
      movieId,
      movieTitle: title,
      movieDescription: 'Test movie',
      movieStatus: status
    });
  }

  it('enforces 401/403 on write operations and rejects invalid Bearer tokens on public GET', async () => {
    const custToken = await seedUserAndLogin('CUSTOMER');
    const hostToken = await seedUserAndLogin('HOST');
    const movie = await seedMovie('Guard Movie');

    const base = `/api/movies/${movie.movieId}/projections`;

    const invalidGet = await request(app).get(base).set('Authorization', 'Bearer bad.jwt');
    expect(invalidGet.status).toBe(401);
    expect(invalidGet.body.code).toBe('AUTH_UNAUTHORIZED');

    expect((await request(app).post(base).send({ projectionId: 1 })).status).toBe(401);
    expect((await request(app).delete(`${base}/1`)).status).toBe(401);

    for (const token of [custToken, hostToken]) {
      expect(
        (await request(app).post(base).set('Authorization', `Bearer ${token}`).send({ projectionId: 1 })).status
      ).toBe(403);
      expect(
        (await request(app).delete(`${base}/1`).set('Authorization', `Bearer ${token}`)).status
      ).toBe(403);
    }
  });

  it('validates POST addProjectionToMovie rules: 400, 404, 409 inactive, 409 duplicate, and 201 ordered list', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const movie = await seedMovie('Projection Movie');
    const imax = await seedProjection('IMAX LASER', 'ACTIVE');
    const twoD = await seedProjection('2D', 'ACTIVE');
    const inactiveProj = await seedProjection('LEGACY 35MM', 'INACTIVE');

    // Validation error (400)
    const badBody = await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({});
    expect(badBody.status).toBe(400);
    expect(badBody.body.code).toBe('VALIDATION_ERROR');

    // Missing movie -> 404
    const missingMovie = await request(app)
      .post('/api/movies/999999/projections')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: imax.projectionId });
    expect(missingMovie.status).toBe(404);

    // Missing projection -> 404
    const missingProj = await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: 999999 });
    expect(missingProj.status).toBe(404);

    // Inactive projection -> 409 CONFLICT
    const inactiveAttempt = await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: inactiveProj.projectionId });
    expect(inactiveAttempt.status).toBe(409);
    expect(inactiveAttempt.body.code).toBe('CONFLICT');

    // Add IMAX LASER then 2D -> 201 Created
    const add1 = await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: imax.projectionId });
    expect(add1.status).toBe(201);
    expect(add1.body.projectionId).toBe(imax.projectionId);
    expect(add1.body.projectionName).toBe('IMAX LASER');
    expect(add1.body.projectionStatus).toBe('ACTIVE');

    const add2 = await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: twoD.projectionId });
    expect(add2.status).toBe(201);

    // Duplicate link -> 409 CONFLICT
    const dup = await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: imax.projectionId });
    expect(dup.status).toBe(409);
    expect(dup.body.code).toBe('CONFLICT');

    // Public list ordered ascending by projectionName ("2D" before "IMAX LASER")
    const listRes = await request(app).get(`/api/movies/${movie.movieId}/projections`);
    expect(listRes.status).toBe(200);
    expect(listRes.body.map((p) => p.projectionName)).toEqual(['2D', 'IMAX LASER']);
  });

  it('handles visibility after projection deactivation, projection delete dependency guard (409), and GET /api/movies?projectionId', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const custToken = await seedUserAndLogin('CUSTOMER');

    const movieA = await seedMovie('Filter Proj Movie A', 'ACTIVE');
    const movieB = await seedMovie('Filter Proj Movie B', 'ACTIVE');
    const imax = await seedProjection('IMAX 3D', 'ACTIVE');
    const fourDx = await seedProjection('4DX', 'ACTIVE');

    await request(app)
      .post(`/api/movies/${movieA.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: imax.projectionId });
    await request(app)
      .post(`/api/movies/${movieA.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: fourDx.projectionId });

    // GET /api/movies?projectionId filters only movieA
    const movieFilter = await request(app).get(`/api/movies?projectionId=${imax.projectionId}`);
    expect(movieFilter.status).toBe(200);
    expect(movieFilter.body.totalElements).toBe(1);
    expect(movieFilter.body.content.map((m) => m.movieId)).toEqual([movieA.movieId]);
    expect(movieB.movieId).not.toBe(movieA.movieId);

    // Deleting projection referenced by movieA -> 409 CONFLICT
    const delProjBlocked = await request(app)
      .delete(`/api/projections/${imax.projectionId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delProjBlocked.status).toBe(409);
    expect(delProjBlocked.body.code).toBe('CONFLICT');

    // Deactivating projection (not blocked by MovieProjection link; Show guard only) -> 204
    const deactProj = await request(app)
      .post(`/api/projections/${imax.projectionId}/deactivate`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(deactProj.status).toBe(204);

    // Public/Customer GET /api/movies/:id/projections hides INACTIVE projection; ADMIN sees both
    const custList = await request(app)
      .get(`/api/movies/${movieA.movieId}/projections`)
      .set('Authorization', `Bearer ${custToken}`);
    expect(custList.status).toBe(200);
    expect(custList.body.map((p) => p.projectionId)).toEqual([fourDx.projectionId]);

    const adminList = await request(app)
      .get(`/api/movies/${movieA.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminList.status).toBe(200);
    expect(adminList.body.map((p) => p.projectionId)).toEqual([fourDx.projectionId, imax.projectionId]);

    // Remove imax link from movieA -> 204; repeat -> 404 RESOURCE_NOT_FOUND
    const delLink = await request(app)
      .delete(`/api/movies/${movieA.movieId}/projections/${imax.projectionId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delLink.status).toBe(204);

    const delLinkAgain = await request(app)
      .delete(`/api/movies/${movieA.movieId}/projections/${imax.projectionId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delLinkAgain.status).toBe(404);
    expect(delLinkAgain.body.code).toBe('RESOURCE_NOT_FOUND');

    // Unlinked projection can now be deleted -> 204
    const delProjOk = await request(app)
      .delete(`/api/projections/${imax.projectionId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delProjOk.status).toBe(204);

    // Missing movie/projection checks on DELETE
    expect(
      (await request(app)
        .delete(`/api/movies/999999/projections/${fourDx.projectionId}`)
        .set('Authorization', `Bearer ${adminToken}`)).status
    ).toBe(404);
    expect(
      (await request(app)
        .delete(`/api/movies/${movieA.movieId}/projections/999999`)
        .set('Authorization', `Bearer ${adminToken}`)).status
    ).toBe(404);
  });
});
