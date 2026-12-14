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
import { Payment } from '../../src/modules/payments/payment.model.js';
import { resetMockPaymentGateway } from '../../src/modules/payments/mockPaymentGateway.js';
import { Ticket } from '../../src/modules/tickets/ticket.model.js';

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

describe('Phase 5c Tickets Slice (/api/tickets)', () => {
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
      Payment.deleteMany({}),
      Ticket.deleteMany({})
    ]);
  }

  beforeEach(async () => {
    resetMockPaymentGateway();
    await cleanAll();
  });

  afterAll(async () => {
    resetMockPaymentGateway();
    await cleanAll();
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUser({ role }) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `TktPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Ticket Admin',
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
          fullName: `Ticket ${role}`,
          dob: '1994-03-15',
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
    const admin = await seedUser({ role: 'ADMIN' });
    const host = await seedUser({ role: 'HOST' });
    const customer = await seedUser({ role: 'CUSTOMER' });
    const otherCustomer = await seedUser({ role: 'CUSTOMER' });

    const genreRes = await request(app)
      .post('/api/genres')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ genreName: 'SciFiTicket' })
      .expect(201);
    const langRes = await request(app)
      .post('/api/languages')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ languageName: 'EnglishTicket' })
      .expect(201);
    const certRes = await request(app)
      .post('/api/certificates')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ certificateSymbol: 'UA', certificateDescription: 'Parental Guidance' })
      .expect(201);
    const projRes = await request(app)
      .post('/api/projections')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionName: 'IMAX 2D' })
      .expect(201);

    const movieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        movieTitle: 'Ticket Odyssey',
        movieDescription: 'Epic voyage',
        genreIds: [genreRes.body.genreId]
      })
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
        movieDuration: 135,
        releaseDate: getCurrentIstDate()
      })
      .expect(201);

    const theatreRes = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreName: 'CineSwift IMAX Plaza',
        theatreLatitude: 19.076,
        theatreLongitude: 72.8777,
        state: 'Maharashtra',
        addressLine: '101 Cinema Rd',
        locality: 'BKC',
        pincode: '400051',
        city: 'Mumbai'
      })
      .expect(201);
    const theatreId = theatreRes.body.theatreId;

    const audRes = await request(app)
      .post(`/api/theatres/${theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ auditoriumName: 'Audi 1', rows: 6, columns: 6 })
      .expect(201);
    const auditoriumId = audRes.body.auditoriumId;

    const secRes = await request(app)
      .post(`/api/auditoriums/${auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sectionName: 'GOLD' })
      .expect(201);
    const sectionId = secRes.body.sectionId;

    const seat1Res = await request(app)
      .post(`/api/sections/${sectionId}/seats`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
      .expect(201);
    const seat2Res = await request(app)
      .post(`/api/sections/${sectionId}/seats`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ rowName: 'A', seatPosition: 2, gridRow: 1, gridCol: 2 })
      .expect(201);

    const friday = getFutureFriday(1);
    const schedRes = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreId,
        fromDate: friday,
        toDate: addDays(friday, 6),
        bookingStartDate: getCurrentIstDate()
      })
      .expect(201);
    const scheduleId = schedRes.body.scheduleId;

    await request(app)
      .post(`/api/schedules/${scheduleId}/movie-releases`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ movieId, movieReleaseId: relRes.body.movieReleaseId })
      .expect(201);
    await request(app)
      .post(`/api/schedules/${scheduleId}/publish`)
      .set('Authorization', `Bearer ${host.token}`)
      .expect(200);

    const show1Res = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId,
        movieId,
        movieReleaseId: relRes.body.movieReleaseId,
        auditoriumId,
        projectionId: projRes.body.projectionId,
        showDate: addDays(friday, 1),
        showStartTime: '18:30:00'
      })
      .expect(201);
    const show1Id = show1Res.body.showId;

    await request(app)
      .put(`/api/shows/${show1Id}/pricing`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sections: [{ sectionId, price: 400 }] })
      .expect(200);

    const show2Res = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId,
        movieId,
        movieReleaseId: relRes.body.movieReleaseId,
        auditoriumId,
        projectionId: projRes.body.projectionId,
        showDate: addDays(friday, 2),
        showStartTime: '21:15:00'
      })
      .expect(201);
    const show2Id = show2Res.body.showId;

    await request(app)
      .put(`/api/shows/${show2Id}/pricing`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sections: [{ sectionId, price: 450 }] })
      .expect(200);

    return {
      admin,
      host,
      customer,
      otherCustomer,
      show1Id,
      show2Id,
      show1Date: addDays(friday, 1),
      seat1Id: seat1Res.body.seatId,
      seat2Id: seat2Res.body.seatId
    };
  }

  async function bookAndPayShow(showId, seatIds, customerToken, idemPrefix) {
    const holdRes = await request(app)
      .post(`/api/shows/${showId}/holds`)
      .set('Authorization', `Bearer ${customerToken}`)
      .send({ seatIds })
      .expect(201);

    const bkgRes = await request(app)
      .post(`/api/shows/${showId}/bookings`)
      .set('Authorization', `Bearer ${customerToken}`)
      .send({ holdId: holdRes.body.holdId })
      .expect(201);

    const payRes = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${customerToken}`)
      .set('Idempotency-Key', `${idemPrefix}_${Date.now()}`)
      .send({ bookingId: bkgRes.body.bookingId })
      .expect(201);

    return {
      booking: bkgRes.body,
      payment: payRes.body
    };
  }

  it('issues tickets idempotently on payment SUCCESS, serves metadata & PDF with RBAC, and verifies publicly', async () => {
    const {
      admin,
      host,
      customer,
      otherCustomer,
      show1Id,
      show1Date,
      seat1Id,
      seat2Id
    } = await seedShowFixture();

    const holdRes = await request(app)
      .post(`/api/shows/${show1Id}/holds`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ seatIds: [seat1Id, seat2Id] })
      .expect(201);
    const bkgRes = await request(app)
      .post(`/api/shows/${show1Id}/bookings`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ holdId: holdRes.body.holdId })
      .expect(201);
    const bookingId = bkgRes.body.bookingId;

    // Auth & missing ticket checks
    await request(app).get(`/api/tickets/booking/${bookingId}`).expect(401);
    await request(app)
      .get('/api/tickets/booking/invalid')
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(400);
    await request(app)
      .get(`/api/tickets/booking/${bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(404);

    // Unknown & blank ticket verify are public 200 { valid: false }
    const unknownVerify = await request(app).get('/api/tickets/TKT-NOTFOUND/verify').expect(200);
    expect(unknownVerify.body).toEqual({
      valid: false,
      ticketNumber: 'TKT-NOTFOUND'
    });
    const blankVerify = await request(app).get('/api/tickets/%20/verify').expect(200);
    expect(blankVerify.body.valid).toBe(false);

    // Initiate & simulate SUCCESS -> issues Ticket automatically
    const payRes = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${customer.token}`)
      .set('Idempotency-Key', 'tkt_pay_1')
      .send({ bookingId })
      .expect(201);
    await request(app)
      .post(`/api/payments/${payRes.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    // Idempotent second SUCCESS simulate must not fail or create duplicate ticket
    await request(app)
      .post(`/api/payments/${payRes.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    // Ownership checks for getTicketByBookingId & PDF
    await request(app)
      .get(`/api/tickets/booking/${bookingId}`)
      .set('Authorization', `Bearer ${otherCustomer.token}`)
      .expect(403);
    await request(app)
      .get(`/api/tickets/booking/${bookingId}`)
      .set('Authorization', `Bearer ${host.token}`)
      .expect(403);
    await request(app)
      .get(`/api/tickets/booking/${bookingId}/download`)
      .set('Authorization', `Bearer ${otherCustomer.token}`)
      .expect(403);

    const ticketRes = await request(app)
      .get(`/api/tickets/booking/${bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(200);
    expect(ticketRes.body).toMatchObject({
      bookingId,
      userId: customer.userId,
      showId: show1Id,
      status: 'ACTIVE'
    });
    expect(ticketRes.body.ticketId).toEqual(expect.any(Number));
    expect(ticketRes.body.ticketNumber).toMatch(/^TKT-[A-F0-9]{32}$/);
    expect(ticketRes.body.issuedAt).toBeTruthy();

    // Admin can fetch ticket metadata too
    const adminTicketRes = await request(app)
      .get(`/api/tickets/booking/${bookingId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminTicketRes.body.ticketNumber).toBe(ticketRes.body.ticketNumber);

    // PDF download returns real application/pdf bytes
    const pdfRes = await request(app)
      .get(`/api/tickets/booking/${bookingId}/download`)
      .set('Authorization', `Bearer ${customer.token}`)
      .buffer(true)
      .expect(200);
    expect(pdfRes.headers['content-type']).toMatch(/application\/pdf/);
    expect(pdfRes.headers['content-disposition']).toBe(
      `attachment; filename="ticket-${bookingId}.pdf"`
    );
    expect(Number(pdfRes.headers['content-length'])).toBeGreaterThan(500);
    expect(Buffer.isBuffer(pdfRes.body)).toBe(true);
    expect(pdfRes.body.subarray(0, 5).toString('ascii')).toBe('%PDF-');

    // Public verification returns show/theatre/seats details
    const verifyRes = await request(app)
      .get(`/api/tickets/${ticketRes.body.ticketNumber}/verify`)
      .expect(200);
    expect(verifyRes.body).toMatchObject({
      valid: true,
      ticketNumber: ticketRes.body.ticketNumber,
      bookingReference: bkgRes.body.bookingReference,
      showId: show1Id,
      movieTitle: 'Ticket Odyssey',
      theatreName: 'CineSwift IMAX Plaza',
      auditoriumName: 'Audi 1',
      showDate: show1Date,
      showStartTime: '18:30:00',
      seatNumbers: ['A1', 'A2'],
      ticketStatus: 'ACTIVE'
    });
    expect(verifyRes.body.issuedAt).toBeTruthy();

    // Host verify works too
    const hostVerify = await request(app)
      .get(`/api/tickets/${ticketRes.body.ticketNumber}/verify`)
      .set('Authorization', `Bearer ${host.token}`)
      .expect(200);
    expect(hostVerify.body.valid).toBe(true);
  });

  it('invalidates ticket on customer cancellation, show cancellation cascade, and rejects completed show at verify', async () => {
    const { host, customer, show1Id, show2Id, seat1Id, seat2Id } = await seedShowFixture();

    // 1. Booking 1: paid -> cancelled directly by customer
    const b1 = await bookAndPayShow(show1Id, [seat1Id], customer.token, 'tkt_cancel_cust');
    await request(app)
      .post(`/api/payments/${b1.payment.paymentId}/simulate`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    const tkt1Before = await request(app)
      .get(`/api/tickets/booking/${b1.booking.bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(200);
    expect(tkt1Before.body.status).toBe('ACTIVE');

    const cancelRes = await request(app)
      .put(`/api/bookings/${b1.booking.bookingId}/cancel`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ cancellationReason: 'Plan changed' })
      .expect(200);
    expect(cancelRes.body.bookingStatus).toBe('CANCELLED');
    expect(cancelRes.body.refundStatus).toBe('COMPLETED');

    const tkt1After = await request(app)
      .get(`/api/tickets/booking/${b1.booking.bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(200);
    expect(tkt1After.body.status).toBe('CANCELLED');

    await request(app)
      .get(`/api/tickets/booking/${b1.booking.bookingId}/download`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(409);

    const verify1After = await request(app)
      .get(`/api/tickets/${tkt1Before.body.ticketNumber}/verify`)
      .expect(200);
    expect(verify1After.body.valid).toBe(false);
    expect(verify1After.body.ticketStatus).toBe('CANCELLED');

    // 2. Booking 2 on show 2: paid -> show cancelled by host -> booking/payment/ticket cascade
    const b2 = await bookAndPayShow(show2Id, [seat2Id], customer.token, 'tkt_cancel_show');
    await request(app)
      .post(`/api/payments/${b2.payment.paymentId}/simulate`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    const tkt2Before = await request(app)
      .get(`/api/tickets/booking/${b2.booking.bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(200);
    expect(tkt2Before.body.status).toBe('ACTIVE');

    await request(app)
      .post(`/api/shows/${show2Id}/cancel`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ cancellationReason: 'Projector maintenance' })
      .expect(200);

    const tkt2After = await request(app)
      .get(`/api/tickets/booking/${b2.booking.bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(200);
    expect(tkt2After.body.status).toBe('CANCELLED');

    await request(app)
      .get(`/api/tickets/booking/${b2.booking.bookingId}/download`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(409);

    const verify2After = await request(app)
      .get(`/api/tickets/${tkt2Before.body.ticketNumber}/verify`)
      .expect(200);
    expect(verify2After.body.valid).toBe(false);
    expect(verify2After.body.ticketStatus).toBe('CANCELLED');

    // 3. Completed show reports valid=false while ticketStatus remains ACTIVE
    const b3 = await bookAndPayShow(show1Id, [seat1Id], customer.token, 'tkt_completed_show');
    await request(app)
      .post(`/api/payments/${b3.payment.paymentId}/simulate`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    const tkt3 = await request(app)
      .get(`/api/tickets/booking/${b3.booking.bookingId}`)
      .set('Authorization', `Bearer ${customer.token}`)
      .expect(200);

    await Show.updateOne({ showId: show1Id }, { $set: { showStatus: 'COMPLETED' } });
    const verifyCompleted = await request(app)
      .get(`/api/tickets/${tkt3.body.ticketNumber}/verify`)
      .expect(200);
    expect(verifyCompleted.body.valid).toBe(false);
    expect(verifyCompleted.body.ticketStatus).toBe('ACTIVE');
  });
});
