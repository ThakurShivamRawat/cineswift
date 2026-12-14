import crypto from 'node:crypto';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const backendRequire = createRequire(path.resolve(__dirname, '../../../backend/package.json'));
const mongoose = backendRequire('mongoose');
const bcrypt = backendRequire('bcryptjs');
const Redis = backendRequire('ioredis');

const E2E_MONGO_URI = 'mongodb://127.0.0.1:27017/cineswift_mern_host_e2e';
const E2E_REDIS_URL = 'redis://127.0.0.1:6379/1';
const API_BASE_URL = 'http://localhost:8081';

function getCurrentIstDate() {
  return new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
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
    // Redis is optional; backend uses MongoDB fallback when Redis is stopped
  } finally {
    redis.disconnect();
  }
}

async function apiJson(urlPath, { method = 'GET', token = null, headers: extraHeaders = {}, body = null } = {}) {
  const headers = { Accept: 'application/json', ...extraHeaders };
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

export async function resetAndSeedHostE2E() {
  const suffix = crypto.randomBytes(3).toString('hex');
  const adminSecret = `AdminE2e_${crypto.randomBytes(6).toString('hex')}!9`;
  const hostPassword = `HostE2e_${crypto.randomBytes(6).toString('hex')}!7`;

  await flushRedisBestEffort();

  const conn = await mongoose.connect(E2E_MONGO_URI);
  try {
    await conn.connection.db.dropDatabase();

    await conn.connection.db.collection('counters').insertOne({ _id: 'users', seq: 1 });
    const adminEmail = `e2e_admin_${suffix}@example.com`;
    const passwordHash = await bcrypt.hash(adminSecret, 10);
    await conn.connection.db.collection('users').insertOne({
      userId: 1,
      userFullName: 'E2E Seed Admin',
      userDob: '1990-01-01',
      userEmail: adminEmail,
      userPhoneNumber: '+919900000011',
      passwordHash,
      userRole: 'ADMIN',
      userAccountStatus: 'ACTIVE',
      authVersion: 0,
      createdAt: new Date(),
      updatedAt: new Date(),
    });

    const adminLogin = await apiJson('/api/auth/login', {
      method: 'POST',
      body: { email: adminEmail, password: adminSecret },
    });
    const adminToken = adminLogin.accessToken;

    // Seed metadata and active movie catalog for Host show programming
    const genre = await apiJson('/api/genres', {
      method: 'POST',
      token: adminToken,
      body: { genreName: 'Action' },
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

    const movieTitle = `Skyline Orbit ${suffix}`;
    const movie = await apiJson('/api/movies', {
      method: 'POST',
      token: adminToken,
      body: {
        movieTitle,
        movieDescription: 'Disposable E2E action feature for Host programming verification.',
        genreIds: [genre.genreId],
        posterUrls: [],
        trailerUrls: [],
      },
    });

    const istToday = getCurrentIstDate();
    const release = await apiJson(`/api/movies/${movie.movieId}/releases`, {
      method: 'POST',
      token: adminToken,
      body: {
        languageId: language.languageId,
        certificateId: certificate.certificateId,
        movieDuration: 130,
        releaseDate: istToday,
      },
    });

    await apiJson(`/api/movies/${movie.movieId}/projections`, {
      method: 'POST',
      token: adminToken,
      body: { projectionId: projection.projectionId },
    });

    // Register disposable Host account WITHOUT phoneNumber initially so PATCH /api/users/me/phone-number can be exercised
    const hostEmail = `e2e_host_${suffix}@example.com`;
    const hostFullName = `Host Partner ${suffix}`;
    await apiJson('/api/users/register/host', {
      method: 'POST',
      body: {
        fullName: hostFullName,
        dob: '1991-04-10',
        email: hostEmail,
        password: hostPassword,
        phoneNumber: null,
      },
    });

    return {
      istToday,
      hostEmail,
      hostPassword,
      hostFullName,
      movieId: movie.movieId,
      movieTitle,
      movieReleaseId: release.movieReleaseId,
      projectionId: projection.projectionId,
    };
  } finally {
    await conn.disconnect();
  }
}

/**
 * Registers a disposable customer and purchases available seats on `showId`
 * so the Host Occupancy tab and Gate QR Scanner verify live backend booking state.
 */
export async function bookTwoSeatsAsCustomer(showId) {
  const suffix = crypto.randomBytes(3).toString('hex');
  const custEmail = `e2e_cust_${suffix}@example.com`;
  const custPass = `CustE2e_${crypto.randomBytes(6).toString('hex')}!5`;

  await apiJson('/api/users/register/customer', {
    method: 'POST',
    body: {
      fullName: 'Disposable Customer',
      dob: '1997-08-20',
      email: custEmail,
      password: custPass,
      phoneNumber: '+919800001122',
    },
  });

  const loginRes = await apiJson('/api/auth/login', {
    method: 'POST',
    body: { email: custEmail, password: custPass },
  });
  const custToken = loginRes.accessToken;

  const inventory = await apiJson(`/api/shows/${showId}/inventory`, {
    method: 'GET',
    token: custToken,
  });

  const availableSeatIds = [];
  for (const sec of inventory.sections || []) {
    for (const st of sec.seats || []) {
      if (st.status === 'AVAILABLE') {
        availableSeatIds.push(st.seatId);
        if (availableSeatIds.length === 2) break;
      }
    }
    if (availableSeatIds.length === 2) break;
  }
  if (availableSeatIds.length < 2) {
    throw new Error(`Expected at least 2 AVAILABLE seats for show ${showId}`);
  }

  const hold = await apiJson(`/api/shows/${showId}/holds`, {
    method: 'POST',
    token: custToken,
    body: { seatIds: availableSeatIds },
  });

  const booking = await apiJson(`/api/shows/${showId}/bookings`, {
    method: 'POST',
    token: custToken,
    body: { holdId: hold.holdId },
  });

  const payment = await apiJson('/api/payments', {
    method: 'POST',
    token: custToken,
    body: {
      bookingId: booking.bookingId,
      idempotencyKey: crypto.randomUUID(),
    },
  });

  await apiJson(`/api/payments/${payment.paymentId}/simulate`, {
    method: 'POST',
    token: custToken,
    body: { outcome: 'SUCCESS' },
  });

  const ticket = await apiJson(`/api/tickets/booking/${booking.bookingId}`, {
    method: 'GET',
    token: custToken,
  });

  return {
    bookingId: booking.bookingId,
    bookingReference: booking.bookingReference,
    ticketNumber: ticket.ticketNumber,
  };
}

export async function cleanupHostE2E() {
  await flushRedisBestEffort();
  const conn = await mongoose.connect(E2E_MONGO_URI);
  try {
    await conn.connection.db.dropDatabase();
  } finally {
    await conn.disconnect();
  }
}
