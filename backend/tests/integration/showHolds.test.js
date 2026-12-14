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
import { ShowSectionPrice } from '../../src/modules/shows/showSectionPrice.model.js';
import { reclaimExpiredHoldsBatch } from '../../src/modules/shows/showHold.service.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

function addDays(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function getCurrentIstDate() {
  return new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
}

function getFutureFriday(weeksAhead = 2) {
  const istToday = getCurrentIstDate();
  const [y, m, d] = istToday.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  const deltaToNextFri = ((5 - dow + 7) % 7) || 7;
  return addDays(istToday, deltaToNextFri + (weeksAhead - 1) * 7);
}

describe('Phase 4 Seat Holds Slice (/api/shows/:showId/holds)', () => {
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
      ShowInventory.deleteMany({}),
      ShowSectionPrice.deleteMany({})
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
      ShowInventory.deleteMany({}),
      ShowSectionPrice.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser({ role }) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `HoldPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Hold Admin',
        userDob: '1988-01-01',
        userEmail: email,
        passwordHash,
        userPhoneNumber: null,
        userRole: 'ADMIN',
        userAccountStatus: 'ACTIVE',
        authVersion: 0
      });
    } else {
      const endpoint =
        role === 'HOST' ? '/api/users/register/host' : '/api/users/register/customer';
      await request(app)
        .post(endpoint)
        .send({
          fullName: `Hold ${role}`,
          dob: '1993-05-10',
          email,
          password,
          phoneNumber: null
        })
        .expect(201);
    }

    const loginRes = await request(app).post('/api/auth/login').send({ email, password }).expect(200);
    const meRes = await request(app)
      .get('/api/auth/me')
      .set('Authorization', `Bearer ${loginRes.body.accessToken}`)
      .expect(200);
    return {
      userId: meRes.body.userId,
      token: loginRes.body.accessToken
    };
  }

  async function seedShowFixture({
    openBookingNow = true,
    withFullPricing = true,
    tag = crypto.randomBytes(2).toString('hex')
  } = {}) {
    const host1 = await seedUser({ role: 'HOST' });
    const customer1 = await seedUser({ role: 'CUSTOMER' });
    const customer2 = await seedUser({ role: 'CUSTOMER' });
    const admin = await seedUser({ role: 'ADMIN' });

    const genre = await request(app)
      .post('/api/genres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ genreName: `Action_${tag}` })
      .expect(201);

    const lang = await request(app)
      .post('/api/languages')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ languageName: `English_${tag}` })
      .expect(201);

    const cert = await request(app)
      .post('/api/certificates')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ certificateSymbol: `UA_${tag}`, certificateDescription: 'Parental guidance' })
      .expect(201);

    const proj = await request(app)
      .post('/api/projections')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionName: `IMAX_${tag}` })
      .expect(201);

    const movie = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        movieTitle: `Hold Engine Film ${tag}`,
        movieDescription: 'Fixture film',
        posterUrls: [],
        trailerUrls: [],
        genreIds: [genre.body.genreId]
      })
      .expect(201);

    await request(app)
      .post(`/api/movies/${movie.body.movieId}/projections`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionId: proj.body.projectionId })
      .expect(201);

    const release = await request(app)
      .post(`/api/movies/${movie.body.movieId}/releases`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        languageId: lang.body.languageId,
        certificateId: cert.body.certificateId,
        movieDuration: 120,
        releaseDate: '2026-12-01'
      })
      .expect(201);

    const theatre = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        theatreName: 'Hold Plex',
        theatreLatitude: 19.076,
        theatreLongitude: 72.8777,
        state: 'Maharashtra',
        addressLine: '101 Marine Drive',
        locality: 'Churchgate',
        pincode: '400020',
        city: 'Mumbai'
      })
      .expect(201);

    const aud1 = await request(app)
      .post(`/api/theatres/${theatre.body.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 1', rows: 6, columns: 6 })
      .expect(201);

    const secGold = await request(app)
      .post(`/api/auditoriums/${aud1.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'GOLD' })
      .expect(201);

    const seat1 = await request(app)
      .post(`/api/sections/${secGold.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
      .expect(201);

    const seat2 = await request(app)
      .post(`/api/sections/${secGold.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 2, gridRow: 1, gridCol: 2 })
      .expect(201);

    const seat3 = await request(app)
      .post(`/api/sections/${secGold.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 3, gridRow: 1, gridCol: 3 })
      .expect(201);

    const secSilver = await request(app)
      .post(`/api/auditoriums/${aud1.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'SILVER' })
      .expect(201);

    const seat4 = await request(app)
      .post(`/api/sections/${secSilver.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'B', seatPosition: 1, gridRow: 2, gridCol: 1 })
      .expect(201);

    const aud2 = await request(app)
      .post(`/api/theatres/${theatre.body.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 2', rows: 5, columns: 5 })
      .expect(201);

    const secOther = await request(app)
      .post(`/api/auditoriums/${aud2.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'OTHER' })
      .expect(201);

    const seatOther = await request(app)
      .post(`/api/sections/${secOther.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
      .expect(201);

    const fromDate = openBookingNow ? getFutureFriday(1) : getFutureFriday(2);
    const toDate = addDays(fromDate, 6);
    const bookingStartDate = openBookingNow ? getCurrentIstDate() : addDays(fromDate, -1);

    const sched = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        theatreId: theatre.body.theatreId,
        fromDate,
        toDate,
        bookingStartDate
      })
      .expect(201);

    await request(app)
      .post(`/api/schedules/${sched.body.scheduleId}/movie-releases`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        movieId: movie.body.movieId,
        movieReleaseId: release.body.movieReleaseId
      })
      .expect(201);

    await request(app)
      .post(`/api/schedules/${sched.body.scheduleId}/publish`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(200);

    const showDate = addDays(fromDate, 1);
    const show = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        scheduleId: sched.body.scheduleId,
        movieId: movie.body.movieId,
        movieReleaseId: release.body.movieReleaseId,
        auditoriumId: aud1.body.auditoriumId,
        projectionId: proj.body.projectionId,
        showDate,
        showStartTime: '14:00:00'
      })
      .expect(201);

    if (withFullPricing) {
      await request(app)
        .put(`/api/shows/${show.body.showId}/pricing`)
        .set('Authorization', `Bearer ${host1.token}`)
        .send({
          sections: [
            { sectionId: secGold.body.sectionId, price: 350 },
            { sectionId: secSilver.body.sectionId, price: 220.5 }
          ]
        })
        .expect(200);
    }

    return {
      host1,
      customer1,
      customer2,
      admin,
      theatre: theatre.body,
      aud1: aud1.body,
      aud2: aud2.body,
      secGold: secGold.body,
      secSilver: secSilver.body,
      seat1: seat1.body,
      seat2: seat2.body,
      seat3: seat3.body,
      seat4: seat4.body,
      seatOther: seatOther.body,
      movie: movie.body,
      release: release.body,
      proj: proj.body,
      schedule: sched.body,
      show: show.body,
      showDate
    };
  }

  it('enforces auth, validation, booking window, pricing completeness, and availability gates', async () => {
    const fClosed = await seedShowFixture({ openBookingNow: false, withFullPricing: true });

    // Unauthenticated rejected
    await request(app)
      .post(`/api/shows/${fClosed.show.showId}/holds`)
      .send({ seatIds: [fClosed.seat1.seatId] })
      .expect(401);

    // Validation errors
    await request(app)
      .post(`/api/shows/${fClosed.show.showId}/holds`)
      .set('Authorization', `Bearer ${fClosed.customer1.token}`)
      .send({ seatIds: [] })
      .expect(400);

    await request(app)
      .post(`/api/shows/${fClosed.show.showId}/holds`)
      .set('Authorization', `Bearer ${fClosed.customer1.token}`)
      .send({ seatIds: [fClosed.seat1.seatId, fClosed.seat1.seatId] })
      .expect(400);

    // Booking start date in future -> 409 CONFLICT
    const closedRes = await request(app)
      .post(`/api/shows/${fClosed.show.showId}/holds`)
      .set('Authorization', `Bearer ${fClosed.customer1.token}`)
      .send({ seatIds: [fClosed.seat1.seatId] })
      .expect(409);
    expect(closedRes.body.code).toBe('CONFLICT');

    // Open booking window but incomplete pricing (only GOLD priced, SILVER unpriced)
    const f = await seedShowFixture({ openBookingNow: true, withFullPricing: false });
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secGold.sectionId, price: 350 }] })
      .expect(200);

    const missingPriceRes = await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat1.seatId] })
      .expect(409);
    expect(missingPriceRes.body.code).toBe('CONFLICT');

    // Configure SILVER pricing too
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secSilver.sectionId, price: 220.5 }] })
      .expect(200);

    // Seat from foreign auditorium -> 400 VALIDATION_ERROR
    await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seatOther.seatId] })
      .expect(400);

    // Deactivated seat -> 409 CONFLICT
    await request(app)
      .post(`/api/seats/${f.seat3.seatId}/deactivate`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .expect(204);

    const inactiveSeatRes = await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat3.seatId] })
      .expect(409);
    expect(inactiveSeatRes.body.code).toBe('CONFLICT');

    // Already booked seat -> 409 CONFLICT
    await ShowInventory.updateOne(
      { showId: f.show.showId, seatId: f.seat4.seatId },
      { $set: { status: 'BOOKED' } }
    );
    await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat4.seatId] })
      .expect(409);
  });

  it('supports atomic multi-seat hold acquire, details, ownership, expiry reclamation, concurrency, and cross-module guards', async () => {
    const f = await seedShowFixture({ openBookingNow: true, withFullPricing: true });

    // 1. Acquire hold across GOLD + SILVER with unsorted seatIds -> sorted quotes & total
    const acquireRes = await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat4.seatId, f.seat1.seatId] })
      .expect(201);

    expect(acquireRes.body.holdId).toEqual(expect.any(String));
    expect(acquireRes.body.showId).toBe(f.show.showId);
    expect(acquireRes.body.userId).toBe(f.customer1.userId);
    expect(acquireRes.body.seatIds).toEqual([f.seat1.seatId, f.seat4.seatId]);
    expect(acquireRes.body.totalAmount).toBe(570.5);
    expect(acquireRes.body.quotes).toHaveLength(2);
    expect(Number.isNaN(Date.parse(acquireRes.body.expiresAt))).toBe(false);

    const holdId = acquireRes.body.holdId;

    // 2. Inventory reflects HELD status
    const invDuringHold = await request(app)
      .get(`/api/shows/${f.show.showId}/inventory`)
      .expect(200);
    const heldGold = invDuringHold.body.sections
      .flatMap((s) => s.seats)
      .find((s) => s.seatId === f.seat1.seatId);
    const availGold = invDuringHold.body.sections
      .flatMap((s) => s.seats)
      .find((s) => s.seatId === f.seat2.seatId);
    expect(heldGold.status).toBe('HELD');
    expect(availGold.status).toBe('AVAILABLE');

    // 3. GET hold details checks ownership (403 for others incl. ADMIN) & returns string prices + epoch millis
    await request(app)
      .get(`/api/shows/${f.show.showId}/holds/${holdId}`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(403);

    await request(app)
      .get(`/api/shows/${f.show.showId}/holds/${holdId}`)
      .set('Authorization', `Bearer ${f.admin.token}`)
      .expect(403);

    const detailsRes = await request(app)
      .get(`/api/shows/${f.show.showId}/holds/${holdId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(detailsRes.body).toEqual({
      holdId,
      userId: f.customer1.userId,
      showId: f.show.showId,
      status: 'HELD',
      seatIds: [f.seat1.seatId, f.seat4.seatId],
      quotes: [
        { seatId: f.seat1.seatId, sectionId: f.secGold.sectionId, price: '350.00' },
        { seatId: f.seat4.seatId, sectionId: f.secSilver.sectionId, price: '220.50' }
      ],
      totalAmount: '570.50',
      expiresAt: expect.any(Number)
    });

    // 4. Cross-module guards: PUT /show and DELETE /show blocked while active hold exists (409)
    await request(app)
      .put(`/api/shows/${f.show.showId}`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({
        scheduleId: f.schedule.scheduleId,
        movieId: f.movie.movieId,
        movieReleaseId: f.release.movieReleaseId,
        auditoriumId: f.aud1.auditoriumId,
        projectionId: f.proj.projectionId,
        showDate: f.showDate,
        showStartTime: '15:00:00',
        showStatus: 'SCHEDULED'
      })
      .expect(409);

    await request(app)
      .delete(`/api/shows/${f.show.showId}`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .expect(409);

    // 5. Release ownership (403 for non-owner) & manual release (204)
    await request(app)
      .delete(`/api/shows/${f.show.showId}/holds/${holdId}`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(403);

    await request(app)
      .delete(`/api/shows/${f.show.showId}/holds/${holdId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(204);

    await request(app)
      .get(`/api/shows/${f.show.showId}/holds/${holdId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(404);

    // 6. Parallel concurrency race for overlapping seats [seat1, seat2] vs [seat2, seat3]
    const [raceA, raceB] = await Promise.all([
      request(app)
        .post(`/api/shows/${f.show.showId}/holds`)
        .set('Authorization', `Bearer ${f.customer1.token}`)
        .send({ seatIds: [f.seat1.seatId, f.seat2.seatId] }),
      request(app)
        .post(`/api/shows/${f.show.showId}/holds`)
        .set('Authorization', `Bearer ${f.customer2.token}`)
        .send({ seatIds: [f.seat2.seatId, f.seat3.seatId] })
    ]);

    const statuses = [raceA.status, raceB.status].sort((a, b) => a - b);
    expect(statuses).toEqual([201, 409]);

    const winnerHoldId = raceA.status === 201 ? raceA.body.holdId : raceB.body.holdId;
    const loserSeatUntouched = raceA.status === 201 ? f.seat3.seatId : f.seat1.seatId;
    const untouchedRow = await ShowInventory.findOne({
      showId: f.show.showId,
      seatId: loserSeatUntouched
    }).lean();
    expect(untouchedRow.status).toBe('AVAILABLE');
    expect(untouchedRow.holdId).toBeNull();

    // 7. Expired hold group reclamation: expire winnerHoldId, verify GET returns 404, acquire on seat2 reclaims entire group
    await ShowInventory.updateMany(
      { showId: f.show.showId, holdId: winnerHoldId },
      { $set: { holdExpiresAt: new Date(Date.now() - 10_000) } }
    );

    await request(app)
      .get(`/api/shows/${f.show.showId}/holds/${winnerHoldId}`)
      .set('Authorization', `Bearer ${raceA.status === 201 ? f.customer1.token : f.customer2.token}`)
      .expect(404);

    const afterExpiryHold = await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ seatIds: [f.seat2.seatId] })
      .expect(201);

    const siblingSeatId = raceA.status === 201 ? f.seat1.seatId : f.seat3.seatId;
    const reclaimedSibling = await ShowInventory.findOne({
      showId: f.show.showId,
      seatId: siblingSeatId
    }).lean();
    expect(reclaimedSibling.status).toBe('AVAILABLE');
    expect(reclaimedSibling.holdId).toBeNull();

    // 8. Reclaim worker cleans expired batches & cancelling show releases active holds cleanly
    await ShowInventory.updateMany(
      { showId: f.show.showId, holdId: afterExpiryHold.body.holdId },
      { $set: { holdExpiresAt: new Date(Date.now() - 5_000) } }
    );
    const reclaimedCount = await reclaimExpiredHoldsBatch(10);
    expect(reclaimedCount).toBe(1);

    const freshHold = await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat1.seatId] })
      .expect(201);

    // Cancel show -> releases active holds respecting parent active statuses (not blocked by active holds)
    await request(app)
      .post(`/api/shows/${f.show.showId}/cancel`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ cancellationReason: 'Projector issue' })
      .expect(200);

    const postCancelRow = await ShowInventory.findOne({
      showId: f.show.showId,
      seatId: f.seat1.seatId
    }).lean();
    expect(postCancelRow.status).toBe('AVAILABLE');
    expect(postCancelRow.holdId).toBeNull();
    expect(freshHold.body.holdId).toBeTruthy();
  });
});
