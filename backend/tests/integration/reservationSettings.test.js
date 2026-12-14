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
import { Booking } from '../../src/modules/bookings/booking.model.js';
import { BookingSeat } from '../../src/modules/bookings/bookingSeat.model.js';
import { ReservationSettings } from '../../src/modules/bookings/reservationSettings.model.js';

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

function getFutureFriday(weeksAhead = 1) {
  const istToday = getCurrentIstDate();
  const [y, m, d] = istToday.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  const deltaToNextFri = ((5 - dow + 7) % 7) || 7;
  return addDays(istToday, deltaToNextFri + (weeksAhead - 1) * 7);
}

describe('Phase 5 Reservation Settings API (/api/admin/reservation-settings)', () => {
  let app;
  let redis;
  let config;

  beforeAll(async () => {
    config = parseEnv(process.env);
    await connectMongo(config.mongoUri);
    redis = createRedisClient(config.redisUrl);
    app = createApp({ config, redis });
  });

  async function cleanAll() {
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
      ShowSectionPrice.deleteMany({}),
      Booking.deleteMany({}),
      BookingSeat.deleteMany({}),
      ReservationSettings.deleteMany({})
    ]);
  }

  beforeEach(async () => {
    await cleanAll();
  });

  afterAll(async () => {
    await cleanAll();
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser({ role }) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `SetPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Settings Admin',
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
          fullName: `Settings ${role}`,
          dob: '1993-02-15',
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

  it('enforces 401/403 RBAC, 400 validation, returns seeded 600/600 singleton, and updates audit fields', async () => {
    const admin = await seedUser({ role: 'ADMIN' });
    const host = await seedUser({ role: 'HOST' });
    const customer = await seedUser({ role: 'CUSTOMER' });

    await request(app).get('/api/admin/reservation-settings').expect(401);
    await request(app)
      .put('/api/admin/reservation-settings')
      .send({ holdDurationSeconds: 180, paymentDeadlineSeconds: 240 })
      .expect(401);

    for (const token of [customer.token, host.token]) {
      await request(app)
        .get('/api/admin/reservation-settings')
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
      await request(app)
        .put('/api/admin/reservation-settings')
        .set('Authorization', `Bearer ${token}`)
        .send({ holdDurationSeconds: 180, paymentDeadlineSeconds: 240 })
        .expect(403);
    }

    // Initial GET returns singleton defaults (600, 600, updatedByUserId: null)
    const initialRes = await request(app)
      .get('/api/admin/reservation-settings')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(initialRes.body).toMatchObject({
      holdDurationSeconds: 600,
      paymentDeadlineSeconds: 600,
      updatedByUserId: null
    });
    expect(initialRes.body.updatedAt).toBeTruthy();

    // Validation failures
    await request(app)
      .put('/api/admin/reservation-settings')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ holdDurationSeconds: 0, paymentDeadlineSeconds: 300 })
      .expect(400);
    await request(app)
      .put('/api/admin/reservation-settings')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ holdDurationSeconds: 300, paymentDeadlineSeconds: null })
      .expect(400);

    // Valid PUT updates singleton record with admin userId
    const updateRes = await request(app)
      .put('/api/admin/reservation-settings')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ holdDurationSeconds: 180, paymentDeadlineSeconds: 240 })
      .expect(200);
    expect(updateRes.body).toMatchObject({
      holdDurationSeconds: 180,
      paymentDeadlineSeconds: 240,
      updatedByUserId: admin.userId
    });
    expect(updateRes.body.updatedAt).toBeTruthy();

    // Subsequent GET reflects persisted values
    const afterGetRes = await request(app)
      .get('/api/admin/reservation-settings')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(afterGetRes.body).toMatchObject({
      holdDurationSeconds: 180,
      paymentDeadlineSeconds: 240,
      updatedByUserId: admin.userId
    });
  });

  it('applies updated holdDurationSeconds and paymentDeadlineSeconds to newly acquired holds and bookings', async () => {
    const admin = await seedUser({ role: 'ADMIN' });
    const host = await seedUser({ role: 'HOST' });
    const customer = await seedUser({ role: 'CUSTOMER' });

    await request(app)
      .put('/api/admin/reservation-settings')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ holdDurationSeconds: 120, paymentDeadlineSeconds: 150 })
      .expect(200);

    const [genreRes, langRes, certRes, projRes] = await Promise.all([
      request(app)
        .post('/api/genres')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ genreName: 'SetGenre' })
        .expect(201),
      request(app)
        .post('/api/languages')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ languageName: 'SetLang' })
        .expect(201),
      request(app)
        .post('/api/certificates')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ certificateSymbol: 'U', certificateDescription: 'Universal' })
        .expect(201),
      request(app)
        .post('/api/projections')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ projectionName: '2D Set' })
        .expect(201)
    ]);

    const movieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ movieTitle: 'Timer Movie', genreIds: [genreRes.body.genreId] })
      .expect(201);
    const movieId = movieRes.body.movieId;

    await request(app)
      .post(`/api/movies/${movieId}/projections`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionId: projRes.body.projectionId })
      .expect(201);
    const relRes = await request(app)
      .post(`/api/movies/${movieId}/releases`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        languageId: langRes.body.languageId,
        certificateId: certRes.body.certificateId,
        movieDuration: 110,
        releaseDate: getCurrentIstDate()
      })
      .expect(201);

    const theatreRes = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreName: 'Timer Plex',
        theatreLatitude: 19.076,
        theatreLongitude: 72.8777,
        state: 'Maharashtra',
        addressLine: '1 Timer Rd',
        locality: 'BKC',
        pincode: '400051',
        city: 'Mumbai'
      })
      .expect(201);
    const audRes = await request(app)
      .post(`/api/theatres/${theatreRes.body.theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ auditoriumName: 'Timer Audi', rows: 4, columns: 4 })
      .expect(201);
    const secRes = await request(app)
      .post(`/api/auditoriums/${audRes.body.auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sectionName: 'GOLD' })
      .expect(201);
    const seatRes = await request(app)
      .post(`/api/sections/${secRes.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
      .expect(201);

    const friday = getFutureFriday(1);
    const schedRes = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreId: theatreRes.body.theatreId,
        fromDate: friday,
        toDate: addDays(friday, 6),
        bookingStartDate: getCurrentIstDate()
      })
      .expect(201);
    await request(app)
      .post(`/api/schedules/${schedRes.body.scheduleId}/movie-releases`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ movieId, movieReleaseId: relRes.body.movieReleaseId })
      .expect(201);
    await request(app)
      .post(`/api/schedules/${schedRes.body.scheduleId}/publish`)
      .set('Authorization', `Bearer ${host.token}`)
      .expect(200);

    const showRes = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId: schedRes.body.scheduleId,
        movieId,
        movieReleaseId: relRes.body.movieReleaseId,
        auditoriumId: audRes.body.auditoriumId,
        projectionId: projRes.body.projectionId,
        showDate: addDays(friday, 1),
        showStartTime: '17:00:00'
      })
      .expect(201);

    await request(app)
      .put(`/api/shows/${showRes.body.showId}/pricing`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sections: [{ sectionId: secRes.body.sectionId, price: 250 }] })
      .expect(200);

    const beforeHoldMs = Date.now();
    const holdRes = await request(app)
      .post(`/api/shows/${showRes.body.showId}/holds`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ seatIds: [seatRes.body.seatId] })
      .expect(201);
    const holdDiffSec = (Date.parse(holdRes.body.expiresAt) - beforeHoldMs) / 1000;
    expect(holdDiffSec).toBeGreaterThan(105);
    expect(holdDiffSec).toBeLessThan(135);

    const beforeBkgMs = Date.now();
    const bkgRes = await request(app)
      .post(`/api/shows/${showRes.body.showId}/bookings`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ holdId: holdRes.body.holdId })
      .expect(201);
    const bkgDiffSec = (Date.parse(bkgRes.body.paymentDeadline) - beforeBkgMs) / 1000;
    expect(bkgDiffSec).toBeGreaterThan(135);
    expect(bkgDiffSec).toBeLessThan(165);
  });
});
