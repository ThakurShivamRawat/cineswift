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
import { Ticket } from '../../src/modules/tickets/ticket.model.js';
import { resetMockPaymentGateway } from '../../src/modules/payments/mockPaymentGateway.js';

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

describe('Phase 5 Host & Admin Booking Reports Slice', () => {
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

  async function seedUser({ role, fullName }) {
    const email = uniqueEmail(role.toLowerCase());
    const password = `RepPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: fullName || 'Report Admin',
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
          fullName: fullName || `Report ${role}`,
          dob: '1993-04-20',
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
      fullName: meRes.body.fullName,
      token: loginRes.body.accessToken
    };
  }

  it('supports /api/host/bookings, /api/host/shows/:showId/occupancy, and /api/admin/bookings with RBAC, filters, sorting, and pagination', async () => {
    const admin = await seedUser({ role: 'ADMIN', fullName: 'Sys Admin' });
    const host1 = await seedUser({ role: 'HOST', fullName: 'Host One' });
    const host2 = await seedUser({ role: 'HOST', fullName: 'Host Two' });
    const cust1 = await seedUser({ role: 'CUSTOMER', fullName: 'Alice Booker' });
    const cust2 = await seedUser({ role: 'CUSTOMER', fullName: 'Bob Booker' });

    const [genreRes, langRes, certRes, projRes] = await Promise.all([
      request(app)
        .post('/api/genres')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ genreName: 'DramaRep' })
        .expect(201),
      request(app)
        .post('/api/languages')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ languageName: 'HindiRep' })
        .expect(201),
      request(app)
        .post('/api/certificates')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ certificateSymbol: 'UA', certificateDescription: 'Parental Guidance' })
        .expect(201),
      request(app)
        .post('/api/projections')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ projectionName: 'IMAX 2D' })
        .expect(201)
    ]);

    const movieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ movieTitle: 'Report Chronicle', genreIds: [genreRes.body.genreId] })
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
        movieDuration: 120,
        releaseDate: getCurrentIstDate()
      })
      .expect(201);
    const releaseId = relRes.body.movieReleaseId;

    const friday = getFutureFriday(1);
    const day1 = addDays(friday, 1);
    const day2 = addDays(friday, 2);

    async function setupHostVenue(hostToken, name, city) {
      const tRes = await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreName: name,
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          state: 'Maharashtra',
          addressLine: `${name} Ave`,
          locality: 'Center',
          pincode: '400051',
          city
        })
        .expect(201);
      const tId = tRes.body.theatreId;

      const aRes = await request(app)
        .post(`/api/theatres/${tId}/auditoriums`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ auditoriumName: `${name} Audi`, rows: 4, columns: 4 })
        .expect(201);
      const aId = aRes.body.auditoriumId;

      const sRes = await request(app)
        .post(`/api/auditoriums/${aId}/sections`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ sectionName: 'GOLD' })
        .expect(201);
      const secId = sRes.body.sectionId;

      const seats = [];
      for (let i = 1; i <= 4; i++) {
        const seatRes = await request(app)
          .post(`/api/sections/${secId}/seats`)
          .set('Authorization', `Bearer ${hostToken}`)
          .send({ rowName: 'A', seatPosition: i, gridRow: 0, gridCol: i - 1 })
          .expect(201);
        seats.push(seatRes.body.seatId);
      }

      const schRes = await request(app)
        .post('/api/schedules')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          theatreId: tId,
          fromDate: friday,
          toDate: addDays(friday, 6),
          bookingStartDate: getCurrentIstDate()
        })
        .expect(201);
      const schId = schRes.body.scheduleId;

      await request(app)
        .post(`/api/schedules/${schId}/movie-releases`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ movieId, movieReleaseId: releaseId })
        .expect(201);
      await request(app)
        .post(`/api/schedules/${schId}/publish`)
        .set('Authorization', `Bearer ${hostToken}`)
        .expect(200);

      return { tId, aId, secId, schId, seats };
    }

    const v1 = await setupHostVenue(host1.token, 'Host1 Grand', 'Mumbai');
    const v2 = await setupHostVenue(host2.token, 'Host2 Royale', 'Pune');

    async function createPricedShow(hostToken, v, showDate, time) {
      const sh = await request(app)
        .post('/api/shows')
        .set('Authorization', `Bearer ${hostToken}`)
        .send({
          scheduleId: v.schId,
          movieId,
          movieReleaseId: releaseId,
          auditoriumId: v.aId,
          projectionId: projRes.body.projectionId,
          showDate,
          showStartTime: time
        })
        .expect(201);
      await request(app)
        .put(`/api/shows/${sh.body.showId}/pricing`)
        .set('Authorization', `Bearer ${hostToken}`)
        .send({ sections: [{ sectionId: v.secId, price: 300 }] })
        .expect(200);
      return sh.body.showId;
    }

    const show1Id = await createPricedShow(host1.token, v1, day1, '14:00:00');
    const show2Id = await createPricedShow(host1.token, v1, day2, '18:00:00');
    const show3Id = await createPricedShow(host2.token, v2, day1, '16:00:00');

    // Booking 1 on show1 (cust1, seat A1 -> paid CONFIRMED)
    const hold1 = await request(app)
      .post(`/api/shows/${show1Id}/holds`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ seatIds: [v1.seats[0]] })
      .expect(201);
    const bkg1 = await request(app)
      .post(`/api/shows/${show1Id}/bookings`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ holdId: hold1.body.holdId })
      .expect(201);
    const pay1 = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${cust1.token}`)
      .set('Idempotency-Key', 'rep_pay_1')
      .send({ bookingId: bkg1.body.bookingId })
      .expect(201);
    await request(app)
      .post(`/api/payments/${pay1.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    // Hold 2 on show1 (active HELD on seat A2) + expired hold on seat A3 + inactive seat A4 -> test occupancy accuracy!
    await request(app)
      .post(`/api/shows/${show1Id}/holds`)
      .set('Authorization', `Bearer ${cust2.token}`)
      .send({ seatIds: [v1.seats[1]] })
      .expect(201);

    const expiredHold = await request(app)
      .post(`/api/shows/${show1Id}/holds`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ seatIds: [v1.seats[2]] })
      .expect(201);
    await ShowInventory.updateOne(
      { showId: show1Id, seatId: v1.seats[2], holdId: expiredHold.body.holdId },
      { $set: { holdExpiresAt: new Date(Date.now() - 60000) } }
    );

    await request(app)
      .post(`/api/seats/${v1.seats[3]}/deactivate`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(204);

    // Booking 2 on show2 (cust2 -> PENDING_PAYMENT)
    const hold3 = await request(app)
      .post(`/api/shows/${show2Id}/holds`)
      .set('Authorization', `Bearer ${cust2.token}`)
      .send({ seatIds: [v1.seats[0], v1.seats[1]] })
      .expect(201);
    const bkg2 = await request(app)
      .post(`/api/shows/${show2Id}/bookings`)
      .set('Authorization', `Bearer ${cust2.token}`)
      .send({ holdId: hold3.body.holdId })
      .expect(201);

    // Booking 3 on show3 (host2, cust1 -> CANCELLED)
    const hold4 = await request(app)
      .post(`/api/shows/${show3Id}/holds`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ seatIds: [v2.seats[0]] })
      .expect(201);
    const bkg3 = await request(app)
      .post(`/api/shows/${show3Id}/bookings`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ holdId: hold4.body.holdId })
      .expect(201);
    await request(app)
      .put(`/api/bookings/${bkg3.body.bookingId}/cancel`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .send({ cancellationReason: 'Changed plans' })
      .expect(200);

    // ---- 1. RBAC & Validation checks ----
    await request(app).get('/api/host/bookings').expect(401);
    await request(app).get(`/api/host/shows/${show1Id}/occupancy`).expect(401);
    await request(app).get('/api/admin/bookings').expect(401);

    // Host endpoints block customer (and /bookings blocks admin per @PreAuthorize("hasRole('HOST')"))
    await request(app)
      .get('/api/host/bookings')
      .set('Authorization', `Bearer ${cust1.token}`)
      .expect(403);
    await request(app)
      .get('/api/host/bookings')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(403);
    await request(app)
      .get(`/api/host/shows/${show1Id}/occupancy`)
      .set('Authorization', `Bearer ${cust1.token}`)
      .expect(403);
    await request(app)
      .get(`/api/host/shows/${show1Id}/occupancy`)
      .set('Authorization', `Bearer ${host2.token}`)
      .expect(403);

    // Host cannot filter bookings for another host's theatreId or showId
    await request(app)
      .get(`/api/host/bookings?theatreId=${v2.tId}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(403);
    await request(app)
      .get(`/api/host/bookings?showId=${show3Id}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(403);

    // Admin endpoint blocks customer & host
    await request(app)
      .get('/api/admin/bookings')
      .set('Authorization', `Bearer ${cust1.token}`)
      .expect(403);
    await request(app)
      .get('/api/admin/bookings')
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(403);

    // Bad query params & not-found checks
    await request(app)
      .get('/api/host/bookings?fromDate=2026-12-20&toDate=2026-12-10')
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(400);
    await request(app)
      .get('/api/admin/bookings?fromDate=2026-12-20&toDate=2026-12-10')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(400);
    await request(app)
      .get('/api/host/shows/999999/occupancy')
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(404);
    await request(app)
      .get('/api/host/shows/abc/occupancy')
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(400);

    // ---- 2. GET /api/host/bookings assertions ----
    const host1All = await request(app)
      .get('/api/host/bookings')
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(200);
    expect(host1All.body.totalElements).toBe(2);
    // Ordered DESC by bookingTime/bookingId -> bkg2 then bkg1
    expect(host1All.body.content.map((b) => b.bookingId)).toEqual([
      bkg2.body.bookingId,
      bkg1.body.bookingId
    ]);
    expect(host1All.body.content[0]).toMatchObject({
      bookingId: bkg2.body.bookingId,
      bookingReference: bkg2.body.bookingReference,
      showId: show2Id,
      showDate: day2,
      showStartTime: '18:00:00',
      movieTitle: 'Report Chronicle',
      theatreId: v1.tId,
      theatreName: 'Host1 Grand',
      auditoriumId: v1.aId,
      auditoriumName: 'Host1 Grand Audi',
      customerFullName: 'Bob Booker',
      seatLabels: ['A1', 'A2'],
      totalAmount: 600,
      bookingStatus: 'PENDING_PAYMENT'
    });

    // Status & date range filter for host1
    const host1Filtered = await request(app)
      .get(`/api/host/bookings?theatreId=${v1.tId}&status=CONFIRMED&fromDate=${day1}&toDate=${day1}`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(200);
    expect(host1Filtered.body.totalElements).toBe(1);
    expect(host1Filtered.body.content[0].bookingId).toBe(bkg1.body.bookingId);

    // ---- 3. GET /api/host/shows/:showId/occupancy assertions (owner + admin) ----
    // 4 seats total: A1 booked (1), A2 active held (1), A3 expired hold -> available (1), A4 inactive (1)
    // eligibleCapacity = 1 + 1 + 1 = 3; occupancyPercentage = round((1/3)*100, 2) = 33.33
    const occHost = await request(app)
      .get(`/api/host/shows/${show1Id}/occupancy`)
      .set('Authorization', `Bearer ${host1.token}`)
      .expect(200);
    expect(occHost.body).toEqual({
      showId: show1Id,
      totalSeats: 4,
      eligibleCapacity: 3,
      bookedSeats: 1,
      heldSeats: 1,
      availableSeats: 1,
      inactiveSeats: 1,
      occupancyPercentage: 33.33
    });

    const occAdmin = await request(app)
      .get(`/api/host/shows/${show1Id}/occupancy`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(occAdmin.body).toEqual(occHost.body);

    // ---- 4. GET /api/admin/bookings assertions ----
    const adminAll = await request(app)
      .get('/api/admin/bookings?page=0&size=2')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminAll.body).toMatchObject({
      page: 0,
      size: 2,
      totalElements: 3,
      totalPages: 2
    });
    expect(adminAll.body.content.map((b) => b.bookingId)).toEqual([
      bkg3.body.bookingId,
      bkg2.body.bookingId
    ]);

    // Filter by bookingReference (case-insensitive)
    const adminByRef = await request(app)
      .get(`/api/admin/bookings?bookingReference=${bkg1.body.bookingReference.toLowerCase()}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminByRef.body.totalElements).toBe(1);
    expect(adminByRef.body.content[0]).toMatchObject({
      bookingId: bkg1.body.bookingId,
      bookingStatus: 'CONFIRMED',
      paymentStatus: 'SUCCEEDED'
    });

    // Filter by theatreId + userId + status
    const adminFiltered = await request(app)
      .get(`/api/admin/bookings?theatreId=${v2.tId}&userId=${cust1.userId}&status=CANCELLED`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminFiltered.body.totalElements).toBe(1);
    expect(adminFiltered.body.content[0].bookingId).toBe(bkg3.body.bookingId);
  });
});
