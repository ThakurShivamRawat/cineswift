import crypto from 'node:crypto';
import zlib from 'node:zlib';
import bcrypt from 'bcryptjs';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../../src/app.js';
import { parseEnv } from '../../src/config/env.js';
import { connectMongo, disconnectMongo } from '../../src/config/db.js';
import { createRedisClient } from '../../src/config/redis.js';
import { Counter, getNextSequence } from '../../src/common/models/counter.model.js';
import { User } from '../../src/modules/users/user.model.js';
import { Movie } from '../../src/modules/movies/movie.model.js';
import { MoviePoster } from '../../src/modules/movies/moviePoster.model.js';
import { createFakeLocalCloudinaryClient } from '../../src/modules/movies/cloudinary.client.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

function crc32(buf) {
  let crc = 0xffffffff;
  for (let i = 0; i < buf.length; i += 1) {
    crc ^= buf[i];
    for (let j = 0; j < 8; j += 1) {
      crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0);
    }
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function createValidPng(width = 200, height = 300) {
  const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 2;
  const idat = zlib.deflateSync(Buffer.from([0, 10, 20, 30]));
  return Buffer.concat([
    signature,
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0))
  ]);
}

function createValidJpeg(width = 400, height = 600) {
  const sof0 = Buffer.alloc(19);
  sof0[0] = 0xff;
  sof0[1] = 0xc0;
  sof0.writeUInt16BE(17, 2);
  sof0[4] = 8;
  sof0.writeUInt16BE(height, 5);
  sof0.writeUInt16BE(width, 7);
  sof0[9] = 3;
  sof0.set([1, 0x11, 0, 2, 0x11, 0, 3, 0x11, 0], 10);

  return Buffer.concat([
    Buffer.from([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10]),
    Buffer.from('JFIF\0\x01\x01\x00\x00\x01\x00\x01\x00\x00', 'latin1'),
    sof0,
    Buffer.from([0xff, 0xda, 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3f, 0x00]),
    Buffer.from([0x00, 0xff, 0xd9])
  ]);
}

