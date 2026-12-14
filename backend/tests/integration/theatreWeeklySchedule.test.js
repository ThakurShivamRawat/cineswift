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

function getCurrentIstDate() {
  return new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
}

function getCurrentWeekFridayIst() {
  const today = getCurrentIstDate();
  const [y, m, d] = today.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  const daysSinceFriday = (dow - 5 + 7) % 7;
  return addDays(today, -daysSinceFriday);
}

function getFutureFriday(weeksAhead = 1) {
  const istToday = getCurrentIstDate();
  const [y, m, d] = istToday.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  const deltaToNextFri = ((5 - dow + 7) % 7) || 7;
  return addDays(istToday, deltaToNextFri + (weeksAhead - 1) * 7);
}

describe('Phase 3/4 Theatre Weekly Schedule API (GET /api/theatres/:theatreId/schedule)', () => {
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
      ShowInventory.deleteMany({})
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
    const password = `WkPass!${crypto.randomBytes(4).toString('hex')}`;
    if (role === 'ADMIN') {
      const userId = await getNextSequence('users');
      const passwordHash = await bcrypt.hash(password, 10);
      await User.create({
        userId,
        userFullName: 'Week Admin',
        userDob: '1988-01-01',
        userEmail: email,
        passwordHash,
        userPhoneNumber: null,
        userRole: 'ADMIN',
        userAccountStatus: 'ACTIVE',
        authVersion: 0
      });
    } else {
      await request(app)
        .post('/api/users/register/host')
        .send({
          fullName: 'Week Host',
          dob: '1993-03-10',
          email,
          password,
          phoneNumber: null
        })
        .expect(201);
    }

    const loginRes = await request(app).post('/api/auth/login').send({ email, password }).expect(200);
    return { token: loginRes.body.accessToken };
  }

  it('returns 7-day weekly schedule for public & admin with visibility rules, sorting, and empty-week fallback', async () => {
    const admin = await seedUser({ role: 'ADMIN' });
    const host = await seedUser({ role: 'HOST' });

    const [genreRes, langRes, certRes, projRes] = await Promise.all([
      request(app)
        .post('/api/genres')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ genreName: 'SciFiWeek' })
        .expect(201),
      request(app)
        .post('/api/languages')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ languageName: 'EnglishWeek' })
        .expect(201),
      request(app)
        .post('/api/certificates')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ certificateSymbol: 'UA', certificateDescription: 'Parental Guidance' })
        .expect(201),
      request(app)
        .post('/api/projections')
        .set('Authorization', `Bearer ${admin.token}`)
        .send({ projectionName: 'IMAX Laser' })
        .expect(201)
    ]);

    const movieRes = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${admin.token}`)
      .send({ movieTitle: 'Weekly Feature', genreIds: [genreRes.body.genreId] })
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

    const theatreRes = await request(app)
      .post('/api/theatres')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreName: 'Weekly Cineplex',
        theatreLatitude: 19.076,
        theatreLongitude: 72.8777,
        state: 'Maharashtra',
        addressLine: '500 Cinema Blvd',
        locality: 'BKC',
        pincode: '400051',
        city: 'Mumbai'
      })
      .expect(201);
    const theatreId = theatreRes.body.theatreId;

    const audRes = await request(app)
      .post(`/api/theatres/${theatreId}/auditoriums`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ auditoriumName: 'Audi Alpha', rows: 4, columns: 4 })
      .expect(201);
    const auditoriumId = audRes.body.auditoriumId;

    const secRes = await request(app)
      .post(`/api/auditoriums/${auditoriumId}/sections`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ sectionName: 'GOLD' })
      .expect(201);
    await request(app)
      .post(`/api/sections/${secRes.body.sectionId}/seats`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: 0 })
      .expect(201);

    // Week 1 (next Friday) -> publish & add shows (scheduled + cancelled)
    const fri1 = getFutureFriday(1);
    const thurs1 = addDays(fri1, 6);
    const sched1 = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreId,
        fromDate: fri1,
        toDate: thurs1,
        bookingStartDate: getCurrentIstDate()
      })
      .expect(201);
    await request(app)
      .post(`/api/schedules/${sched1.body.scheduleId}/movie-releases`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ movieId, movieReleaseId: releaseId })
      .expect(201);
    await request(app)
      .post(`/api/schedules/${sched1.body.scheduleId}/publish`)
      .set('Authorization', `Bearer ${host.token}`)
      .expect(200);

    // Create evening show first, then morning show on Saturday to confirm sorting
    const sat1 = addDays(fri1, 1);
    await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId: sched1.body.scheduleId,
        movieId,
        movieReleaseId: releaseId,
        auditoriumId,
        projectionId: projRes.body.projectionId,
        showDate: sat1,
        showStartTime: '19:00:00'
      })
      .expect(201);

    const morningShow = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId: sched1.body.scheduleId,
        movieId,
        movieReleaseId: releaseId,
        auditoriumId,
        projectionId: projRes.body.projectionId,
        showDate: sat1,
        showStartTime: '10:30:00'
      })
      .expect(201);

    const cancelledShow = await request(app)
      .post('/api/shows')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        scheduleId: sched1.body.scheduleId,
        movieId,
        movieReleaseId: releaseId,
        auditoriumId,
        projectionId: projRes.body.projectionId,
        showDate: sat1,
        showStartTime: '15:00:00'
      })
      .expect(201);
    await request(app)
      .post(`/api/shows/${cancelledShow.body.showId}/cancel`)
      .set('Authorization', `Bearer ${host.token}`)
      .send({ cancellationReason: 'Tech check' })
      .expect(200);

    // Week 2 (DRAFT schedule) -> hidden from public, visible to admin
    const fri2 = getFutureFriday(2);
    const sched2 = await request(app)
      .post('/api/schedules')
      .set('Authorization', `Bearer ${host.token}`)
      .send({
        theatreId,
        fromDate: fri2,
        toDate: addDays(fri2, 6),
        bookingStartDate: addDays(fri2, -2)
      })
      .expect(201);

    // Validation & Auth error checks
    await request(app)
      .get(`/api/theatres/${theatreId}/schedule`)
      .set('Authorization', 'Bearer bad.jwt')
      .expect(401);
    await request(app).get('/api/theatres/abc/schedule').expect(400);
    await request(app).get('/api/theatres/999999/schedule').expect(404);
    await request(app)
      .get(`/api/theatres/${theatreId}/schedule?weekStartDate=${sat1}`)
      .expect(400);
    await request(app)
      .get(`/api/theatres/${theatreId}/schedule?weekStartDate=${fri1}&date=${fri2}`)
      .expect(400);

    // Public Week 1 response via `weekStartDate`
    const pubWeek1 = await request(app)
      .get(`/api/theatres/${theatreId}/schedule?weekStartDate=${fri1}`)
      .expect(200);
    expect(pubWeek1.body).toMatchObject({
      theatreId,
      theatreName: 'Weekly Cineplex',
      scheduleId: sched1.body.scheduleId,
      fromDate: fri1,
      toDate: thurs1,
      scheduleStatus: 'ACTIVE'
    });
    expect(pubWeek1.body.days).toHaveLength(7);
    expect(pubWeek1.body.days.map((d) => d.dayOfWeek)).toEqual([
      'FRIDAY',
      'SATURDAY',
      'SUNDAY',
      'MONDAY',
      'TUESDAY',
      'WEDNESDAY',
      'THURSDAY'
    ]);
    expect(pubWeek1.body.days[0].shows).toEqual([]);
    expect(pubWeek1.body.days[1].date).toBe(sat1);
    expect(pubWeek1.body.days[1].shows).toHaveLength(2); // cancelled omitted for public
    expect(pubWeek1.body.days[1].shows.map((s) => s.showStartTime)).toEqual([
      '10:30:00',
      '19:00:00'
    ]);
    expect(pubWeek1.body.days[1].shows[0]).toEqual({
      showId: morningShow.body.showId,
      movieId,
      movieTitle: 'Weekly Feature',
      movieReleaseId: releaseId,
      auditoriumId,
      auditoriumName: 'Audi Alpha',
      projectionId: projRes.body.projectionId,
      projectionFormat: 'IMAX LASER',
      showDate: sat1,
      showStartTime: '10:30:00',
      showStatus: 'SCHEDULED'
    });

    // Admin sees cancelled show too via `date` alias
    const adminWeek1 = await request(app)
      .get(`/api/theatres/${theatreId}/schedule?date=${fri1}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminWeek1.body.days[1].shows).toHaveLength(3);
    expect(adminWeek1.body.days[1].shows[1].showStatus).toBe('CANCELLED');

    // Week 2 DRAFT: public gets null scheduleId & 7 empty days; admin sees DRAFT schedule
    const pubWeek2 = await request(app)
      .get(`/api/theatres/${theatreId}/schedule?weekStartDate=${fri2}`)
      .expect(200);
    expect(pubWeek2.body).toMatchObject({
      theatreId,
      theatreName: 'Weekly Cineplex',
      scheduleId: null,
      fromDate: fri2,
      toDate: addDays(fri2, 6),
      scheduleStatus: null
    });
    expect(pubWeek2.body.days).toHaveLength(7);

    const adminWeek2 = await request(app)
      .get(`/api/theatres/${theatreId}/schedule?weekStartDate=${fri2}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
    expect(adminWeek2.body.scheduleId).toBe(sched2.body.scheduleId);
    expect(adminWeek2.body.scheduleStatus).toBe('DRAFT');

    // Default omitted weekStartDate uses current IST Friday
    const defaultWeekRes = await request(app)
      .get(`/api/theatres/${theatreId}/schedule`)
      .expect(200);
    expect(defaultWeekRes.body.fromDate).toBe(getCurrentWeekFridayIst());
    expect(defaultWeekRes.body.days).toHaveLength(7);

    // Inactive theatre -> 404 for public, 200 for ADMIN
    await Theatre.updateOne({ theatreId }, { $set: { theatreStatus: 'INACTIVE' } });
    await request(app).get(`/api/theatres/${theatreId}/schedule?weekStartDate=${fri1}`).expect(404);
    await request(app)
      .get(`/api/theatres/${theatreId}/schedule?weekStartDate=${fri1}`)
      .set('Authorization', `Bearer ${admin.token}`)
      .expect(200);
  });
});
