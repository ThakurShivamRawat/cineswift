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
import { reclaimExpiredPendingBookingsBatch } from '../../src/modules/bookings/booking.service.js';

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

describe('Phase 5 Core Bookings Slice (/api/shows/:showId/bookings & /api/bookings)', () => {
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
      ShowSectionPrice.deleteMany({}),
      Booking.deleteMany({}),
      BookingSeat.deleteMany({})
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
      ShowSectionPrice.deleteMany({}),
      Booking.deleteMany({}),
      BookingSeat.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser({ role }) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `BookPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Booking Admin',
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
          fullName: `Booking ${role}`,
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

  async function seedShowFixture() {
    const tag = crypto.randomBytes(2).toString('hex');
    const host1 = await seedUser({ role: 'HOST' });
    const customer1 = await seedUser({ role: 'CUSTOMER' });
    const customer2 = await seedUser({ role: 'CUSTOMER' });
    const admin = await seedUser({ role: 'ADMIN' });

    const genre = await request(app)
      .post('/api/genres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ genreName: `SciFi_${tag}` })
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
        movieTitle: `Booking Film ${tag}`,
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
        theatreName: `Booking Plex ${tag}`,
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

    const fromDate = getFutureFriday(1);
    const toDate = addDays(fromDate, 6);
    const bookingStartDate = getCurrentIstDate();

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
    const show1 = await request(app)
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

    const show2 = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host1.token}`)
      .send({
        scheduleId: sched.body.scheduleId,
        movieId: movie.body.movieId,
        movieReleaseId: release.body.movieReleaseId,
        auditoriumId: aud1.body.auditoriumId,
        projectionId: proj.body.projectionId,
        showDate,
        showStartTime: '17:00:00'
      })
      .expect(201);

    await request(app)
      .put(`/api/shows/${show1.body.showId}/pricing`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sections: [{ sectionId: secGold.body.sectionId, price: 350.5 }] })
      .expect(200);

    await request(app)
      .put(`/api/shows/${show2.body.showId}/pricing`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sections: [{ sectionId: secGold.body.sectionId, price: 400 }] })
      .expect(200);

    return {
      host1,
      customer1,
      customer2,
      admin,
      theatre: theatre.body,
      aud1: aud1.body,
      secGold: secGold.body,
      seat1: seat1.body,
      seat2: seat2.body,
      seat3: seat3.body,
      movie: movie.body,
      release: release.body,
      proj: proj.body,
      schedule: sched.body,
      show1: show1.body,
      show2: show2.body,
      showDate
    };
  }

  it('enforces auth, validation, hold ownership, expiry reclamation, idempotency, and double-booking guards', async () => {
    const f = await seedShowFixture();

    await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .send({ holdId: 'hold-missing' })
      .expect(401);

    await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: '   ' })
      .expect(400);

    await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: 'non-existent-hold' })
      .expect(404);

    // Acquire a hold for customer1
    const holdRes = await request(app)
      .post(`/api/shows/${f.show1.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat1.seatId, f.seat2.seatId] })
      .expect(201);
    const holdId = holdRes.body.holdId;

    // Customer2 cannot convert Customer1's hold (403 ACCESS_DENIED)
    await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ holdId })
      .expect(403);

    // Hold belonging to show1 cannot be booked against show2
    await request(app)
      .post(`/api/shows/${f.show2.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId })
      .expect(404);

    // Expired hold returns 404 and reclaims seats back to AVAILABLE
    await ShowInventory.updateMany(
      { showId: f.show1.showId, holdId },
      { $set: { holdExpiresAt: new Date(Date.now() - 10_000) } }
    );
    await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId })
      .expect(404);

    const reclaimed = await ShowInventory.find({
      showId: f.show1.showId,
      seatId: { $in: [f.seat1.seatId, f.seat2.seatId] }
    }).lean();
    expect(reclaimed.every((r) => r.status === 'AVAILABLE' && r.holdId === null)).toBe(true);

    // Re-acquire hold and convert cleanly
    const freshHold = await request(app)
      .post(`/api/shows/${f.show1.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat1.seatId, f.seat2.seatId] })
      .expect(201);

    const created = await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: freshHold.body.holdId })
      .expect(201);

    expect(created.body.bookingId).toEqual(expect.any(Number));
    expect(created.body.bookingReference).toMatch(/^BKG-[A-Z0-9]{8}$/);
    expect(created.body.holdId).toBe(freshHold.body.holdId);
    expect(created.body.userId).toBe(f.customer1.userId);
    expect(created.body.showId).toBe(f.show1.showId);
    expect(created.body.bookingStatus).toBe('PENDING_PAYMENT');
    expect(created.body.totalAmount).toBe(701);
    expect(created.body.showStatus).toBe('SCHEDULED');
    expect(created.body.paymentStatus).toBeNull();
    expect(created.body.refundStatus).toBe('NONE');
    expect(created.body.canCancel).toBe(false);
    expect(created.body.seats).toHaveLength(2);
    expect(created.body.seats[0]).toMatchObject({
      seatId: f.seat1.seatId,
      sectionId: f.secGold.sectionId,
      price: 350.5,
      seatStatus: 'BOOKED',
      rowName: 'A',
      seatPosition: 1,
      sectionName: 'GOLD',
      seatLabel: 'GOLD - A1'
    });

    // Inventory rows are BOOKED with cleared hold fields
    const bookedInv = await ShowInventory.find({
      showId: f.show1.showId,
      seatId: { $in: [f.seat1.seatId, f.seat2.seatId] }
    }).lean();
    expect(bookedInv.every((r) => r.status === 'BOOKED' && r.holdId === null)).toBe(true);

    // Hold GET now reflects CONVERTED status for owner, 403 for non-owner
    const convertedHold = await request(app)
      .get(`/api/shows/${f.show1.showId}/holds/${freshHold.body.holdId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(convertedHold.body.status).toBe('CONVERTED');
    expect(convertedHold.body.totalAmount).toBe('701.00');

    await request(app)
      .get(`/api/shows/${f.show1.showId}/holds/${freshHold.body.holdId}`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(403);

    // Idempotent replay for same customer + show returns identical booking
    const replay = await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: freshHold.body.holdId })
      .expect(201);
    expect(replay.body.bookingId).toBe(created.body.bookingId);
    expect(replay.body.bookingReference).toBe(created.body.bookingReference);

    // Same holdId used by another customer or against wrong show -> 409 CONFLICT
    await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ holdId: freshHold.body.holdId })
      .expect(409);

    await request(app)
      .post(`/api/shows/${f.show2.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: freshHold.body.holdId })
      .expect(409);

    // Cannot acquire hold on BOOKED seat
    await request(app)
      .post(`/api/shows/${f.show1.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ seatIds: [f.seat1.seatId] })
      .expect(409);
  });

  it('supports GET booking details, my bookings paging/filters, PUT/POST cancel, expiration sweep, and show cancel cascade', async () => {
    const f = await seedShowFixture();

    const h1 = await request(app)
      .post(`/api/shows/${f.show1.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat1.seatId] })
      .expect(201);
    const b1 = await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: h1.body.holdId })
      .expect(201);

    const h2 = await request(app)
      .post(`/api/shows/${f.show2.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ seatIds: [f.seat2.seatId] })
      .expect(201);
    const b2 = await request(app)
      .post(`/api/shows/${f.show2.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ holdId: h2.body.holdId })
      .expect(201);

    // GET /api/bookings/:bookingId ownership & admin access
    await request(app)
      .get(`/api/bookings/${b1.body.bookingId}`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(403);

    await request(app)
      .get(`/api/bookings/${b1.body.bookingId}`)
      .set('Authorization', `Bearer ${f.admin.token}`)
      .expect(200);

    // GET /api/bookings/my list and paged with filters
    const myList = await request(app)
      .get('/api/bookings/my?status=PENDING_PAYMENT&timeline=UPCOMING')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(myList.body).toHaveLength(2);
    expect(myList.body[0].bookingId).toBe(b2.body.bookingId);

    const myPaged = await request(app)
      .get('/api/bookings/my?page=0&size=1')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(myPaged.body.content).toHaveLength(1);
    expect(myPaged.body.totalElements).toBe(2);
    expect(myPaged.body.totalPages).toBe(2);

    // Cancel via PUT by non-owner rejected (403)
    await request(app)
      .put(`/api/bookings/${b1.body.bookingId}/cancel`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ cancellationReason: 'Not mine' })
      .expect(403);

    // Cancel b1 via PUT releases ShowInventory back to AVAILABLE
    const cancelledB1 = await request(app)
      .put(`/api/bookings/${b1.body.bookingId}/cancel`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ cancellationReason: 'Change of plans' })
      .expect(200);
    expect(cancelledB1.body.bookingStatus).toBe('CANCELLED');
    expect(cancelledB1.body.cancellationReason).toBe('Change of plans');
    expect(cancelledB1.body.seats[0].seatStatus).toBe('CANCELLED');

    const invAfterCancel = await ShowInventory.findOne({
      showId: f.show1.showId,
      seatId: f.seat1.seatId
    }).lean();
    expect(invAfterCancel.status).toBe('AVAILABLE');

    // Re-cancelling returns 409 CONFLICT
    await request(app)
      .post(`/api/bookings/${b1.body.bookingId}/cancel`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ cancellationReason: 'Twice' })
      .expect(409);

    // Deleted show blocked because booking history exists (409)
    await request(app)
      .delete(`/api/shows/${f.show1.showId}`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .expect(409);

    // Seat1 can now be held and booked again cleanly!
    const hRebook = await request(app)
      .post(`/api/shows/${f.show1.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ seatIds: [f.seat1.seatId] })
      .expect(201);
    const bRebook = await request(app)
      .post(`/api/shows/${f.show1.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ holdId: hRebook.body.holdId })
      .expect(201);

    // Test Show cancel cascades cancellation to active bookings on show2
    await request(app)
      .post(`/api/shows/${f.show2.showId}/cancel`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ cancellationReason: 'AC failure' })
      .expect(200);

    const refreshedB2 = await request(app)
      .get(`/api/bookings/${b2.body.bookingId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(refreshedB2.body.bookingStatus).toBe('CANCELLED');
    expect(refreshedB2.body.cancellationReason).toBe('AC failure');
    expect(refreshedB2.body.seats[0].seatStatus).toBe('CANCELLED');

    // Test expired PENDING_PAYMENT deadline reclamation batch on bRebook
    await Booking.updateOne(
      { bookingId: bRebook.body.bookingId },
      { $set: { paymentDeadline: new Date(Date.now() - 5000) } }
    );
    const expiredCount = await reclaimExpiredPendingBookingsBatch(20);
    expect(expiredCount).toBe(1);

    const refreshedRebook = await request(app)
      .get(`/api/bookings/${bRebook.body.bookingId}`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(200);
    expect(refreshedRebook.body.bookingStatus).toBe('CANCELLED');
    expect(refreshedRebook.body.cancellationReason).toBe('Payment deadline expired');

    const releasedRebookInv = await ShowInventory.findOne({
      showId: f.show1.showId,
      seatId: f.seat1.seatId
    }).lean();
    expect(releasedRebookInv.status).toBe('AVAILABLE');
  });
});
