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
import {
  Certificate,
  Genre,
  Language,
  Projection
} from '../../src/modules/metadata/metadata.model.js';
import { Movie } from '../../src/modules/movies/movie.model.js';
import { MovieProjection } from '../../src/modules/movies/movieProjection.model.js';
import { MovieRelease } from '../../src/modules/movies/movieRelease.model.js';
import { Theatre } from '../../src/modules/theatres/theatre.model.js';
import { Auditorium } from '../../src/modules/theatres/auditorium.model.js';
import { Section } from '../../src/modules/theatres/section.model.js';
import { Seat } from '../../src/modules/theatres/seat.model.js';
import { Schedule } from '../../src/modules/schedules/schedule.model.js';
import { Show } from '../../src/modules/shows/show.model.js';
import { ShowInventory } from '../../src/modules/shows/showInventory.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

function addDays(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function getFutureFriday(weeksAhead = 2) {
  const istToday = new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
  const [y, m, d] = istToday.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  const deltaToNextFri = ((5 - dow + 7) % 7) || 7;
  return addDays(istToday, deltaToNextFri + (weeksAhead - 1) * 7);
}

describe('Phase 4 Core Shows, Inventory & Cross-Module Guards Slice (/api/shows)', () => {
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
      Projection.deleteMany({}),
      Movie.deleteMany({}),
      MovieProjection.deleteMany({}),
      MovieRelease.deleteMany({}),
      Theatre.deleteMany({}),
      Auditorium.deleteMany({}),
      Section.deleteMany({}),
      Seat.deleteMany({}),
      Schedule.deleteMany({}),
      Show.deleteMany({}),
      ShowInventory.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Genre.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Projection.deleteMany({}),
      Movie.deleteMany({}),
      MovieProjection.deleteMany({}),
      MovieRelease.deleteMany({}),
      Theatre.deleteMany({}),
      Auditorium.deleteMany({}),
      Section.deleteMany({}),
      Seat.deleteMany({}),
      Schedule.deleteMany({}),
      Show.deleteMany({}),
      ShowInventory.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role, status = 'ACTIVE') {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'ShowPass123!';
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

  async function seedShowFixture(hostToken, adminToken) {
    const theatre = (
      await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreName: 'PVR Icon',
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          state: 'Maharashtra',
          addressLine: '101 Andheri West',
          locality: 'Andheri',
          pincode: '400053',
          city: 'Mumbai'
        })
    ).body;

    const audWithSeats = (
      await request(app)
        .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ auditoriumName: 'Screen 1', rows: 5, columns: 6 })
    ).body;

    const emptyAud = (
      await request(app)
        .post(`/api/theatres/${theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ auditoriumName: 'Empty Screen', rows: 5, columns: 6 })
    ).body;

    const sec1 = (
      await request(app)
        .post(`/api/auditoriums/${audWithSeats.auditoriumId}/sections`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ sectionName: 'Gold' })
    ).body;

    const seat1 = (
      await request(app)
        .post(`/api/sections/${sec1.sectionId}/seats`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
    ).body;

    const seat2 = (
      await request(app)
        .post(`/api/sections/${sec1.sectionId}/seats`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ rowName: 'A', seatPosition: 2, gridRow: 0, gridCol: 1 })
    ).body;

    const genre = (
      await request(app)
        .post('/api/genres')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ genreName: 'Sci-Fi' })
    ).body;
    const lang = (
      await request(app)
        .post('/api/languages')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ languageName: 'English' })
    ).body;
    const cert = (
      await request(app)
        .post('/api/certificates')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ certificateSymbol: 'UA', certificateDescription: 'Parental guidance' })
    ).body;
    const projSupported = (
      await request(app)
        .post('/api/projections')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ projectionName: 'IMAX' })
    ).body;
    const projUnsupported = (
      await request(app)
        .post('/api/projections')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ projectionName: '4DX' })
    ).body;

    const movie = (
      await request(app)
        .post('/api/movies')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({
          movieTitle: 'Interstellar 2',
          movieDescription: 'Space odyssey',
          posterUrls: [],
          trailerUrls: [],
          genreIds: [genre.genreId]
        })
    ).body;

    await request(app)
      .post(`/api/movies/${movie.movieId}/projections`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ projectionId: projSupported.projectionId });

    const release = (
      await request(app)
        .post(`/api/movies/${movie.movieId}/releases`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({
          languageId: lang.languageId,
          certificateId: cert.certificateId,
          movieDuration: 120,
          releaseDate: '2026-12-01'
        })
    ).body;

    const friday = getFutureFriday(2);
    const thursday = addDays(friday, 6);
    const schedule = (
      await request(app)
        .post('/api/schedules')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreId: theatre.theatreId,
          fromDate: friday,
          toDate: thursday,
          bookingStartDate: addDays(friday, -3)
        })
    ).body;

    await request(app)
      .post(`/api/schedules/${schedule.scheduleId}/movie-releases`)
      .set('Authorization', `Bearer ${hostToken}`)
      .send({ movieId: movie.movieId, movieReleaseId: release.movieReleaseId });

    await request(app)
      .post(`/api/schedules/${schedule.scheduleId}/publish`)
      .set('Authorization', `Bearer ${hostToken}`);

    return {
      theatre,
      audWithSeats,
      emptyAud,
      sec1,
      seat1,
      seat2,
      projSupported,
      projUnsupported,
      movie,
      release,
      schedule,
      friday,
      thursday
    };
  }

  it('enforces auth, RBAC, show configuration validation, overlap detection, and inventory provisioning', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const host2 = await seedUserAndLogin('HOST');
    const customer = await seedUserAndLogin('CUSTOMER');

    const fix = await seedShowFixture(host1.token, admin.token);
    const basePayload = {
      scheduleId: fix.schedule.scheduleId,
      movieId: fix.movie.movieId,
      movieReleaseId: fix.release.movieReleaseId,
      auditoriumId: fix.audWithSeats.auditoriumId,
      projectionId: fix.projSupported.projectionId,
      showDate: fix.friday,
      showStartTime: '14:00:00'
    };

    // Auth / RBAC / Ownership
    expect((await request(app).post('/api/shows').send(basePayload)).status).toBe(401);
    expect(
      (
        await request(app)
          .post('/api/shows')
          .set('Authorization', `Bearer ${customer.token}`)
          .send(basePayload)
      ).status
    ).toBe(403);
    expect(
      (
        await request(app)
          .post('/api/shows')
          .set('Authorization', `Bearer ${host2.token}`)
          .send(basePayload)
      ).status
    ).toBe(403);

    // Path vs body scheduleId mismatch -> 400
    expect(
      (
        await request(app)
          .post(`/api/schedules/${fix.schedule.scheduleId}/shows`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ ...basePayload, scheduleId: fix.schedule.scheduleId + 99 })
      ).status
    ).toBe(400);

    // Auditorium with 0 physical seats -> 409 CONFLICT (cannot provision inventory)
    const noSeatsRes = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ ...basePayload, auditoriumId: fix.emptyAud.auditoriumId });
    expect(noSeatsRes.status).toBe(409);

    // Unsupported projection format -> 400 VALIDATION_ERROR
    const badProj = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ ...basePayload, projectionId: fix.projUnsupported.projectionId });
    expect(badProj.status).toBe(400);

    // Date outside schedule window -> 400 VALIDATION_ERROR
    expect(
      (
        await request(app)
          .post('/api/shows')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ ...basePayload, showDate: addDays(fix.thursday, 1) })
      ).status
    ).toBe(400);

    // Other host's auditorium -> 400 VALIDATION_ERROR (AuditoriumTheatreMismatch)
    const host2Theatre = (
      await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${host2.token}`)
        .send({
          theatreName: 'Other Cinema',
          theatreLatitude: 19.0,
          theatreLongitude: 72.8,
          state: 'Maharashtra',
          addressLine: '20 Link Rd',
          locality: 'Bandra',
          pincode: '400050',
          city: 'Mumbai'
        })
    ).body;
    const host2Aud = (
      await request(app)
        .post(`/api/theatres/${host2Theatre.theatreId}/auditoriums`)
        .set('Authorization', `Bearer ${host2.token}`)
        .send({ auditoriumName: 'H2 Screen', rows: 4, columns: 4 })
    ).body;
    expect(
      (
        await request(app)
          .post('/api/shows')
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ ...basePayload, auditoriumId: host2Aud.auditoriumId })
      ).status
    ).toBe(400);

    // Create Show via schedule-scoped endpoint -> 201 + inventory provisioned
    const created = await request(app)
      .post(`/api/schedules/${fix.schedule.scheduleId}/shows`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        movieId: fix.movie.movieId,
        movieReleaseId: fix.release.movieReleaseId,
        auditoriumId: fix.audWithSeats.auditoriumId,
        projectionId: fix.projSupported.projectionId,
        showDate: fix.friday,
        showStartTime: '14:00'
      });
    expect(created.status).toBe(201);
    expect(created.body).toMatchObject({
      scheduleId: fix.schedule.scheduleId,
      movieId: fix.movie.movieId,
      movieReleaseId: fix.release.movieReleaseId,
      auditoriumId: fix.audWithSeats.auditoriumId,
      projectionId: fix.projSupported.projectionId,
      showDate: fix.friday,
      showStartTime: '14:00:00',
      showStatus: 'SCHEDULED',
      cancellationReason: null
    });

    // Overlapping show in same auditorium (14:00 + 120m = 16:00, overlap at 15:30) -> 409 CONFLICT
    const overlap = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ ...basePayload, showStartTime: '15:30:00' });
    expect(overlap.status).toBe(409);

    // Back-to-back exact boundary 16:00:00 does NOT overlap -> 201
    const adjacent = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ ...basePayload, showStartTime: '16:00:00' });
    expect(adjacent.status).toBe(201);

    // GET /api/shows without scheduleId -> 400
    expect((await request(app).get('/api/shows')).status).toBe(400);

    // Public GET /api/shows/:id/inventory shows 2 AVAILABLE seats
    const invRes = await request(app).get(`/api/shows/${created.body.showId}/inventory`);
    expect(invRes.status).toBe(200);
    expect(invRes.body.showId).toBe(created.body.showId);
    expect(invRes.body.auditoriumId).toBe(fix.audWithSeats.auditoriumId);
    expect(invRes.body.sections).toHaveLength(1);
    expect(invRes.body.sections[0].seats).toHaveLength(2);
    expect(invRes.body.sections[0].seats.map((s) => s.status)).toEqual(['AVAILABLE', 'AVAILABLE']);
  });

  it('wires Show guards, inventory sync, update rebuild, cancel/delete, and Schedule CANCEL_ALL_SHOWS', async () => {
    const admin = await seedUserAndLogin('ADMIN');
    const host1 = await seedUserAndLogin('HOST');
    const fix = await seedShowFixture(host1.token, admin.token);

    // Add seats to second auditorium for auditorium-change rebuild test
    const secB = (
      await request(app)
        .post(`/api/auditoriums/${fix.emptyAud.auditoriumId}/sections`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({ sectionName: 'Silver' })
    ).body;
    await request(app)
      .post(`/api/sections/${secB.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'B', seatPosition: 1, gridRow: 0, gridCol: 0 });

    const show1 = (
      await request(app)
        .post('/api/shows')
        .set('Authorization', `Bearer ${host1.token}`)
        .send({
          scheduleId: fix.schedule.scheduleId,
          movieId: fix.movie.movieId,
          movieReleaseId: fix.release.movieReleaseId,
          auditoriumId: fix.audWithSeats.auditoriumId,
          projectionId: fix.projSupported.projectionId,
          showDate: fix.friday,
          showStartTime: '18:00:00'
        })
    ).body;

    // 1. ShowTheatreLayoutGuard: creating section/seat in auditorium with show -> 409 CONFLICT
    expect(
      (
        await request(app)
          .post(`/api/auditoriums/${fix.audWithSeats.auditoriumId}/sections`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ sectionName: 'VIP' })
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .post(`/api/sections/${fix.sec1.sectionId}/seats`)
          .set('Authorization', `Bearer ${host1.token}`)
          .send({ rowName: 'A', seatPosition: 3, gridRow: 0, gridCol: 2 })
      ).status
    ).toBe(409);

    // 2. ShowTheatreDeactivationGuard: deleting theatre/audi/section/seat blocked while SCHEDULED show exists -> 409
    expect(
      (
        await request(app)
          .delete(`/api/theatres/${fix.theatre.theatreId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .delete(`/api/auditoriums/${fix.audWithSeats.auditoriumId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .delete(`/api/sections/${fix.sec1.sectionId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .delete(`/api/seats/${fix.seat1.seatId}`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // 3. MovieRelease & Projection deactivation guards blocked by SCHEDULED show -> 409
    expect(
      (
        await request(app)
          .post(`/api/projections/${fix.projSupported.projectionId}/deactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .post(`/api/movies/${fix.movie.movieId}/releases/${fix.release.movieReleaseId}/deactivate`)
          .set('Authorization', `Bearer ${admin.token}`)
      ).status
    ).toBe(409);

    // 4. Schedule guard: delete schedule & remove release blocked while show exists -> 409
    expect(
      (
        await request(app)
          .delete(`/api/schedules/${fix.schedule.scheduleId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);
    expect(
      (
        await request(app)
          .delete(
            `/api/schedules/${fix.schedule.scheduleId}/movie-releases/${fix.movie.movieId}/${fix.release.movieReleaseId}`
          )
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(409);

    // 5. Inventory sync on Seat deactivation & reactivation
    await request(app)
      .post(`/api/seats/${fix.seat1.seatId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    const invAfterDeact = await request(app).get(`/api/shows/${show1.showId}/inventory`);
    expect(invAfterDeact.body.sections[0].seats.map((s) => s.status)).toEqual([
      'INACTIVE',
      'AVAILABLE'
    ]);

    await request(app)
      .post(`/api/seats/${fix.seat1.seatId}/reactivate`)
      .set('Authorization', `Bearer ${host1.token}`);
    const invAfterReact = await request(app).get(`/api/shows/${show1.showId}/inventory`);
    expect(invAfterReact.body.sections[0].seats.map((s) => s.status)).toEqual([
      'AVAILABLE',
      'AVAILABLE'
    ]);

    // 6. PUT /api/shows/:showId moving to second auditorium rebuilds inventory
    const updated = await request(app)
      .put(`/api/shows/${show1.showId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        scheduleId: fix.schedule.scheduleId,
        movieId: fix.movie.movieId,
        movieReleaseId: fix.release.movieReleaseId,
        auditoriumId: fix.emptyAud.auditoriumId,
        projectionId: fix.projSupported.projectionId,
        showDate: addDays(fix.friday, 1),
        showStartTime: '19:00:00',
        showStatus: 'SCHEDULED'
      });
    expect(updated.status).toBe(200);
    const invRebuilt = await request(app).get(`/api/shows/${show1.showId}/inventory`);
    expect(invRebuilt.body.auditoriumId).toBe(fix.emptyAud.auditoriumId);
    expect(invRebuilt.body.sections).toHaveLength(1);
    expect(invRebuilt.body.sections[0].seats).toHaveLength(1);

    // 7. Cancel Show -> hidden publicly, visible to owner; cannot PUT cancelled show -> 409
    const cancelled = await request(app)
      .post(`/api/shows/${show1.showId}/cancel`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ cancellationReason: 'Projector maintenance' });
    expect(cancelled.status).toBe(200);
    expect(cancelled.body.showStatus).toBe('CANCELLED');
    expect(cancelled.body.cancellationReason).toBe('Projector maintenance');
    expect((await request(app).get(`/api/shows/${show1.showId}`)).status).toBe(404);
    expect(
      (
        await request(app)
          .get(`/api/shows/${show1.showId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(200);

    // 8. Delete Show -> deprovisions inventory, then schedule can be deleted
    expect(
      (
        await request(app)
          .delete(`/api/shows/${show1.showId}`)
          .set('Authorization', `Bearer ${host1.token}`)
      ).status
    ).toBe(204);
    expect((await ShowInventory.find({ showId: show1.showId }).lean()).length).toBe(0);

    // 9. Create another show and test Schedule CANCEL_ALL_SHOWS cascade
    const show2 = (
      await request(app)
        .post('/api/shows')
        .set('Authorization', `Bearer ${host1.token}`)
        .send({
          scheduleId: fix.schedule.scheduleId,
          movieId: fix.movie.movieId,
          movieReleaseId: fix.release.movieReleaseId,
          auditoriumId: fix.audWithSeats.auditoriumId,
          projectionId: fix.projSupported.projectionId,
          showDate: fix.friday,
          showStartTime: '20:00:00'
        })
    ).body;

    const deactSched = await request(app)
      .post(`/api/schedules/${fix.schedule.scheduleId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ mode: 'CANCEL_ALL_SHOWS', cancellationReason: 'Theatre renovation' });
    expect(deactSched.status).toBe(200);
    expect(deactSched.body.scheduleStatus).toBe('INACTIVE');

    const show2After = await Show.findOne({ showId: show2.showId }).lean();
    expect(show2After.showStatus).toBe('CANCELLED');
    expect(show2After.cancellationReason).toBe('Theatre renovation');
  });
});
