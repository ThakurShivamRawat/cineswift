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
import { Genre } from '../../src/modules/metadata/metadata.model.js';
import { Movie } from '../../src/modules/movies/movie.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 2b Core Movie Catalog APIs (/api/movies)', () => {
  let app;
  let redis;
  let config;

  beforeAll(async () => {
    config = parseEnv({
      ...process.env,
      POSTER_ALLOWED_HOSTS: 'images.cineswift.com,cineswift-posters.s3.amazonaws.com',
      CLOUDINARY_CLOUD_NAME: 'cineswift-media',
      YOUTUBE_API_KEY: ''
    });
    await connectMongo(config.mongoUri);
    redis = createRedisClient(config.redisUrl);
    app = createApp({ config, redis });
  });

  beforeEach(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Genre.deleteMany({}),
      Movie.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Genre.deleteMany({}),
      Movie.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role) {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'MoviePass123!';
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

  async function seedGenre(name, status = 'ACTIVE') {
    const genreId = await getNextSequence('genres');
    return Genre.create({
      genreId,
      genreName: name,
      normalizedName: name.trim().toLowerCase(),
      genreStatus: status
    });
  }

  it('enforces 401/403 on write operations and rejects invalid Bearer tokens on public GETs', async () => {
    const custToken = await seedUserAndLogin('CUSTOMER');
    const hostToken = await seedUserAndLogin('HOST');

    const invalidGetList = await request(app)
      .get('/api/movies')
      .set('Authorization', 'Bearer invalid.token.value');
    expect(invalidGetList.status).toBe(401);
    expect(invalidGetList.body.code).toBe('AUTH_UNAUTHORIZED');

    const invalidGetOne = await request(app)
      .get('/api/movies/1')
      .set('Authorization', 'Bearer invalid.token.value');
    expect(invalidGetOne.status).toBe(401);

    const anonCreate = await request(app).post('/api/movies').send({ movieTitle: 'Dune' });
    expect(anonCreate.status).toBe(401);

    for (const token of [custToken, hostToken]) {
      expect(
        (await request(app).post('/api/movies').set('Authorization', `Bearer ${token}`).send({ movieTitle: 'Dune' })).status
      ).toBe(403);
      expect(
        (await request(app).put('/api/movies/1').set('Authorization', `Bearer ${token}`).send({ movieTitle: 'Dune' })).status
      ).toBe(403);
    }
  });

  it('validates movie creation payload, genres, posters, and trailer service availability', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const activeGenre = await seedGenre('Sci-Fi', 'ACTIVE');
    const inactiveGenre = await seedGenre('Retired', 'INACTIVE');

    const blankTitle = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ movieTitle: '   ' });
    expect(blankTitle.status).toBe(400);
    expect(blankTitle.body.code).toBe('VALIDATION_ERROR');

    const badPoster = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        movieTitle: 'Bad Poster Movie',
        posterUrls: ['http://images.cineswift.com/poster.jpg']
      });
    expect(badPoster.status).toBe(400);
    expect(badPoster.body.code).toBe('VALIDATION_ERROR');

    const missingGenre = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        movieTitle: 'Missing Genre Movie',
        genreIds: [99999]
      });
    expect(missingGenre.status).toBe(404);
    expect(missingGenre.body.code).toBe('RESOURCE_NOT_FOUND');

    const inactiveGenreAttempt = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        movieTitle: 'Inactive Genre Movie',
        genreIds: [inactiveGenre.genreId]
      });
    expect(inactiveGenreAttempt.status).toBe(409);
    expect(inactiveGenreAttempt.body.code).toBe('CONFLICT');

    const trailerWithoutApiKey = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        movieTitle: 'Trailer Test Movie',
        trailerUrls: ['https://youtu.be/dQw4w9WgXcQ']
      });
    expect(trailerWithoutApiKey.status).toBe(503);
    expect(trailerWithoutApiKey.body.code).toBe('SERVICE_UNAVAILABLE');

    const created = await request(app)
      .post('/api/movies')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        movieTitle: '  Interstellar  ',
        movieDescription: '  Space exploration epic  ',
        posterUrls: ['https://images.cineswift.com/interstellar.jpg'],
        genreIds: [activeGenre.genreId]
      });
    expect(created.status).toBe(201);
    expect(typeof created.body.movieId).toBe('number');
    expect(created.body.movieTitle).toBe('Interstellar');
    expect(created.body.movieDescription).toBe('Space exploration epic');
    expect(created.body.movieStatus).toBe('ACTIVE');
    expect(created.body.posterUrls).toEqual(['https://images.cineswift.com/interstellar.jpg']);
    expect(created.body.trailerUrls).toEqual([]);
    expect(created.body.genres).toEqual([
      { genreId: activeGenre.genreId, genreName: 'Sci-Fi', genreStatus: 'ACTIVE' }
    ]);
    expect(created.body.createdAt).toBeTruthy();
    expect(created.body.updatedAt).toBeTruthy();
  });

  it('GET /api/movies/:movieId enforces visibility and sanitizes INACTIVE genres for non-admin callers', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const custToken = await seedUserAndLogin('CUSTOMER');

    const activeGenre = await seedGenre('Action', 'ACTIVE');
    const inactiveGenre = await seedGenre('OldGenre', 'INACTIVE');

    const activeMovieId = await getNextSequence('movies');
    await Movie.create({
      movieId: activeMovieId,
      movieTitle: 'Active Hero Movie',
      movieDescription: 'With mixed genres',
      movieStatus: 'ACTIVE',
      posterUrls: [],
      trailerUrls: [],
      genreIds: [activeGenre.genreId, inactiveGenre.genreId]
    });

    const inactiveMovieId = await getNextSequence('movies');
    await Movie.create({
      movieId: inactiveMovieId,
      movieTitle: 'Hidden Archived Movie',
      movieDescription: 'Inactive',
      movieStatus: 'INACTIVE',
      posterUrls: [],
      trailerUrls: [],
      genreIds: [activeGenre.genreId]
    });

    const publicActive = await request(app).get(`/api/movies/${activeMovieId}`);
    expect(publicActive.status).toBe(200);
    expect(publicActive.body.genres).toHaveLength(1);
    expect(publicActive.body.genres[0].genreId).toBe(activeGenre.genreId);

    const adminActive = await request(app)
      .get(`/api/movies/${activeMovieId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminActive.status).toBe(200);
    expect(adminActive.body.genres).toHaveLength(2);

    const custInactive = await request(app)
      .get(`/api/movies/${inactiveMovieId}`)
      .set('Authorization', `Bearer ${custToken}`);
    expect(custInactive.status).toBe(404);
    expect(custInactive.body.code).toBe('RESOURCE_NOT_FOUND');

    const adminInactive = await request(app)
      .get(`/api/movies/${inactiveMovieId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminInactive.status).toBe(200);
    expect(adminInactive.body.movieStatus).toBe('INACTIVE');

    const badId = await request(app).get('/api/movies/abc');
    expect(badId.status).toBe(400);
    expect(badId.body.code).toBe('VALIDATION_ERROR');
  });

  it('GET /api/movies supports pagination, sorting, search, genreId, and role-based status filtering', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const activeGenre = await seedGenre('Drama', 'ACTIVE');
    const inactiveGenre = await seedGenre('Legacy', 'INACTIVE');

    const id1 = await getNextSequence('movies');
    await Movie.create({ movieId: id1, movieTitle: 'Charlie', movieStatus: 'ACTIVE', genreIds: [activeGenre.genreId] });
    const id2 = await getNextSequence('movies');
    await Movie.create({ movieId: id2, movieTitle: 'Alpha', movieStatus: 'ACTIVE', genreIds: [activeGenre.genreId] });
    const id3 = await getNextSequence('movies');
    await Movie.create({ movieId: id3, movieTitle: 'Bravo Archived', movieStatus: 'INACTIVE', genreIds: [inactiveGenre.genreId] });

    const publicDefault = await request(app).get('/api/movies');
    expect(publicDefault.status).toBe(200);
    expect(publicDefault.body.page).toBe(0);
    expect(publicDefault.body.size).toBe(20);
    expect(publicDefault.body.totalElements).toBe(2);
    expect(publicDefault.body.totalPages).toBe(1);
    expect(publicDefault.body.content.map((m) => m.movieTitle)).toEqual(['Alpha', 'Charlie']);

    // Non-admin passing status=ALL still receives ACTIVE only
    const publicStatusAll = await request(app).get('/api/movies?status=ALL');
    expect(publicStatusAll.status).toBe(200);
    expect(publicStatusAll.body.totalElements).toBe(2);

    // Non-admin filtering by inactive genre returns 404
    const publicInactiveGenre = await request(app).get(`/api/movies?genreId=${inactiveGenre.genreId}`);
    expect(publicInactiveGenre.status).toBe(404);

    // Admin sees all 3 with status=ALL sorted DESC, paged size=2
    const adminAll = await request(app)
      .get('/api/movies?status=ALL&sortBy=movieTitle&sortDir=desc&page=0&size=2')
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminAll.status).toBe(200);
    expect(adminAll.body.totalElements).toBe(3);
    expect(adminAll.body.totalPages).toBe(2);
    expect(adminAll.body.content.map((m) => m.movieTitle)).toEqual(['Charlie', 'Bravo Archived']);

    // Admin search + INACTIVE status
    const adminInactiveSearch = await request(app)
      .get('/api/movies?status=INACTIVE&search=bravo')
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminInactiveSearch.status).toBe(200);
    expect(adminInactiveSearch.body.content.map((m) => m.movieId)).toEqual([id3]);

    // Invalid query params
    expect((await request(app).get('/api/movies?size=200')).status).toBe(400);
    expect((await request(app).get('/api/movies?sortBy=invalid')).status).toBe(400);
  });

  it('PUT /api/movies/:movieId supports partial updates and existing-inactive genre retention rule', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const activeGenre = await seedGenre('Comedy', 'ACTIVE');
    const existingInactiveGenre = await seedGenre('AlreadyLinkedInactive', 'INACTIVE');
    const unlinkedInactiveGenre = await seedGenre('UnlinkedInactive', 'INACTIVE');

    const movieId = await getNextSequence('movies');
    await Movie.create({
      movieId,
      movieTitle: 'Original Title',
      movieDescription: 'Original Desc',
      movieStatus: 'ACTIVE',
      posterUrls: ['https://images.cineswift.com/orig.jpg'],
      trailerUrls: [],
      genreIds: [existingInactiveGenre.genreId]
    });

    // Not found -> 404
    const notFound = await request(app)
      .put('/api/movies/999999')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ movieTitle: 'New Title' });
    expect(notFound.status).toBe(404);

    // Adding unlinked INACTIVE genre -> 409 CONFLICT
    const rejectNewInactive = await request(app)
      .put(`/api/movies/${movieId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ genreIds: [unlinkedInactiveGenre.genreId] });
    expect(rejectNewInactive.status).toBe(409);
    expect(rejectNewInactive.body.code).toBe('CONFLICT');

    // Keeping already-associated INACTIVE genre + adding active genre + partial title update -> 200 OK
    const validUpdate = await request(app)
      .put(`/api/movies/${movieId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        movieTitle: '  Revised Title  ',
        genreIds: [existingInactiveGenre.genreId, activeGenre.genreId]
      });
    expect(validUpdate.status).toBe(200);
    expect(validUpdate.body.movieTitle).toBe('Revised Title');
    expect(validUpdate.body.movieDescription).toBe('Original Desc');
    expect(validUpdate.body.posterUrls).toEqual(['https://images.cineswift.com/orig.jpg']);
    expect(validUpdate.body.genres.map((g) => g.genreId).sort((a, b) => a - b)).toEqual([
      activeGenre.genreId,
      existingInactiveGenre.genreId
    ].sort((a, b) => a - b));
  });
});
