import crypto from 'node:crypto';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const backendRequire = createRequire(path.resolve(__dirname, '../../../backend/package.json'));
const mongoose = backendRequire('mongoose');
const bcrypt = backendRequire('bcryptjs');
const Redis = backendRequire('ioredis');

const E2E_MONGO_URI = 'mongodb://127.0.0.1:27017/cineswift_mern_customer_e2e';
const E2E_REDIS_URL = 'redis://127.0.0.1:6379/1';
const API_BASE_URL = 'http://localhost:8081';

// Minimal valid 1x1 transparent PNG bytes for fake Cloudinary poster upload
const TINY_PNG_BYTES = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64'
);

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
  const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay(); // 0=Sun..6=Sat, 5=Fri, 4=Thu

  // If today is Thursday, tomorrow (showDate) falls on next Friday, so open next week's schedule starting today
  if (dow === 4) {
    const fromDate = addDays(istToday, 1);
    return {
      fromDate,
      toDate: addDays(fromDate, 6),
      bookingStartDate: istToday,
      showDate: fromDate,
    };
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
    // Redis optional: backend operates with MongoDB fallback when Redis is stopped
  } finally {
    redis.disconnect();
  }
}

export async function resetAndSeedCustomerE2E() {
  const suffix = crypto.randomBytes(3).toString('hex');
  const ephemeralSecret = `E2ePass_${crypto.randomBytes(8).toString('hex')}!9`;

  await flushRedisBestEffort();

  const conn = await mongoose.connect(E2E_MONGO_URI);
  try {
    await conn.connection.db.dropDatabase();

    // Reserve userId = 1 via counters collection and insert temporary E2E ADMIN user
    const countersColl = conn.connection.db.collection('counters');
    await countersColl.insertOne({ _id: 'users', seq: 1 });

    const adminEmail = `e2e_admin_${suffix}@example.com`;
    const passwordHash = await bcrypt.hash(ephemeralSecret, 10);
    await conn.connection.db.collection('users').insertOne({
      userId: 1,
      userFullName: 'E2E Seed Admin',
      userDob: '1990-01-01',
      userEmail: adminEmail,
      userPhoneNumber: '+919900000001',
      passwordHash,
      userRole: 'ADMIN',
      userAccountStatus: 'ACTIVE',
      authVersion: 0,
      createdAt: new Date(),
      updatedAt: new Date(),
    });

    const adminLogin = await apiJson('/api/auth/login', {
      method: 'POST',
      body: { email: adminEmail, password: ephemeralSecret },
    });
    const adminToken = adminLogin.accessToken;

    // Register and sign in temporary E2E HOST owner
    const hostEmail = `e2e_host_${suffix}@example.com`;
    await apiJson('/api/users/register/host', {
      method: 'POST',
      body: {
        fullName: 'E2E Seed Host',
        dob: '1992-05-12',
        email: hostEmail,
        phoneNumber: '+919900000002',
        password: ephemeralSecret,
      },
    });
    const hostLogin = await apiJson('/api/auth/login', {
      method: 'POST',
      body: { email: hostEmail, password: ephemeralSecret },
    });
    const hostToken = hostLogin.accessToken;

    // Seed metadata (Admin)
    const genre = await apiJson('/api/genres', {
      method: 'POST',
      token: adminToken,
      body: { genreName: 'Sci-Fi' },
    });
    const language = await apiJson('/api/languages', {
      method: 'POST',
      token: adminToken,
      body: { languageName: 'Hindi' },
    });
    const certificate = await apiJson('/api/certificates', {
      method: 'POST',
      token: adminToken,
      body: { certificateSymbol: 'UA', certificateDescription: 'UA 13+' },
    });
    const projection = await apiJson('/api/projections', {
      method: 'POST',
      token: adminToken,
      body: { projectionName: '2D' },
    });

    // Seed active movie + release + projection + fake Cloudinary poster (Admin)
    const movieTitle = `Galactic Pulse ${suffix}`;
    const movie = await apiJson('/api/movies', {
      method: 'POST',
      token: adminToken,
      body: {
        movieTitle,
        movieDescription: 'A deep-space rescue mission across Jupiter orbit.',
        genreIds: [genre.genreId],
        posterUrls: [],
        trailerUrls: [],
      },
    });

    const formData = new FormData();
    formData.append('file', new Blob([TINY_PNG_BYTES], { type: 'image/png' }), 'poster.png');
    const posterRes = await fetch(`${API_BASE_URL}/api/movies/${movie.movieId}/posters`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${adminToken}` },
      body: formData,
    });
    if (!posterRes.ok) {
      throw new Error(`Poster upload failed (${posterRes.status}): ${await posterRes.text()}`);
    }

    const istToday = getCurrentIstDate();
    const release = await apiJson(`/api/movies/${movie.movieId}/releases`, {
      method: 'POST',
      token: adminToken,
      body: {
        languageId: language.languageId,
        certificateId: certificate.certificateId,
        movieDuration: 135,
        releaseDate: istToday,
      },
    });

    await apiJson(`/api/movies/${movie.movieId}/projections`, {
      method: 'POST',
      token: adminToken,
      body: { projectionId: projection.projectionId },
    });

    // Seed Theatre -> Auditorium -> Sections -> Seats -> Schedule -> Show -> Pricing (Host)
    const theatre = await apiJson('/api/theatres', {
      method: 'POST',
      token: hostToken,
      body: {
        theatreName: 'CineSwift IMAX Gwalior',
        theatreLatitude: 26.2183,
        theatreLongitude: 78.1828,
        state: 'Madhya Pradesh',
        addressLine: 'DB City Mall, Racecourse Road',
        locality: 'City Centre',
        pincode: '474001',
        city: 'Gwalior',
      },
    });

    const auditorium = await apiJson(`/api/theatres/${theatre.theatreId}/auditoriums`, {
      method: 'POST',
      token: hostToken,
      body: {
        auditoriumName: 'Audi 1',
        rows: 4,
        columns: 6,
      },
    });

    const silverSection = await apiJson(`/api/auditoriums/${auditorium.auditoriumId}/sections`, {
      method: 'POST',
      token: hostToken,
      body: { sectionName: 'SILVER' },
    });
    const goldSection = await apiJson(`/api/auditoriums/${auditorium.auditoriumId}/sections`, {
      method: 'POST',
      token: hostToken,
      body: { sectionName: 'GOLD' },
    });

    const createdSeats = [];
    for (let pos = 1; pos <= 4; pos += 1) {
      const seat = await apiJson(`/api/sections/${silverSection.sectionId}/seats`, {
        method: 'POST',
        token: hostToken,
        body: { rowName: 'A', seatPosition: pos, gridRow: 0, gridCol: pos - 1 },
      });
      createdSeats.push(seat);
    }
    for (let pos = 1; pos <= 2; pos += 1) {
      const seat = await apiJson(`/api/sections/${goldSection.sectionId}/seats`, {
        method: 'POST',
        token: hostToken,
        body: { rowName: 'B', seatPosition: pos, gridRow: 1, gridCol: pos - 1 },
      });
      createdSeats.push(seat);
    }

    const windowDates = resolveCurrentWeekScheduleWindow();
    const schedule = await apiJson('/api/schedules', {
      method: 'POST',
      token: hostToken,
      body: {
        theatreId: theatre.theatreId,
        fromDate: windowDates.fromDate,
        toDate: windowDates.toDate,
        bookingStartDate: windowDates.bookingStartDate,
      },
    });

    await apiJson(`/api/schedules/${schedule.scheduleId}/movie-releases`, {
      method: 'POST',
      token: hostToken,
      body: {
        movieId: movie.movieId,
        movieReleaseId: release.movieReleaseId,
      },
    });

    await apiJson(`/api/schedules/${schedule.scheduleId}/publish`, {
      method: 'POST',
      token: hostToken,
    });

    const show = await apiJson(`/api/schedules/${schedule.scheduleId}/shows`, {
      method: 'POST',
      token: hostToken,
      body: {
        movieId: movie.movieId,
        movieReleaseId: release.movieReleaseId,
        auditoriumId: auditorium.auditoriumId,
        projectionId: projection.projectionId,
        showDate: windowDates.showDate,
        showStartTime: '18:30:00',
      },
    });

    await apiJson(`/api/shows/${show.showId}/pricing`, {
      method: 'PUT',
      token: hostToken,
      body: {
        sections: [
          { sectionId: silverSection.sectionId, price: 220 },
          { sectionId: goldSection.sectionId, price: 350 },
        ],
      },
    });

    return {
      movieId: movie.movieId,
      movieTitle,
      theatreId: theatre.theatreId,
      theatreName: theatre.theatreName,
      showId: show.showId,
      showDate: windowDates.showDate,
      silverPrice: 220,
      goldPrice: 350,
    };
  } finally {
    await conn.disconnect();
  }
}

export async function cleanupCustomerE2E() {
  await flushRedisBestEffort();

  const conn = await mongoose.connect(E2E_MONGO_URI);
  try {
    await conn.connection.db.dropDatabase();
  } finally {
    await conn.disconnect();
  }
}
