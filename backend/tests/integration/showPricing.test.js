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

describe('Phase 4 Show Pricing Slice (/api/shows/:showId/pricing & inventory integration)', () => {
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
    const password = `TestPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Pricing Admin',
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
          fullName: `Pricing ${role}`,
          dob: '1992-05-10',
          email,
          password,
          phoneNumber: null
        })
        .expect(201);
    }

    const loginRes = await request(app).post('/api/auth/login').send({ email, password }).expect(200);
    return {
      userId: loginRes.body.userId,
      token: loginRes.body.accessToken
    };
  }

  async function seedShowFixture() {
    const host1 = await seedUser({ role: 'HOST' });
    const host2 = await seedUser({ role: 'HOST' });
    const customer = await seedUser({ role: 'CUSTOMER' });
    const admin = await seedUser({ role: 'ADMIN' });

    const genre = await request(app)
      .post('/api/genres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ genreName: 'Drama' })
      .expect(201);

    const lang = await request(app)
      .post('/api/languages')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ languageName: 'Hindi' })
      .expect(201);

    const cert = await request(app)
      .post('/api/certificates')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ certificateSymbol: 'UA', certificateDescription: 'Parental guidance' })
      .expect(201);

    const proj = await request(app)
      .post('/api/projections')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionName: 'IMAX' })
      .expect(201);

    const movie = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        movieTitle: 'Pricing Test Film',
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
        theatreName: 'Pricing Cineplex',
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

    const seatG1 = await request(app)
      .post(`/api/sections/${secGold.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
      .expect(201);

    const secSilver = await request(app)
      .post(`/api/auditoriums/${aud1.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'SILVER' })
      .expect(201);

    const seatS1 = await request(app)
      .post(`/api/sections/${secSilver.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'B', seatPosition: 1, gridRow: 2, gridCol: 1 })
      .expect(201);

    const secEmpty = await request(app)
      .post(`/api/auditoriums/${aud1.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'VIP_EMPTY' })
      .expect(201);

    const secInactive = await request(app)
      .post(`/api/auditoriums/${aud1.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'BALCONY_OFF' })
      .expect(201);

    await request(app)
      .post(`/api/sections/${secInactive.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'C', seatPosition: 1, gridRow: 3, gridCol: 1 })
      .expect(201);

    await request(app)
      .post(`/api/sections/${secInactive.body.sectionId}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(204);

    // Aud 2 in same theatre for auditorium-move pricing purge tests & cross-auditorium validation
    const aud2 = await request(app)
      .post(`/api/theatres/${theatre.body.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ auditoriumName: 'Screen 2', rows: 5, columns: 5 })
      .expect(201);

    const secAud2 = await request(app)
      .post(`/api/auditoriums/${aud2.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sectionName: 'LUXE' })
      .expect(201);

    await request(app)
      .post(`/api/sections/${secAud2.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
      .expect(201);

    const fromDate = getFutureFriday(2);
    const toDate = addDays(fromDate, 6);
    const bookingStartDate = addDays(fromDate, -3);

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

    return {
      host1,
      host2,
      customer,
      admin,
      theatre: theatre.body,
      aud1: aud1.body,
      aud2: aud2.body,
      secGold: secGold.body,
      secSilver: secSilver.body,
      secEmpty: secEmpty.body,
      secInactive: secInactive.body,
      secAud2: secAud2.body,
      seatG1: seatG1.body,
      seatS1: seatS1.body,
      movie: movie.body,
      release: release.body,
      proj: proj.body,
      schedule: sched.body,
      show: show.body,
      showDate
    };
  }

  it('enforces auth, RBAC, validation, visibility, and eligibility guards across pricing endpoints', async () => {
    const f = await seedShowFixture();

    // Unconfigured show returns empty array + null section prices in inventory
    const initialPricing = await request(app)
      .get(`/api/shows/${f.show.showId}/pricing`)
      .expect(200);
    expect(initialPricing.body).toEqual([]);

    const initialInv = await request(app)
      .get(`/api/shows/${f.show.showId}/inventory`)
      .expect(200);
    expect(initialInv.body.sections.every((s) => s.price === null)).toBe(true);

    // Invalid Bearer rejected even on public GET
    const badBearer = await request(app)
      .get(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', 'Bearer invalid.jwt.token')
      .expect(401);
    expect(badBearer.body.code).toBe('AUTH_UNAUTHORIZED');

    // Invalid showId / missing showId
    const badId = await request(app).get('/api/shows/abc/pricing').expect(400);
    expect(badId.body.code).toBe('VALIDATION_ERROR');

    const missingShow = await request(app).get('/api/shows/999999/pricing').expect(404);
    expect(missingShow.body.code).toBe('RESOURCE_NOT_FOUND');

    // Auth / RBAC on PUT and PATCH
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .send({ sections: [{ sectionId: f.secGold.sectionId, price: 300 }] })
      .expect(401);

    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.customer.token}`)
      .send({ sections: [{ sectionId: f.secGold.sectionId, price: 300 }] })
      .expect(403);

    await request(app)
      .patch(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host2.token}`)
      .send({ sections: [{ sectionId: f.secGold.sectionId, price: 300 }] })
      .expect(403);

    // Validation errors: empty array, invalid price, duplicate section, foreign auditorium section
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [] })
      .expect(400);

    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secGold.sectionId, price: 120.123 }] })
      .expect(400);

    const dupRes = await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({
        sections: [
          { sectionId: f.secGold.sectionId, price: 250 },
          { sectionId: f.secGold.sectionId, price: 300 }
        ]
      })
      .expect(400);
    expect(dupRes.body.code).toBe('VALIDATION_ERROR');

    const foreignRes = await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secAud2.sectionId, price: 300 }] })
      .expect(400);
    expect(foreignRes.body.code).toBe('VALIDATION_ERROR');

    // Eligibility conflicts (409): INACTIVE section and ACTIVE section with 0 active seats
    const inactiveSecRes = await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secInactive.sectionId, price: 200 }] })
      .expect(409);
    expect(inactiveSecRes.body.code).toBe('CONFLICT');

    const noSeatsRes = await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secEmpty.sectionId, price: 200 }] })
      .expect(409);
    expect(noSeatsRes.body.code).toBe('CONFLICT');

    // Visibility rule on GET /pricing when parent schedule is deactivated
    await request(app)
      .post(`/api/schedules/${f.schedule.scheduleId}/deactivate`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ mode: 'MAINTENANCE', cancellationReason: null })
      .expect(200);

    await request(app).get(`/api/shows/${f.show.showId}/pricing`).expect(404);
    await request(app)
      .get(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .expect(200);
  });

  it('supports PUT/PATCH partial upserts, hold conflict guards, inventory sync, and auditorium/delete cleanup', async () => {
    const f = await seedShowFixture();

    // 1. PUT sets pricing for GOLD and SILVER
    const putRes = await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({
        sections: [
          { sectionId: f.secSilver.sectionId, price: 220.5 },
          { sectionId: f.secGold.sectionId, price: 380 }
        ]
      })
      .expect(200);

    expect(putRes.body).toHaveLength(2);
    expect(putRes.body[0].sectionId).toBe(f.secGold.sectionId);
    expect(putRes.body[0].sectionName).toBe('GOLD');
    expect(putRes.body[0].price).toBe(380);
    expect(putRes.body[0].priceId).toEqual(expect.any(Number));
    expect(putRes.body[1].sectionId).toBe(f.secSilver.sectionId);
    expect(putRes.body[1].price).toBe(220.5);

    const goldPriceId = putRes.body[0].priceId;

    // 2. Inventory now reflects configured prices per section
    const invAfterPut = await request(app)
      .get(`/api/shows/${f.show.showId}/inventory`)
      .expect(200);
    const invGold = invAfterPut.body.sections.find((s) => s.sectionId === f.secGold.sectionId);
    const invSilver = invAfterPut.body.sections.find((s) => s.sectionId === f.secSilver.sectionId);
    expect(invGold.price).toBe(380);
    expect(invSilver.price).toBe(220.5);

    // 3. PATCH partial update (with prices alias) updates SILVER while preserving GOLD
    const patchRes = await request(app)
      .patch(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.admin.token}`)
      .send({
        prices: [{ sectionId: f.secSilver.sectionId, price: 240 }]
      })
      .expect(200);

    expect(patchRes.body).toHaveLength(2);
    expect(patchRes.body[0].priceId).toBe(goldPriceId);
    expect(patchRes.body[0].price).toBe(380);
    expect(patchRes.body[1].price).toBe(240);

    // 4. Active unexpired hold in SILVER blocks price change on SILVER, but allows updating GOLD (untouched hold)
    await ShowInventory.updateOne(
      { showId: f.show.showId, seatId: f.seatS1.seatId },
      {
        $set: {
          status: 'HELD',
          holdId: 'hold-active-1',
          heldByUserId: f.customer.userId,
          holdExpiresAt: new Date(Date.now() + 5 * 60 * 1000)
        }
      }
    );

    const blockedByHold = await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secSilver.sectionId, price: 299 }] })
      .expect(409);
    expect(blockedByHold.body.code).toBe('CONFLICT');

    // Same price on held section or updating unheld GOLD still succeeds
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({
        sections: [
          { sectionId: f.secGold.sectionId, price: 410 },
          { sectionId: f.secSilver.sectionId, price: 240 }
        ]
      })
      .expect(200);

    // Expired hold allows updating SILVER
    await ShowInventory.updateOne(
      { showId: f.show.showId, seatId: f.seatS1.seatId },
      { $set: { holdExpiresAt: new Date(Date.now() - 60 * 1000) } }
    );
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secSilver.sectionId, price: 260 }] })
      .expect(200);

    // 5. Updating show to Auditorium 2 purges obsolete Aud 1 pricing rows cleanly
    await request(app)
      .put(`/api/shows/${f.show.showId}`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({
        scheduleId: f.schedule.scheduleId,
        movieId: f.movie.movieId,
        movieReleaseId: f.release.movieReleaseId,
        auditoriumId: f.aud2.auditoriumId,
        projectionId: f.proj.projectionId,
        showDate: f.showDate,
        showStartTime: '16:00:00',
        showStatus: 'SCHEDULED'
      })
      .expect(200);

    const pricingAfterMove = await request(app)
      .get(`/api/shows/${f.show.showId}/pricing`)
      .expect(200);
    expect(pricingAfterMove.body).toEqual([]);

    // Set pricing for Aud 2 section, then verify CANCELLED show rejects updates & DELETE cleans pricing rows
    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secAud2.sectionId, price: 500 }] })
      .expect(200);

    await request(app)
      .post(`/api/shows/${f.show.showId}/cancel`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ cancellationReason: 'Maintenance' })
      .expect(200);

    await request(app)
      .put(`/api/shows/${f.show.showId}/pricing`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ sections: [{ sectionId: f.secAud2.sectionId, price: 550 }] })
      .expect(409);

    await request(app)
      .delete(`/api/shows/${f.show.showId}`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .expect(204);

    expect(await ShowSectionPrice.countDocuments({ showId: f.show.showId })).toBe(0);
  });
});
