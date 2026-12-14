import crypto from 'node:crypto';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const backendRequire = createRequire(path.resolve(__dirname, '../../../backend/package.json'));
const mongoose = backendRequire('mongoose');
const bcrypt = backendRequire('bcryptjs');
const Redis = backendRequire('ioredis');

const E2E_MONGO_URI = 'mongodb://127.0.0.1:27017/cineswift_mern_admin_e2e';
const E2E_REDIS_URL = 'redis://127.0.0.1:6379/1';
const API_BASE_URL = 'http://localhost:8081';

function getCurrentIstDate() {
  return new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
}

function addDays(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function resolveCurrentWeekScheduleWindow() {
  const istToday = getCurrentIstDate();
  const [y, m, d] = istToday.split('-').map(Number);
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  if (dow === 4) {
    const fromDate = addDays(istToday, 1);
    return { fromDate, toDate: addDays(fromDate, 6), bookingStartDate: istToday, showDate: fromDate };
  }
  const daysSinceFriday = (dow - 5 + 7) % 7;
  const fromDate = addDays(istToday, -daysSinceFriday);
  return {
    fromDate,
    toDate: addDays(fromDate, 6),
    bookingStartDate: fromDate,
    showDate: addDays(istToday, 1),
  };
}

async function flushRedisBestEffort() {
  const redis = new Redis(E2E_REDIS_URL, {
    lazyConnect: true,
    maxRetriesPerRequest: 1,
    retryStrategy: () => null,
  });
  redis.on('error', () => {});
  try {
    await redis.connect();
    await redis.flushdb();
  } catch {
    // Redis optional: MongoDB fallback active
  } finally {
    redis.disconnect();
  }
}

async function apiJson(urlPath, { method = 'GET', token = null, body = null } = {}) {
  const headers = { Accept: 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== null) headers['Content-Type'] = 'application/json';

  const res = await fetch(`${API_BASE_URL}${urlPath}`, {
    method,
    headers,
    body: body !== null ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  const parsed = text ? JSON.parse(text) : null;
  if (!res.ok) {
    throw new Error(`${method} ${urlPath} failed (${res.status}): ${JSON.stringify(parsed)}`);
  }
  return parsed;
}

export async function resetAndSeedAdminE2E() {
  const suffix = crypto.randomBytes(3).toString('hex');
  const adminPassword = `AdmE2e_${crypto.randomBytes(6).toString('hex')}!9`;
  const userSecret = `UsrE2e_${crypto.randomBytes(6).toString('hex')}!5`;

  await flushRedisBestEffort();

  const conn = await mongoose.connect(E2E_MONGO_URI);
  try {
    await conn.connection.db.dropDatabase();

    await conn.connection.db.collection('counters').insertOne({ _id: 'users', seq: 1 });
    const adminEmail = `e2e_admin_${suffix}@example.com`;
    const passwordHash = await bcrypt.hash(adminPassword, 10);
    await conn.connection.db.collection('users').insertOne({
      userId: 1,
      userFullName: 'E2E Root Admin',
      userDob: '1988-03-15',
      userEmail: adminEmail,
      userPhoneNumber: '+919900001001',
      passwordHash,
      userRole: 'ADMIN',
      userAccountStatus: 'ACTIVE',
      authVersion: 0,
      createdAt: new Date(),
      updatedAt: new Date(),
    });

    const adminLogin = await apiJson('/api/auth/login', {
      method: 'POST',
      body: { email: adminEmail, password: adminPassword },
    });
    const adminToken = adminLogin.accessToken;

    // Seed Host + Customer for User Access Control & Booking/Payment Reports
    const hostEmail = `e2e_host_${suffix}@example.com`;
    const custEmail = `e2e_cust_${suffix}@example.com`;
    const hostUser = await apiJson('/api/users/register/host', {
      method: 'POST',
      body: {
        fullName: 'E2E Host Partner',
        dob: '1991-06-10',
        email: hostEmail,
        password: userSecret,
        phoneNumber: '+919876540001',
      },
    });
    const custUser = await apiJson('/api/users/register/customer', {
      method: 'POST',
      body: {
        fullName: 'E2E Managed Customer',
        dob: '1996-02-22',
        email: custEmail,
        password: userSecret,
        phoneNumber: '+919876540002',
      },
    });

    const hostLogin = await apiJson('/api/auth/login', {
      method: 'POST',
      body: { email: hostEmail, password: userSecret },
    });
    const custLogin = await apiJson('/api/auth/login', {
      method: 'POST',
      body: { email: custEmail, password: userSecret },
    });

    // Seed baseline movie + metadata + venue + show + bookings for Dashboard & Refund Retry
    const genre = await apiJson('/api/genres', {
      method: 'POST',
      token: adminToken,
      body: { genreName: 'Drama' },
    });
    const language = await apiJson('/api/languages', {
      method: 'POST',
      token: adminToken,
      body: { languageName: 'English' },
    });
    const certificate = await apiJson('/api/certificates', {
      method: 'POST',
      token: adminToken,
      body: { certificateSymbol: 'UA', certificateDescription: 'Parental Guidance 13+' },
    });
    const projection = await apiJson('/api/projections', {
      method: 'POST',
      token: adminToken,
      body: { projectionName: '2D' },
    });

    const baseMovie = await apiJson('/api/movies', {
      method: 'POST',
      token: adminToken,
      body: {
        movieTitle: `Baseline Cinema ${suffix}`,
        movieDescription: 'Baseline active release for admin dashboard reporting.',
        genreIds: [genre.genreId],
        posterUrls: [],
        trailerUrls: [],
      },
    });
    const release = await apiJson(`/api/movies/${baseMovie.movieId}/releases`, {
      method: 'POST',
      token: adminToken,
      body: {
        languageId: language.languageId,
        certificateId: certificate.certificateId,
        movieDuration: 120,
        releaseDate: getCurrentIstDate(),
      },
    });
    await apiJson(`/api/movies/${baseMovie.movieId}/projections`, {
      method: 'POST',
      token: adminToken,
      body: { projectionId: projection.projectionId },
    });

    const theatre = await apiJson('/api/theatres', {
      method: 'POST',
      token: hostLogin.accessToken,
      body: {
        theatreName: 'E2E Flagship Theatre',
        theatreLatitude: 26.2183,
        theatreLongitude: 78.1828,
        state: 'Madhya Pradesh',
        addressLine: '101 Mall Road',
        locality: 'City Centre',
        pincode: '474001',
        city: 'Gwalior',
      },
    });
    const auditorium = await apiJson(`/api/theatres/${theatre.theatreId}/auditoriums`, {
      method: 'POST',
      token: hostLogin.accessToken,
      body: { auditoriumName: 'Screen 1', rows: 2, columns: 4 },
    });
    const section = await apiJson(`/api/auditoriums/${auditorium.auditoriumId}/sections`, {
      method: 'POST',
      token: hostLogin.accessToken,
      body: { sectionName: 'EXECUTIVE' },
    });
    const seatIds = [];
    for (let pos = 1; pos <= 4; pos += 1) {
      const s = await apiJson(`/api/sections/${section.sectionId}/seats`, {
        method: 'POST',
        token: hostLogin.accessToken,
        body: { rowName: 'A', seatPosition: pos, gridRow: 0, gridCol: pos - 1 },
      });
      seatIds.push(s.seatId);
    }

    const windowDates = resolveCurrentWeekScheduleWindow();
    const schedule = await apiJson('/api/schedules', {
      method: 'POST',
      token: hostLogin.accessToken,
      body: {
        theatreId: theatre.theatreId,
        fromDate: windowDates.fromDate,
        toDate: windowDates.toDate,
        bookingStartDate: windowDates.bookingStartDate,
      },
    });
    await apiJson(`/api/schedules/${schedule.scheduleId}/movie-releases`, {
      method: 'POST',
      token: hostLogin.accessToken,
      body: { movieId: baseMovie.movieId, movieReleaseId: release.movieReleaseId },
    });
    await apiJson(`/api/schedules/${schedule.scheduleId}/publish`, {
      method: 'POST',
      token: hostLogin.accessToken,
    });
    const show = await apiJson(`/api/schedules/${schedule.scheduleId}/shows`, {
      method: 'POST',
      token: hostLogin.accessToken,
      body: {
        movieId: baseMovie.movieId,
        movieReleaseId: release.movieReleaseId,
        auditoriumId: auditorium.auditoriumId,
        projectionId: projection.projectionId,
        showDate: windowDates.showDate,
        showStartTime: '20:00:00',
      },
    });
    await apiJson(`/api/shows/${show.showId}/pricing`, {
      method: 'PUT',
      token: hostLogin.accessToken,
      body: { sections: [{ sectionId: section.sectionId, price: 300 }] },
    });

    // Customer Booking #1 -> Confirmed + Payment SUCCEEDED
    const hold1 = await apiJson(`/api/shows/${show.showId}/holds`, {
      method: 'POST',
      token: custLogin.accessToken,
      body: { seatIds: [seatIds[0]] },
    });
    const booking1 = await apiJson(`/api/shows/${show.showId}/bookings`, {
      method: 'POST',
      token: custLogin.accessToken,
      body: { holdId: hold1.holdId },
    });
    const payment1 = await apiJson('/api/payments', {
      method: 'POST',
      token: custLogin.accessToken,
      body: { bookingId: booking1.bookingId, idempotencyKey: crypto.randomUUID() },
    });
    await apiJson(`/api/payments/${payment1.paymentId}/simulate`, {
      method: 'POST',
      token: custLogin.accessToken,
      body: { outcome: 'SUCCESS' },
    });

    // Customer Booking #2 -> Cancelled with simulated FAILED refund so Admin Manual Refund Retry recovers it
    const hold2 = await apiJson(`/api/shows/${show.showId}/holds`, {
      method: 'POST',
      token: custLogin.accessToken,
      body: { seatIds: [seatIds[1]] },
    });
    const booking2 = await apiJson(`/api/shows/${show.showId}/bookings`, {
      method: 'POST',
      token: custLogin.accessToken,
      body: { holdId: hold2.holdId },
    });
    const payment2 = await apiJson('/api/payments', {
      method: 'POST',
      token: custLogin.accessToken,
      body: { bookingId: booking2.bookingId, idempotencyKey: crypto.randomUUID() },
    });
    await apiJson(`/api/payments/${payment2.paymentId}/simulate`, {
      method: 'POST',
      token: custLogin.accessToken,
      body: { outcome: 'SUCCESS' },
    });
    await apiJson(`/api/bookings/${booking2.bookingId}/cancel`, {
      method: 'PUT',
      token: custLogin.accessToken,
      body: { cancellationReason: 'E2E refund failure recovery test' },
    });

    // Simulate exhausted auto-refund failure on payment2 in isolated E2E DB for admin manual retry testing
    await conn.connection.db.collection('payments').updateOne(
      { paymentId: payment2.paymentId },
      {
        $set: {
          refundStatus: 'FAILED',
          automaticRefundAttempts: 3,
          manualRefundAttempts: 0,
          lastRefundFailureReason: 'SIMULATED_GATEWAY_TIMEOUT',
        },
      }
    );

    return {
      suffix,
      adminEmail,
      adminPassword,
      managedCustomerId: custUser.userId,
      managedCustomerEmail: custEmail,
      hostUserId: hostUser.userId,
      confirmedBookingRef: booking1.bookingReference,
      failedRefundPaymentId: payment2.paymentId,
    };
  } finally {
    await conn.disconnect();
  }
}

export async function cleanupAdminE2E() {
  await flushRedisBestEffort();
  const conn = await mongoose.connect(E2E_MONGO_URI);
  try {
    await conn.connection.db.dropDatabase();
  } finally {
    await conn.disconnect();
  }
}
