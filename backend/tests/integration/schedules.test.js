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
import { Certificate, Genre, Language } from '../../src/modules/metadata/metadata.model.js';
import { Movie } from '../../src/modules/movies/movie.model.js';
import { MovieRelease } from '../../src/modules/movies/movieRelease.model.js';
import { Schedule } from '../../src/modules/schedules/schedule.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

function addDays(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function getFutureFriday(weeksAhead = 2) {
  const istToday = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Kolkata',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(new Date());
  const [y, m, d] = istToday.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay(); // 5 = Friday
  const deltaToNextFri = ((5 - dow + 7) % 7) || 7;
  return addDays(istToday, deltaToNextFri + (weeksAhead - 1) * 7);
}

describe('Phase 4 Core Schedules Slice (/api/schedules)', () => {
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
      Genre.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Movie.deleteMany({}),
      MovieRelease.deleteMany({}),
      Schedule.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Theatre.deleteMany({}),
      Genre.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Movie.deleteMany({}),
      MovieRelease.deleteMany({}),
      Schedule.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role, status = 'ACTIVE') {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'SchedPass123!';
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

  async function seedTheatreAndMovieRelease(hostToken, adminToken) {
    const theatre = (
      await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreName: 'CineSwift Royal',
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          state: 'Maharashtra',
          addressLine: '10 Queen Rd',
          locality: 'Marine Drive',
          pincode: '400020',
          city: 'Mumbai'
        })
    ).body;

    const genre = (
      await request(app)
        .post('/api/genres')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ genreName: 'Action' })
    ).body;
    const lang = (
      await request(app)
        .post('/api/languages')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ languageName: 'Hindi' })
    ).body;
    const cert = (
      await request(app)
        .post('/api/certificates')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ certificateSymbol: 'UA', certificateDescription: 'Parental guidance' })
    ).body;

    const movie = (
      await request(app)
        .post('/api/movies')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({
          movieTitle: 'Skyline',
          movieDescription: 'Action thriller',
          posterUrls: [],
          trailerUrls: [],
          genreIds: [genre.genreId]
        })
    ).body;

    const release = (
      await request(app)
        .post(`/api/movies/${movie.movieId}/releases`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({
          languageId: lang.languageId,
          certificateId: cert.certificateId,
          movieDuration: 140,
          releaseDate: '2026-12-01'
        })
    ).body;

    return { theatre, movie, release };
  }

  it('enforces auth, RBAC, Friday-to-Thursday window rules, and overlap/duplicate prevention', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const { theatre } = await seedTheatreAndMovieRelease(host1.token, admin.token);
    const friday = getFutureFriday(2);
    const thursday = addDays(friday, 6);
    const bookingStart = addDays(friday, -3);

    // Unauth & customer / non-owner host -> 401 / 403
    expect(
      (
        await request(app).post('/api/schedules').send({
          theatreId: theatre.theatreId,
          fromDate: friday,
          toDate: thursday,
          bookingStartDate: bookingStart
        })
      ).status
    ).toBe(401);
    expect(
      (
        await request(app)
          .post('/api/schedules')
          .set('Authorization', `Bearer ${customer.token}`)
          .send({
            theatreId: theatre.theatreId,
            fromDate: friday,
            toDate: thursday,
            bookingStartDate: bookingStart
          })
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post('/api/schedules')
          .set('Authorization', `Bearer ${host2.token}`)
          .send({
            theatreId: theatre.theatreId,
            fromDate: friday,
            toDate: thursday,
            bookingStartDate: bookingStart
          })
      ).status
    ).toBe(403);

    // Non-Friday fromDate -> 400 VALIDATION_ERROR
    const badStartDay = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        theatreId: theatre.theatreId,
        fromDate: addDays(friday, 1), // Saturday
        toDate: addDays(friday, 7),
        bookingStartDate: friday
      });
    expect(badStartDay.status).toBe(400);
    expect(badStartDay.body.code).toBe('VALIDATION_ERROR');

    // toDate != fromDate + 6 -> 400
    expect(
      (
        await request(app)
          .post('/api/schedules')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({
            theatreId: theatre.theatreId,
            fromDate: friday,
            toDate: addDays(friday, 5),
            bookingStartDate: bookingStart
          })
      ).status
    ).toBe(400);

    // bookingStartDate earlier than 7 days before fromDate -> 400
    expect(
      (
        await request(app)
          .post('/api/schedules')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({
            theatreId: theatre.theatreId,
            fromDate: friday,
            toDate: thursday,
            bookingStartDate: addDays(friday, -8)
          })
      ).status
    ).toBe(400);

    // Past window -> 400
    expect(
      (
        await request(app)
          .post('/api/schedules')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({
            theatreId: theatre.theatreId,
            fromDate: '2020-01-03', // Friday in 2020
            toDate: '2020-01-09',
            bookingStartDate: '2020-01-01'
          })
      ).status
    ).toBe(400);

    // Valid creation -> 201 DRAFT
    const created = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        theatreId: theatre.theatreId,
        fromDate: friday,
        toDate: thursday,
        bookingStartDate: bookingStart
      });
    expect(created.status).toBe(201);
    expect(created.body).toMatchObject({
      theatreId: theatre.theatreId,
      fromDate: friday,
      toDate: thursday,
      bookingStartDate: bookingStart,
      scheduleStatus: 'DRAFT',
      movieReleases: []
    });
    expect(typeof created.body.scheduleId).toBe('number');

    // Duplicate/overlapping window in same theatre -> 409 CONFLICT
    const dup = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        theatreId: theatre.theatreId,
        fromDate: friday,
        toDate: thursday,
        bookingStartDate: bookingStart
      });
    expect(dup.status).toBe(409);
    expect(dup.body.code).toBe('CONFLICT');

    // GET /api/schedules without theatreId -> []
    const emptyQuery = await request(app).get('/api/schedules');
    expect(emptyQuery.status).toBe(200);
    expect(emptyQuery.body).toEqual([]);
  });

  it('supports movie release attachment, publish, update, visibility, lifecycle modes, host cascade, and delete', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const { theatre, movie, release } = await seedTheatreAndMovieRelease(host1.token, admin.token);
    const friday = getFutureFriday(2);
    const thursday = addDays(friday, 6);
    const bookingStart = addDays(friday, -3);

    const schedule = (
      await request(app)
        .post('/api/schedules')
        .set('Authorization', `Bearer ${host1.token}`)
        .send({
          theatreId: theatre.theatreId,
          fromDate: friday,
          toDate: thursday,
          bookingStartDate: bookingStart
        })
    ).body;

    // Public & customer & non-owner host cannot see DRAFT schedule
    expect((await request(app).get(`/api/schedules/${schedule.scheduleId}`)).status).toBe(404);
    expect(
      (
        await request(app)
          .get(`/api/schedules/${schedule.scheduleId}`)
          .set('Authorization', `Bearer ${host2.token}`)
      ).status
    ).toBe(404);
    expect(
      (await request(app).get(`/api/schedules/theatre/${theatre.theatreId}`)).body
    ).toEqual([]);

    // Owner host sees DRAFT schedule
    const ownerList = await request(app)
      .get(`/api/schedules?theatreId=${theatre.theatreId}`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(ownerList.status).toBe(200);
    expect(ownerList.body).toHaveLength(1);
    expect(ownerList.body[0].scheduleStatus).toBe('DRAFT');

    // Cannot publish empty DRAFT schedule -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/schedules/${schedule.scheduleId}/publish`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);

    // Cannot deactivate DRAFT schedule -> 409
    expect(
      (
        await request(app)
          .post(`/api/schedules/${schedule.scheduleId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ mode: 'MAINTENANCE' })
      ).status
    ).toBe(409);

    // Attach movie release -> 201, duplicate -> 409
    const linkRes = await request(app)
      .post(`/api/schedules/${schedule.scheduleId}/movie-releases`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ movieId: movie.movieId, movieReleaseId: release.movieReleaseId });
    expect(linkRes.status).toBe(201);
    expect(linkRes.body).toEqual({
      movieId: movie.movieId,
      movieReleaseId: release.movieReleaseId
    });
    expect(
      (
        await request(app)
          .post(`/api/schedules/${schedule.scheduleId}/movie-releases`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ movieId: movie.movieId, movieReleaseId: release.movieReleaseId })
      ).status
    ).toBe(409);

    // Customer forbidden on publish / deactivate / reactivate / delete
    expect(
      (
        await request(app)
          .post(`/api/schedules/${schedule.scheduleId}/publish`)
          .set('Authorization', `Bearer ${customer.token}`)
      ).status
    ).toBe(403);

    // Publish -> 200 ACTIVE; now visible publicly including movieReleases
    const published = await request(app)
      .post(`/api/schedules/${schedule.scheduleId}/publish`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(published.status).toBe(200);
    expect(published.body.scheduleStatus).toBe('ACTIVE');
    expect(published.body.movieReleases).toEqual([
      { movieId: movie.movieId, movieReleaseId: release.movieReleaseId }
    ]);

    const pubGet = await request(app).get(`/api/schedules/${schedule.scheduleId}`);
    expect(pubGet.status).toBe(200);
    expect(pubGet.body.scheduleId).toBe(schedule.scheduleId);

    const pubReleases = await request(app).get(
      `/api/schedules/${schedule.scheduleId}/movie-releases`
    );
    expect(pubReleases.status).toBe(200);
    expect(pubReleases.body).toEqual([
      { movieId: movie.movieId, movieReleaseId: release.movieReleaseId }
    ]);

    // Update scheduleStatus via PUT rejected -> 409; valid update -> 200
    expect(
      (
        await request(app)
          .put(`/api/schedules/${schedule.scheduleId}`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ scheduleStatus: 'INACTIVE' })
      ).status
    ).toBe(409);

    const nextFri = addDays(friday, 7);
    const updated = await request(app)
      .put(`/api/schedules/${schedule.scheduleId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        fromDate: nextFri,
        toDate: addDays(nextFri, 6),
        bookingStartDate: addDays(nextFri, -2)
      });
    expect(updated.status).toBe(200);
    expect(updated.body.fromDate).toBe(nextFri);

    // Deactivate with CANCEL_ALL_SHOWS requires non-blank cancellationReason -> 400
    expect(
      (
        await request(app)
          .post(`/api/schedules/${schedule.scheduleId}/deactivate`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ mode: 'CANCEL_ALL_SHOWS', cancellationReason: '   ' })
      ).status
    ).toBe(400);

    const deactivatedMaint = await request(app)
      .post(`/api/schedules/${schedule.scheduleId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ mode: 'MAINTENANCE' });
    expect(deactivatedMaint.status).toBe(200);
    expect(deactivatedMaint.body.scheduleStatus).toBe('INACTIVE');

    // Public cannot view INACTIVE schedule -> 404
    expect((await request(app).get(`/api/schedules/${schedule.scheduleId}`)).status).toBe(404);

    // Reactivate -> 200 ACTIVE
    const reactivated = await request(app)
      .post(`/api/schedules/${schedule.scheduleId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    expect(reactivated.status).toBe(200);
    expect(reactivated.body.scheduleStatus).toBe('ACTIVE');

    // Host suspension cascades ACTIVE -> INACTIVE to theatre AND its schedules (preserving EXPIRED)
    await request(app)
      .put(`/api/users/${host1.userId}/suspend`)
      .set('Authorization', `Bearer ${admin.token}`);
    expect((await Schedule.findOne({ scheduleId: schedule.scheduleId }).lean()).scheduleStatus).toBe(
      'INACTIVE'
    );

    // Reactivate blocked while parent theatre/host is INACTIVE -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/schedules/${schedule.scheduleId}/reactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // Remove movie release & hard-delete schedule as ADMIN -> 204
    expect(
      (
        await request(app)
          .delete(
            `/api/schedules/${schedule.scheduleId}/movie-releases/${movie.movieId}/${release.movieReleaseId}`
          )
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .delete(`/api/schedules/${schedule.scheduleId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(204);
    expect(
      (
        await request(app)
          .get(`/api/schedules/${schedule.scheduleId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(404);
  });
});
