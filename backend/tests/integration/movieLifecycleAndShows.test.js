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
import { MoviePoster } from '../../src/modules/movies/moviePoster.model.js';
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

const ONE_BY_ONE_PNG_BUFFER = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=',
  'base64'
);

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

function createFakeCloudinarySpy() {
  let enabled = true;
  const deletedPublicIds = [];
  return {
    setEnabled(val) {
      enabled = Boolean(val);
    },
    get deletedPublicIds() {
      return deletedPublicIds;
    },
    isEnabled() {
      return enabled;
    },
    async uploadImage(_buffer, _mimeType, publicId) {
      const pid = publicId || `movies/test/${crypto.randomUUID()}`;
      return {
        publicId: pid,
        assetId: `asset_${crypto.randomBytes(4).toString('hex')}`,
        deliveryUrl: `https://res.cloudinary.com/cineswift-media/image/upload/v1/${pid}.png`
      };
    },
    async deleteImage(publicId) {
      deletedPublicIds.push(publicId);
    }
  };
}

describe('Phase 2c / Phase 6 Remaining Movies API Slice', () => {
  let app;
  let redis;
  let config;
  let fakeCloudinary;

  beforeAll(async () => {
    config = parseEnv({
      ...process.env,
      POSTER_ALLOWED_HOSTS: 'images.cineswift.com',
      CLOUDINARY_CLOUD_NAME: 'cineswift-media',
      YOUTUBE_API_KEY: ''
    });
    await connectMongo(config.mongoUri);
    redis = createRedisClient(config.redisUrl);
    fakeCloudinary = createFakeCloudinarySpy();
    app = createApp({ config, redis, cloudinaryClient: fakeCloudinary });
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
      MoviePoster.deleteMany({}),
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
    fakeCloudinary.setEnabled(true);
    fakeCloudinary.deletedPublicIds.length = 0;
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
    const password = `MovPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Movie Admin',
        userDob: '1989-01-01',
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
          fullName: `Movie ${role}`,
          dob: '1993-06-15',
          email,
          password,
          phoneNumber: null
        })
        .expect(201);
    }

    const loginRes = await request(app).post('/api/auth/login').send({ email, password }).expect(200);
    return { token: loginRes.body.accessToken };
  }

  async function createBaseMetadata(adminToken) {
    const [genreRes, langRes, certRes, projRes] = await Promise.all([
      request(app)
        .post('/api/genres')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ genreName: 'ActionTest' })
        .expect(201),
      request(app)
        .post('/api/languages')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ languageName: 'HindiTest' })
        .expect(201),
      request(app)
        .post('/api/certificates')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ certificateSymbol: 'UA', certificateDescription: 'Parental Guidance' })
        .expect(201),
      request(app)
        .post('/api/projections')
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ projectionName: 'IMAX 2D' })
        .expect(201)
    ]);

    return {
      genreId: genreRes.body.genreId,
      languageId: langRes.body.languageId,
      certificateId: certRes.body.certificateId,
      projectionId: projRes.body.projectionId
    };
  }

  it('enforces RBAC, dependency guards, Cloudinary cleanup on DELETE, and cascade on deactivate/reactivate', async () => {
    const admin = await seedUser({ role: 'ADMIN' });
    const host = await seedUser({ role: 'HOST' });
    const customer = await seedUser({ role: 'CUSTOMER' });
    const meta = await createBaseMetadata(admin.token);

    const movieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        movieTitle: 'Lifecycle Feature',
        movieDescription: 'Test description',
        genreIds: [meta.genreId]
      })
      .expect(201);
    const movieId = movieRes.body.movieId;

    await request(app)
      .post(`/api/movies/${movieId}/projections`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionId: meta.projectionId })
      .expect(201);

    const relRes = await request(app)
      .post(`/api/movies/${movieId}/releases`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        languageId: meta.languageId,
        certificateId: meta.certificateId,
        movieDuration: 125,
        releaseDate: getCurrentIstDate()
      })
      .expect(201);
    const releaseId = relRes.body.movieReleaseId;

    // 401/403/400/404 checks
    await request(app).delete(`/api/movies/${movieId}`).expect(401);
    await request(app).post(`/api/movies/${movieId}/deactivate`).expect(401);
    await request(app).post(`/api/movies/${movieId}/reactivate`).expect(401);

    for (const token of [customer.token, host.token]) {
      await request(app)
        .delete(`/api/movies/${movieId}`)
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
      await request(app)
        .post(`/api/movies/${movieId}/deactivate`)
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
      await request(app)
        .post(`/api/movies/${movieId}/reactivate`)
        .set('Authorization', `Bearer ${token}`)
        .expect(403);
    }

    await request(app)
      .delete('/api/movies/abc')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(400);
    await request(app)
      .delete('/api/movies/99999')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(404);
    await request(app)
      .post('/api/movies/99999/deactivate')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(404);
    await request(app)
      .post('/api/movies/99999/reactivate')
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(404);

    // Setup theatre -> auditorium -> section -> seat -> schedule -> show
    const theatreRes = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreName: 'Guard Plex',
        theatreLatitude: 19.076,
        theatreLongitude: 72.8777,
        state: 'Maharashtra',
        addressLine: '10 Guard Rd',
        locality: 'BKC',
        pincode: '400051',
        city: 'Mumbai'
      })
      .expect(201);
    const theatreId = theatreRes.body.theatreId;

    const audRes = await request(app)
      .post(`/api/theatres/${theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ auditoriumName: 'Audi Guard', rows: 4, columns: 4 })
      .expect(201);
    const auditoriumId = audRes.body.auditoriumId;

    const secRes = await request(app)
      .post(`/api/auditoriums/${auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sectionName: 'GOLD' })
      .expect(201);
    const sectionId = secRes.body.sectionId;

    const seatRes = await request(app)
      .post(`/api/sections/${sectionId}/seats`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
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
      .send({ movieId, movieReleaseId: releaseId })
      .expect(201);
    await request(app)
      .post(`/api/schedules/${scheduleId}/publish`)
      .set('Authorization', `Bearer ${host.token}`)
      .expect(200);

    const showRes = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId,
        movieId,
        movieReleaseId: releaseId,
        auditoriumId,
        projectionId: meta.projectionId,
        showDate: addDays(friday, 1),
        showStartTime: '14:00:00'
      })
      .expect(201);
    const showId = showRes.body.showId;

    await request(app)
      .put(`/api/shows/${showId}/pricing`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sections: [{ sectionId, price: 300 }] })
      .expect(200);

    // Book seat & simulate payment SUCCESS -> active SCHEDULED show & CONFIRMED booking block deactivate
    const holdRes = await request(app)
      .post(`/api/shows/${showId}/holds`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ seatIds: [seatRes.body.seatId] })
      .expect(201);
    const bkgRes = await request(app)
      .post(`/api/shows/${showId}/bookings`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ holdId: holdRes.body.holdId })
      .expect(201);
    const payRes = await request(app)
      .post('/api/payments')
      .set('Authorization', `Bearer ${customer.token}`)
      .set('Idempotency-Key', 'mov_guard_pay_1')
      .send({ bookingId: bkgRes.body.bookingId })
      .expect(201);
    await request(app)
      .post(`/api/payments/${payRes.body.paymentId}/simulate`)
      .set('Authorization', `Bearer ${customer.token}`)
      .send({ outcome: 'SUCCESS' })
      .expect(200);

    // DELETE blocked when releases/shows exist
    await request(app)
      .delete(`/api/movies/${movieId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(409);

    // Deactivate blocked while SCHEDULED show exists
    const deactBlockShow = await request(app)
      .post(`/api/movies/${movieId}/deactivate`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(409);
    expect(deactBlockShow.body.message).toMatch(/scheduled shows exist/i);

    // Simulate COMPLETED show while booking remains CONFIRMED -> still blocked by active booking guard
    await Show.updateOne({ showId }, { $set: { showStatus: 'COMPLETED' } });
    const deactBlockBooking = await request(app)
      .post(`/api/movies/${movieId}/deactivate`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(409);
    expect(deactBlockBooking.body.message).toMatch(/active bookings exist/i);

    // Cancel booking -> deactivate succeeds (204) and cascades INACTIVE to releases
    await Booking.updateOne(
      { bookingId: bkgRes.body.bookingId },
      { $set: { bookingStatus: 'CANCELLED', cancellationReason: 'Test' } }
    );
    await request(app)
      .post(`/api/movies/${movieId}/deactivate`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(204);

    // Idempotent second deactivate returns 204
    await request(app)
      .post(`/api/movies/${movieId}/deactivate`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(204);

    const releaseAfterDeact = await request(app)
      .get(`/api/movies/${movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(releaseAfterDeact.body.releaseStatus).toBe('INACTIVE');

    // Public cannot see INACTIVE movie
    await request(app).get(`/api/movies/${movieId}`).expect(404);
    await request(app).get(`/api/movies/${movieId}/shows`).expect(404);

    // Reactivate restores ACTIVE movie without auto-reactivating release
    const reactRes = await request(app)
      .post(`/api/movies/${movieId}/reactivate`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(reactRes.body.movieStatus).toBe('ACTIVE');

    const releaseAfterReact = await request(app)
      .get(`/api/movies/${movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(releaseAfterReact.body.releaseStatus).toBe('INACTIVE');

    // Test DELETE with fresh movie containing poster + projection, 503 when Cloudinary disabled, then 204 cleanup
    const delMovieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ movieTitle: 'Deletable Film', genreIds: [meta.genreId] })
      .expect(201);
    const delMovieId = delMovieRes.body.movieId;

    await request(app)
      .post(`/api/movies/${delMovieId}/projections`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionId: meta.projectionId })
      .expect(201);

    await request(app)
      .post(`/api/movies/${delMovieId}/posters`)
      .set('Authorization', `Bearer ${admin.token}`)
      .attach('file', ONE_BY_ONE_PNG_BUFFER, { filename: 'p.png', contentType: 'image/png' })
      .expect(201);

    const posterDocsBefore = await MoviePoster.find({ movieId: delMovieId }).lean();
    expect(posterDocsBefore).toHaveLength(1);

    // Disabled Cloudinary returns 503 and preserves movie
    fakeCloudinary.setEnabled(false);
    await request(app)
      .delete(`/api/movies/${delMovieId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(503);

    fakeCloudinary.setEnabled(true);
    await request(app)
      .delete(`/api/movies/${delMovieId}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(204);

    expect(await Movie.findOne({ movieId: delMovieId })).toBeNull();
    expect(await MovieProjection.countDocuments({ movieId: delMovieId })).toBe(0);
    expect(await MoviePoster.countDocuments({ movieId: delMovieId })).toBe(0);
    expect(fakeCloudinary.deletedPublicIds).toEqual([posterDocsBefore[0].cloudinaryPublicId]);
  });

  it('GET /api/movies/:movieId/shows groups by theatre, filters city/date/active state, sorts & paginates', async () => {
    const admin = await seedUser({ role: 'ADMIN' });
    const host = await seedUser({ role: 'HOST' });
    const meta = await createBaseMetadata(admin.token);
    const proj2Res = await request(app)
      .post('/api/projections')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionName: '4DX' })
      .expect(201);

    const movieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ movieTitle: 'Grouped Shows Film', genreIds: [meta.genreId] })
      .expect(201);
    const movieId = movieRes.body.movieId;

    await request(app)
      .post(`/api/movies/${movieId}/projections`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionId: meta.projectionId })
      .expect(201);
    await request(app)
      .post(`/api/movies/${movieId}/projections`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ projectionId: proj2Res.body.projectionId })
      .expect(201);

    const relRes = await request(app)
      .post(`/api/movies/${movieId}/releases`)
      .set('Authorization', `Bearer ${admin.token}`)
      .send({
        languageId: meta.languageId,
        certificateId: meta.certificateId,
        movieDuration: 110,
        releaseDate: getCurrentIstDate()
      })
      .expect(201);
    const releaseId = relRes.body.movieReleaseId;

    const friday = getFutureFriday(1);
    const targetDate = addDays(friday, 1);
    const otherDate = addDays(friday, 2);

    async function createVenueWithShow({ name, city, startTimes, cancelSecond = false, deactivateVenue = false }) {
      const tRes = await request(app)
        .post('/api/theatres')
        .set('Authorization', `Bearer ${host.token}`)
        .send({
          theatreName: name,
          theatreLatitude: 19.076,
          theatreLongitude: 72.8777,
          state: 'Maharashtra',
          addressLine: `${name} Street`,
          locality: 'Center',
          pincode: '400051',
          city
        })
        .expect(201);
      const tId = tRes.body.theatreId;

      const aRes = await request(app)
        .post(`/api/theatres/${tId}/auditoriums`)
        .set('Authorization', `Bearer ${host.token}`)
        .send({ auditoriumName: `${name} Audi`, rows: 4, columns: 4 })
        .expect(201);
      const aId = aRes.body.auditoriumId;

      const sRes = await request(app)
        .post(`/api/auditoriums/${aId}/sections`)
        .set('Authorization', `Bearer ${host.token}`)
        .send({ sectionName: 'STD' })
        .expect(201);
      await request(app)
        .post(`/api/sections/${sRes.body.sectionId}/seats`)
        .set('Authorization', `Bearer ${host.token}`)
        .send({ rowName: 'A', seatPosition: 1, gridRow: 1, gridCol: 1 })
        .expect(201);

      const schRes = await request(app)
        .post('/api/schedules')
        .set('Authorization', `Bearer ${host.token}`)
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
        .set('Authorization', `Bearer ${host.token}`)
        .send({ movieId, movieReleaseId: releaseId })
        .expect(201);
      await request(app)
        .post(`/api/schedules/${schId}/publish`)
        .set('Authorization', `Bearer ${host.token}`)
        .expect(200);

      const createdShows = [];
      for (const item of startTimes) {
        const shRes = await request(app)
          .post('/api/shows')
          .set('Authorization', `Bearer ${host.token}`)
          .send({
            scheduleId: schId,
            movieId,
            movieReleaseId: releaseId,
            auditoriumId: aId,
            projectionId: item.projectionId || meta.projectionId,
            showDate: item.date || targetDate,
            showStartTime: item.time
          })
          .expect(201);
        createdShows.push(shRes.body);
      }

      if (cancelSecond && createdShows[1]) {
        await request(app)
          .post(`/api/shows/${createdShows[1].showId}/cancel`)
          .set('Authorization', `Bearer ${host.token}`)
          .send({ cancellationReason: 'Cancelled test' })
          .expect(200);
      }
      if (deactivateVenue) {
        await Show.updateMany({ scheduleId: schId }, { $set: { showStatus: 'CANCELLED' } });
        await Theatre.updateOne({ theatreId: tId }, { $set: { theatreStatus: 'INACTIVE' } });
      }
      return { tId, aId, createdShows };
    }

    const t1 = await createVenueWithShow({
      name: 'Mumbai One',
      city: 'Mumbai',
      startTimes: [
        { time: '19:00:00', projectionId: proj2Res.body.projectionId },
        { time: '14:00:00', projectionId: meta.projectionId },
        { time: '16:00:00', date: otherDate }
      ]
    });
    const t2 = await createVenueWithShow({
      name: 'Mumbai Two',
      city: 'Mumbai',
      startTimes: [
        { time: '12:00:00' },
        { time: '15:00:00' }
      ],
      cancelSecond: true
    });
    const t3 = await createVenueWithShow({
      name: 'Delhi One',
      city: 'Delhi',
      startTimes: [{ time: '18:00:00' }]
    });
    const t4 = await createVenueWithShow({
      name: 'Mumbai Inactive',
      city: 'Mumbai',
      startTimes: [{ time: '20:00:00' }],
      deactivateVenue: true
    });

    // Validation & auth checks on GET /api/movies/:movieId/shows
    await request(app)
      .get(`/api/movies/${movieId}/shows`)
      .set('Authorization', 'Bearer invalid.jwt')
      .expect(401);
    await request(app)
      .get(`/api/movies/${movieId}/shows?page=-1`)
      .expect(400);
    await request(app)
      .get(`/api/movies/${movieId}/shows?date=bad-date`)
      .expect(400);

    // Public filtered by city=mumbai & showDate=targetDate, page=0, size=10
    const mumbaiRes = await request(app)
      .get(`/api/movies/${movieId}/shows?city=mumbai&showDate=${targetDate}`)
      .expect(200);
    expect(mumbaiRes.body.totalElements).toBe(2);
    expect(mumbaiRes.body.content).toHaveLength(2);
    expect(mumbaiRes.body.content[0]).toMatchObject({
      theatreId: t1.tId,
      theatreName: 'Mumbai One',
      city: 'Mumbai',
      locality: 'Center',
      addressLine: 'Mumbai One Street'
    });
    // Sorted chronologically 14:00 then 19:00
    expect(mumbaiRes.body.content[0].shows.map((s) => s.showStartTime)).toEqual([
      '14:00:00',
      '19:00:00'
    ]);
    expect(mumbaiRes.body.content[0].shows[0]).toMatchObject({
      auditoriumId: t1.aId,
      auditoriumName: 'Mumbai One Audi',
      projectionId: meta.projectionId,
      projectionFormat: 'IMAX 2D',
      showDate: targetDate,
      showStatus: 'SCHEDULED'
    });
    expect(mumbaiRes.body.content[1].theatreId).toBe(t2.tId);
    expect(mumbaiRes.body.content[1].shows).toHaveLength(1); // cancelled show omitted for public

    // date overrides showDate & pagination size=1 across all cities
    const page1Res = await request(app)
      .get(`/api/movies/${movieId}/shows?date=${targetDate}&showDate=${otherDate}&page=1&size=1`)
      .expect(200);
    expect(page1Res.body).toMatchObject({
      page: 1,
      size: 1,
      totalElements: 3,
      totalPages: 3
    });
    expect(page1Res.body.content[0].theatreId).toBe(t2.tId);

    // Admin sees even cancelled shows and inactive theatre shows on targetDate
    const adminRes = await request(app)
      .get(`/api/movies/${movieId}/shows?city=Mumbai&date=${targetDate}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminRes.body.totalElements).toBe(3); // t1, t2, t4
    expect(adminRes.body.content.find((g) => g.theatreId === t2.tId).shows).toHaveLength(2);
    expect(adminRes.body.content.find((g) => g.theatreId === t4.tId).shows).toHaveLength(1);

    // Other date returns Mumbai One's 16:00 show only; Delhi filtered properly
    const delhiRes = await request(app)
      .get(`/api/movies/${movieId}/shows?city=Delhi&date=${targetDate}`)
      .expect(200);
    expect(delhiRes.body.totalElements).toBe(1);
    expect(delhiRes.body.content[0].theatreId).toBe(t3.tId);
  });
});
