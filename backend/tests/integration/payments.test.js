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
import { Payment } from '../../src/modules/payments/payment.model.js';
import { Ticket } from '../../src/modules/tickets/ticket.model.js';
import {
  resetMockPaymentGateway,
  setSimulateRefundFailure
} from '../../src/modules/payments/mockPaymentGateway.js';
import { claimAndProcessRefund } from '../../src/modules/payments/paymentRefund.service.js';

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

describe('Phase 5 Payment & Refund Slice (/api/payments & /api/admin/payments)', () => {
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
    resetMockPaymentGateway();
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
      Payment.deleteMany({}),
      Ticket.deleteMany({})
    ]);
  });

  afterAll(async () => {
    resetMockPaymentGateway();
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
      Payment.deleteMany({}),
      Ticket.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser({ role }) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `PayPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Payment Admin',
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
          fullName: `Pay ${role}`,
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

  async function seedBookingFixture() {
    const tag = crypto.randomBytes(2).toString('hex');
    const host1 = await seedUser({ role: 'HOST' });
    const customer1 = await seedUser({ role: 'CUSTOMER' });
    const customer2 = await seedUser({ role: 'CUSTOMER' });
    const admin = await seedUser({ role: 'ADMIN' });

    const genre = await request(app)
      .post('/api/genres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ genreName: `PayGenre_${tag}` })
      .expect(201);

    const lang = await request(app)
      .post('/api/languages')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ languageName: `PayLang_${tag}` })
      .expect(201);

    const cert = await request(app)
      .post('/api/certificates')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ certificateSymbol: `UP_${tag}`, certificateDescription: 'Parental guidance' })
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
        movieTitle: `Payment Film ${tag}`,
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
        theatreName: `Pay Plex ${tag}`,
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

    await request(app)
      .put(`/api/shows/${show.body.showId}/pricing`)
      .set('Authorization', `Bearer ${host1.token}`)
      .send({ sections: [{ sectionId: secGold.body.sectionId, price: 325 }] })
      .expect(200);

    async function holdAndBook(custToken, seatIds) {
      const h = await request(app)
        .post(`/api/shows/${show.body.showId}/holds`)
        .set('Authorization', `Bearer ${custToken}`)
        .send({ seatIds })
        .expect(201);
      const b = await request(app)
        .post(`/api/shows/${show.body.showId}/bookings`)
        .set('Authorization', `Bearer ${custToken}`)
        .send({ holdId: h.body.holdId })
        .expect(201);
      return b.body;
    }

    const booking1 = await holdAndBook(customer1.token, [seat1.body.seatId]);
    const booking2 = await holdAndBook(customer1.token, [seat2.body.seatId]);

    return {
      host1,
      customer1,
      customer2,
      admin,
      seat1: seat1.body,
      seat2: seat2.body,
      seat3: seat3.body,
      show: show.body,
      booking1,
      booking2
    };
  }

  it('enforces auth, RBAC, idempotency, active-attempt guards, simulation transitions, and booking settlement', async () => {
    const f = await seedBookingFixture();

    // Unauthenticated & non-CUSTOMER POST /api/payments
    await request(app)
      .post('/api/payments')
      .set('Idempotency-Key', 'idem-1')
      .send({ bookingId: f.booking1.bookingId })
      .expect(401);

    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.host1.token}`)
      .set('Idempotency-Key', 'idem-host')
      .send({ bookingId: f.booking1.bookingId })
      .expect(403);

    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.admin.token}`)
      .set('Idempotency-Key', 'idem-admin')
      .send({ bookingId: f.booking1.bookingId })
      .expect(403);

    // Other customer's booking -> 403
    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .set('Idempotency-Key', 'idem-other')
      .send({ bookingId: f.booking1.bookingId })
      .expect(403);

    // Idempotency key required / mismatch validation
    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ bookingId: f.booking1.bookingId })
      .expect(400);

    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'key-a')
      .send({ bookingId: f.booking1.bookingId, idempotencyKey: 'key-b' })
      .expect(400);

    // Successful initiation (201)
    const init1 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'key-b1-try1')
      .send({ bookingId: f.booking1.bookingId })
      .expect(201);

    expect(init1.body).toMatchObject({
      bookingId: f.booking1.bookingId,
      userId: f.customer1.userId,
      amount: 325,
      currency: 'INR',
      idempotencyKey: 'key-b1-try1',
      status: 'PENDING',
      refundStatus: 'NONE',
      appliedToBooking: false
    });
    expect(init1.body.gatewayReference).toMatch(/^MOCK-GW-INIT-/);

    // Idempotent replay returns same payment
    const replay1 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ bookingId: f.booking1.bookingId, idempotencyKey: 'key-b1-try1' })
      .expect(201);
    expect(replay1.body.paymentId).toBe(init1.body.paymentId);

    // Reusing same key for different booking -> 409 CONFLICT
    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'key-b1-try1')
      .send({ bookingId: f.booking2.bookingId })
      .expect(409);

    // Duplicate active PENDING attempt for same booking with different key -> 409 CONFLICT
    await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'key-b1-dup')
      .send({ bookingId: f.booking1.bookingId })
      .expect(409);

    // GET access control
    await request(app)
      .get(`/api/payments/${init1.body.paymentId}`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(403);

    await request(app)
      .get(`/api/payments/booking/${f.booking1.bookingId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);

    // Simulate PENDING idempotently, then FAILURE, then conflict on terminal SUCCESS
    const simPending = await request(app)
      .post(`/api/payments/${init1.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'PENDING' })
      .expect(200);
    expect(simPending.body.status).toBe('PENDING');

    const simFail = await request(app)
      .post(`/api/payments/${init1.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'FAILURE', reason: '  Insufficient funds  ' })
      .expect(200);
    expect(simFail.body.status).toBe('FAILED');
    expect(simFail.body.failureReason).toBe('Insufficient funds');
    expect(simFail.body.appliedToBooking).toBe(false);

    // Failed terminal payment cannot transition to SUCCESS (409), replay FAILURE returns 200
    await request(app)
      .post(`/api/payments/${init1.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(409);

    await request(app)
      .post(`/api/payments/${init1.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'FAILURE' })
      .expect(200);

    // Booking still PENDING_PAYMENT and reports paymentStatus: FAILED
    const bookingAfterFail = await request(app)
      .get(`/api/bookings/${f.booking1.bookingId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(bookingAfterFail.body.bookingStatus).toBe('PENDING_PAYMENT');
    expect(bookingAfterFail.body.paymentStatus).toBe('FAILED');

    // Retry payment with fresh key -> simulate EXPIRED -> special late SUCCESS transition settles booking
    const init2 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'key-b1-try2')
      .send({ bookingId: f.booking1.bookingId })
      .expect(201);

    await request(app)
      .post(`/api/payments/${init2.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'EXPIRED' })
      .expect(200);

    const simLateSuccess = await request(app)
      .post(`/api/payments/${init2.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);
    expect(simLateSuccess.body.status).toBe('SUCCEEDED');
    expect(simLateSuccess.body.appliedToBooking).toBe(true);
    expect(simLateSuccess.body.refundStatus).toBe('NONE');

    const settledBooking = await request(app)
      .get(`/api/bookings/${f.booking1.bookingId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(settledBooking.body.bookingStatus).toBe('CONFIRMED');
    expect(settledBooking.body.paymentStatus).toBe('SUCCEEDED');
    expect(settledBooking.body.refundStatus).toBe('NONE');
    expect(settledBooking.body.canCancel).toBe(true);

    // Production guard hides simulate endpoint
    const prodApp = createApp({ config: { ...config, nodeEnv: 'production' }, redis });
    await request(prodApp)
      .post(`/api/payments/${init2.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(404);
  });

  it('handles cancellation refunds, late-payment refunds, pending-payment expiry, show cancel refunds, and admin retry', async () => {
    const f = await seedBookingFixture();

    // 1. Settle booking1, then customer cancels -> automatic mock refund COMPLETED & inventory RELEASED
    const p1 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'pay-settle-1')
      .send({ bookingId: f.booking1.bookingId })
      .expect(201);

    await request(app)
      .post(`/api/payments/${p1.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    const cancelledB1 = await request(app)
      .put(`/api/bookings/${f.booking1.bookingId}/cancel`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .send({ cancellationReason: 'Plans changed' })
      .expect(200);
    expect(cancelledB1.body.bookingStatus).toBe('CANCELLED');
    expect(cancelledB1.body.paymentStatus).toBe('SUCCEEDED');
    expect(cancelledB1.body.refundStatus).toBe('COMPLETED');

    const p1AfterCancel = await request(app)
      .get(`/api/payments/${p1.body.paymentId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(p1AfterCancel.body.appliedToBooking).toBe(true);
    expect(p1AfterCancel.body.refundStatus).toBe('COMPLETED');

    // 2. Active PENDING payment on booking2 -> expired booking cancels booking AND expires payment
    const p2 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .set('Idempotency-Key', 'pay-pend-2')
      .send({ bookingId: f.booking2.bookingId })
      .expect(201);

    await Booking.updateOne(
      { bookingId: f.booking2.bookingId },
      { $set: { paymentDeadline: new Date(Date.now() - 5000) } }
    );
    expect(await reclaimExpiredPendingBookingsBatch(20)).toBe(1);

    const p2Expired = await request(app)
      .get(`/api/payments/${p2.body.paymentId}`)
      .set('Authorization', `Bearer ${f.customer1.token}`)
      .expect(200);
    expect(p2Expired.body.status).toBe('EXPIRED');
    expect(p2Expired.body.failureReason).toBe('Booking cancelled');

    // Late SUCCESS on expired booking2 triggers non-applied automatic refund COMPLETED
    const lateB2 = await request(app)
      .post(`/api/payments/${p2.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.admin.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);
    expect(lateB2.body.status).toBe('SUCCEEDED');
    expect(lateB2.body.appliedToBooking).toBe(false);
    expect(lateB2.body.refundStatus).toBe('COMPLETED');

    // 3. Simulate refund failure across 3 automatic attempts -> FAILED -> ADMIN search & retryRefund -> COMPLETED
    const hold3 = await request(app)
      .post(`/api/shows/${f.show.showId}/holds`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ seatIds: [f.seat3.seatId] })
      .expect(201);
    const b3 = await request(app)
      .post(`/api/shows/${f.show.showId}/bookings`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ holdId: hold3.body.holdId })
      .expect(201);

    const p3 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .set('Idempotency-Key', 'pay-settle-3')
      .send({ bookingId: b3.body.bookingId })
      .expect(201);

    await request(app)
      .post(`/api/payments/${p3.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    setSimulateRefundFailure(true, 'Mock bank timeout');
    // Show cancel cancels b3 (attempt 1 -> refundStatus stays REQUIRED)
    await request(app)
      .post(`/api/shows/${f.show.showId}/cancel`)
      .set('Authorization', `Bearer ${f.host1.token}`)
      .send({ cancellationReason: 'Power outage' })
      .expect(200);

    await claimAndProcessRefund(p3.body.paymentId); // Attempt 2 -> REQUIRED
    await claimAndProcessRefund(p3.body.paymentId); // Attempt 3 -> FAILED

    // Non-admin blocked from /api/admin/payments
    await request(app)
      .get('/api/admin/payments')
      .set('Authorization', `Bearer ${f.customer2.token}`)
      .expect(403);

    const failedList = await request(app)
      .get('/api/admin/payments?failedRefundsOnly=true')
      .set('Authorization', `Bearer ${f.admin.token}`)
      .expect(200);
    expect(failedList.body.content).toHaveLength(1);
    expect(failedList.body.content[0].paymentId).toBe(p3.body.paymentId);
    expect(failedList.body.content[0].refundStatus).toBe('FAILED');
    expect(failedList.body.content[0].automaticRefundAttempts).toBe(3);

    resetMockPaymentGateway();
    const retried = await request(app)
      .post(`/api/admin/payments/${p3.body.paymentId}/refund/retry`)
      .set('Authorization', `Bearer ${f.admin.token}`)
      .expect(200);
    expect(retried.body.refundStatus).toBe('COMPLETED');
    expect(retried.body.manualRefundAttempts).toBe(1);
    expect(retried.body.lastAdminRefundUserId).toBe(f.admin.userId);
    expect(retried.body.lastRefundFailureReason).toBeNull();
  });
});