describe('Phase 2b Movie Posters API (/api/movies/:movieId/posters)', () => {
  let app;
  let redis;
  let config;
  let fakeCloudinary;

  beforeAll(async () => {
    config = parseEnv({
      ...process.env,
      POSTER_ALLOWED_HOSTS: 'images.cineswift.com',
      CLOUDINARY_CLOUD_NAME: 'cineswift-test'
    });
    await connectMongo(config.mongoUri);
    redis = createRedisClient(config.redisUrl);
    fakeCloudinary = createFakeLocalCloudinaryClient({ cloudName: 'cineswift-test' });
    app = createApp({ config, redis, cloudinaryClient: fakeCloudinary });
  });

  beforeEach(async () => {
    fakeCloudinary.reset();
    fakeCloudinary.setEnabled(true);
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Movie.deleteMany({}),
      MoviePoster.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Movie.deleteMany({}),
      MoviePoster.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role) {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'PosterPass123!';
    const userId = await getNextSequence('users');
    const passwordHash = await bcrypt.hash(password, 10);

    await User.create({
      userId,
      userFullName: `Test ${role}`,
      userDob: '1992-01-01',
      userEmail: email,
      passwordHash,
      userPhoneNumber: null,
      userRole: role,
      userAccountStatus: 'ACTIVE',
      authVersion: 0
    });

    const login = await request(app).post('/api/auth/login').send({ email, password });
    expect(login.status).toBe(200);
    return login.body.accessToken;
  }

  async function seedMovie(title = 'Poster Test Movie') {
    const movieId = await getNextSequence('movies');
    return Movie.create({
      movieId,
      movieTitle: title,
      movieDescription: 'Test',
      movieStatus: 'ACTIVE'
    });
  }

  it('enforces 401/403 ADMIN-only access on GET, POST, PUT, and DELETE poster endpoints', async () => {
    const custToken = await seedUserAndLogin('CUSTOMER');
    const hostToken = await seedUserAndLogin('HOST');
    const jpgBuf = createValidJpeg(100, 150);

    // 401 Unauthorized
    expect((await request(app).get('/api/movies/1/posters')).status).toBe(401);
    expect((await request(app).post('/api/movies/1/posters').attach('file', jpgBuf, 'poster.jpg')).status).toBe(401);
    expect((await request(app).put('/api/movies/1/posters/1').attach('file', jpgBuf, 'poster.jpg')).status).toBe(401);
    expect((await request(app).delete('/api/movies/1/posters/1')).status).toBe(401);

    // 403 Forbidden for CUSTOMER and HOST
    for (const token of [custToken, hostToken]) {
      expect(
        (await request(app).get('/api/movies/1/posters').set('Authorization', `Bearer ${token}`)).status
      ).toBe(403);
      expect(
        (await request(app).post('/api/movies/1/posters').set('Authorization', `Bearer ${token}`).attach('file', jpgBuf, 'poster.jpg')).status
      ).toBe(403);
      expect(
        (await request(app).put('/api/movies/1/posters/1').set('Authorization', `Bearer ${token}`).attach('file', jpgBuf, 'poster.jpg')).status
      ).toBe(403);
      expect(
        (await request(app).delete('/api/movies/1/posters/1').set('Authorization', `Bearer ${token}`)).status
      ).toBe(403);
    }
  });

  it('supports POST upload, GET admin listing, PUT replacement, DELETE removal, and syncs Movie.posterUrls without leaking Cloudinary IDs', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const movie = await seedMovie('Cloudinary Sync Movie');
    const jpgBuf = createValidJpeg(400, 600);
    const pngBuf = createValidPng(500, 700);

    // Upload JPEG -> 201 Created
    const upload1 = await request(app)
      .post(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`)
      .attach('file', jpgBuf, { filename: 'poster1.jpg', contentType: 'image/jpeg' });

    expect(upload1.status).toBe(201);
    expect(typeof upload1.body.posterId).toBe('number');
    expect(upload1.body.posterUrl).toContain('res.cloudinary.com/cineswift-test/image/upload');
    expect(upload1.body.format).toBe('JPEG');
    expect(upload1.body.width).toBe(400);
    expect(upload1.body.height).toBe(600);
    expect(upload1.body.bytes).toBe(jpgBuf.length);
    expect(upload1.body.storageProvider).toBe('CLOUDINARY');
    expect(upload1.body.cloudinaryPublicId).toBeUndefined();
    expect(upload1.body.cloudinaryAssetId).toBeUndefined();

    const posterId1 = upload1.body.posterId;
    const oldPublicId = (await MoviePoster.findOne({ posterId: posterId1 }).lean()).cloudinaryPublicId;
    expect(oldPublicId).toBeTruthy();

    // Public GET /api/movies/:movieId includes posterUrl and leaks zero Cloudinary internal IDs
    const publicMovie = await request(app).get(`/api/movies/${movie.movieId}`);
    expect(publicMovie.status).toBe(200);
    expect(publicMovie.body.posterUrls).toEqual([upload1.body.posterUrl]);
    expect(publicMovie.body.cloudinaryPublicId).toBeUndefined();

    // Admin GET /api/movies/:movieId/posters lists uploaded poster ordered by posterId
    const adminList = await request(app)
      .get(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminList.status).toBe(200);
    expect(adminList.body).toHaveLength(1);
    expect(adminList.body[0].posterId).toBe(posterId1);

    // PUT replace poster with PNG -> 200 OK, deletes old Cloudinary publicId, updates Movie.posterUrls
    const replaced = await request(app)
      .put(`/api/movies/${movie.movieId}/posters/${posterId1}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .attach('file', pngBuf, { filename: 'poster2.png', contentType: 'image/png' });

    expect(replaced.status).toBe(200);
    expect(replaced.body.posterId).toBe(posterId1);
    expect(replaced.body.format).toBe('PNG');
    expect(replaced.body.width).toBe(500);
    expect(replaced.body.height).toBe(700);
    expect(fakeCloudinary.deletedPublicIds).toContain(oldPublicId);

    const newPublicId = (await MoviePoster.findOne({ posterId: posterId1 }).lean()).cloudinaryPublicId;
    expect(newPublicId).not.toBe(oldPublicId);

    const movieAfterReplace = await request(app).get(`/api/movies/${movie.movieId}`);
    expect(movieAfterReplace.body.posterUrls).toEqual([replaced.body.posterUrl]);

    // DELETE poster -> 204 No Content, removes asset & updates Movie.posterUrls
    const deleted = await request(app)
      .delete(`/api/movies/${movie.movieId}/posters/${posterId1}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(deleted.status).toBe(204);
    expect(fakeCloudinary.deletedPublicIds).toContain(newPublicId);

    const listAfterDelete = await request(app)
      .get(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(listAfterDelete.status).toBe(200);
    expect(listAfterDelete.body).toEqual([]);

    const movieAfterDelete = await request(app).get(`/api/movies/${movie.movieId}`);
    expect(movieAfterDelete.body.posterUrls).toEqual([]);
  });

  it('rejects invalid files (400), oversized >5MB files (400), missing movie/poster (404), and disabled Cloudinary (503)', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const movie = await seedMovie('Validation Poster Movie');
    const jpgBuf = createValidJpeg(200, 300);

    // Missing file field -> 400
    const noFile = await request(app)
      .post(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(noFile.status).toBe(400);
    expect(noFile.body.code).toBe('VALIDATION_ERROR');

    // Spoofed MIME text file -> 400
    const spoofed = await request(app)
      .post(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`)
      .attach('file', Buffer.from('not an image', 'utf8'), { filename: 'fake.jpg', contentType: 'image/jpeg' });
    expect(spoofed.status).toBe(400);
    expect(spoofed.body.code).toBe('VALIDATION_ERROR');

    // Oversized (> 5 MB) -> 400 VALIDATION_ERROR
    const oversizedBuf = Buffer.alloc(5 * 1024 * 1024 + 10);
    const oversized = await request(app)
      .post(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`)
      .attach('file', oversizedBuf, { filename: 'huge.jpg', contentType: 'image/jpeg' });
    expect(oversized.status).toBe(400);
    expect(oversized.body.code).toBe('VALIDATION_ERROR');

    // Missing movie -> 404
    const missingMovie = await request(app)
      .post('/api/movies/999999/posters')
      .set('Authorization', `Bearer ${adminToken}`)
      .attach('file', jpgBuf, { filename: 'ok.jpg', contentType: 'image/jpeg' });
    expect(missingMovie.status).toBe(404);
    expect(missingMovie.body.code).toBe('RESOURCE_NOT_FOUND');

    // Missing poster -> 404
    const missingPoster = await request(app)
      .delete(`/api/movies/${movie.movieId}/posters/999999`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(missingPoster.status).toBe(404);

    // Cloudinary disabled -> 503 SERVICE_UNAVAILABLE
    fakeCloudinary.setEnabled(false);
    const disabledUpload = await request(app)
      .post(`/api/movies/${movie.movieId}/posters`)
      .set('Authorization', `Bearer ${adminToken}`)
      .attach('file', jpgBuf, { filename: 'ok.jpg', contentType: 'image/jpeg' });
    expect(disabledUpload.status).toBe(503);
    expect(disabledUpload.body.code).toBe('SERVICE_UNAVAILABLE');
  });
});
