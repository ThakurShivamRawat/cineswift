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
import { Certificate, Language } from '../../src/modules/metadata/metadata.model.js';
import { Movie } from '../../src/modules/movies/movie.model.js';
import { MovieRelease } from '../../src/modules/movies/movieRelease.model.js';

function uniqueEmail(prefix) {
  return `${prefix}_${Date.now()}_${crypto.randomBytes(3).toString('hex')}@example.com`;
}

describe('Phase 2b Movie Releases API (/api/movies/:movieId/releases) & Metadata Links', () => {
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
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Movie.deleteMany({}),
      MovieRelease.deleteMany({})
    ]);
  });

  afterAll(async () => {
    await Promise.all([
      User.deleteMany({}),
      Counter.deleteMany({}),
      Language.deleteMany({}),
      Certificate.deleteMany({}),
      Movie.deleteMany({}),
      MovieRelease.deleteMany({})
    ]);
    if (redis) {
      redis.disconnect();
    }
    await disconnectMongo();
  });

  async function seedUserAndLogin(role) {
    const email = uniqueEmail(role.toLowerCase());
    const password = 'ReleasePass123!';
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

  async function seedLanguage(name, status = 'ACTIVE') {
    const languageId = await getNextSequence('languages');
    return Language.create({
      languageId,
      languageName: name,
      normalizedName: name.trim().toLowerCase(),
      languageStatus: status
    });
  }

  async function seedCertificate(symbol, status = 'ACTIVE') {
    const certificateId = await getNextSequence('certificates');
    return Certificate.create({
      certificateId,
      certificateSymbol: symbol,
      normalizedSymbol: symbol.trim().toLowerCase(),
      certificateDescription: `${symbol} description`,
      certificateStatus: status
    });
  }

  async function seedMovie(title, status = 'ACTIVE') {
    const movieId = await getNextSequence('movies');
    return Movie.create({
      movieId,
      movieTitle: title,
      movieDescription: 'Test movie',
      movieStatus: status
    });
  }

  it('enforces 401/403 on write operations and rejects invalid Bearer tokens on public release GETs', async () => {
    const custToken = await seedUserAndLogin('CUSTOMER');
    const hostToken = await seedUserAndLogin('HOST');
    const movie = await seedMovie('Guard Movie');

    const base = `/api/movies/${movie.movieId}/releases`;

    const invalidGetList = await request(app).get(base).set('Authorization', 'Bearer invalid.jwt');
    expect(invalidGetList.status).toBe(401);
    expect(invalidGetList.body.code).toBe('AUTH_UNAUTHORIZED');

    const invalidGetOne = await request(app).get(`${base}/1`).set('Authorization', 'Bearer invalid.jwt');
    expect(invalidGetOne.status).toBe(401);

    const payload = { languageId: 1, certificateId: 1, movieDuration: 120, releaseDate: '2026-07-01' };
    expect((await request(app).post(base).send(payload)).status).toBe(401);

    for (const token of [custToken, hostToken]) {
      expect((await request(app).post(base).set('Authorization', `Bearer ${token}`).send(payload)).status).toBe(403);
      expect((await request(app).put(`${base}/1`).set('Authorization', `Bearer ${token}`).send({ releaseDate: '2026-07-02' })).status).toBe(403);
      expect((await request(app).post(`${base}/1/deactivate`).set('Authorization', `Bearer ${token}`)).status).toBe(403);
      expect((await request(app).post(`${base}/1/reactivate`).set('Authorization', `Bearer ${token}`)).status).toBe(403);
      expect((await request(app).delete(`${base}/1`).set('Authorization', `Bearer ${token}`)).status).toBe(403);
    }
  });

  it('validates movie, language, certificate existence and ACTIVE requirements when creating releases and assigns per-movie sequence IDs', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const activeMovie = await seedMovie('Active Movie', 'ACTIVE');
    const otherMovie = await seedMovie('Second Movie', 'ACTIVE');
    const inactiveMovie = await seedMovie('Inactive Movie', 'INACTIVE');

    const activeLang = await seedLanguage('Hindi', 'ACTIVE');
    const inactiveLang = await seedLanguage('OldLang', 'INACTIVE');
    const activeCert = await seedCertificate('UA', 'ACTIVE');
    const inactiveCert = await seedCertificate('OldCert', 'INACTIVE');

    // Missing movie -> 404
    const missingMovie = await request(app)
      .post('/api/movies/999999/releases')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: activeCert.certificateId, movieDuration: 120, releaseDate: '2026-07-01' });
    expect(missingMovie.status).toBe(404);

    // Inactive movie -> 409 CONFLICT
    const onInactiveMovie = await request(app)
      .post(`/api/movies/${inactiveMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: activeCert.certificateId, movieDuration: 120, releaseDate: '2026-07-01' });
    expect(onInactiveMovie.status).toBe(409);

    // Missing language / inactive language -> 404 / 409
    const missingLang = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: 99999, certificateId: activeCert.certificateId, movieDuration: 120, releaseDate: '2026-07-01' });
    expect(missingLang.status).toBe(404);

    const onInactiveLang = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: inactiveLang.languageId, certificateId: activeCert.certificateId, movieDuration: 120, releaseDate: '2026-07-01' });
    expect(onInactiveLang.status).toBe(409);

    // Missing certificate / inactive certificate -> 404 / 409
    const missingCert = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: 99999, movieDuration: 120, releaseDate: '2026-07-01' });
    expect(missingCert.status).toBe(404);

    const onInactiveCert = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: inactiveCert.certificateId, movieDuration: 120, releaseDate: '2026-07-01' });
    expect(onInactiveCert.status).toBe(409);

    // Validation error -> 400
    const badBody = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: activeCert.certificateId, movieDuration: 0, releaseDate: '2026-07-01' });
    expect(badBody.status).toBe(400);
    expect(badBody.body.code).toBe('VALIDATION_ERROR');

    // Create two releases on activeMovie -> IDs 1 and 2; one on otherMovie -> ID 1
    const r1 = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: activeCert.certificateId, movieDuration: 145, releaseDate: '2026-07-01' });
    expect(r1.status).toBe(201);
    expect(r1.body.movieId).toBe(activeMovie.movieId);
    expect(r1.body.movieReleaseId).toBe(1);
    expect(r1.body.releaseStatus).toBe('ACTIVE');
    expect(r1.body.movieDuration).toBe(145);
    expect(r1.body.releaseDate).toBe('2026-07-01');
    expect(r1.body.language).toEqual({
      languageId: activeLang.languageId,
      languageName: 'Hindi',
      languageStatus: 'ACTIVE'
    });
    expect(r1.body.certificate).toEqual({
      certificateId: activeCert.certificateId,
      certificateSymbol: 'UA',
      certificateDescription: 'UA description',
      certificateStatus: 'ACTIVE'
    });

    const r2 = await request(app)
      .post(`/api/movies/${activeMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: activeCert.certificateId, movieDuration: 150, releaseDate: '2026-07-15' });
    expect(r2.status).toBe(201);
    expect(r2.body.movieReleaseId).toBe(2);

    const otherR1 = await request(app)
      .post(`/api/movies/${otherMovie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: activeLang.languageId, certificateId: activeCert.certificateId, movieDuration: 110, releaseDate: '2026-08-01' });
    expect(otherR1.status).toBe(201);
    expect(otherR1.body.movieReleaseId).toBe(1);
  });

  it('sanitizes inactive language/certificate (omitted for non-admin, visible for ADMIN) and filters INACTIVE releases', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const custToken = await seedUserAndLogin('CUSTOMER');
    const movie = await seedMovie('Visibility Movie', 'ACTIVE');
    const lang = await seedLanguage('Tamil', 'ACTIVE');
    const cert = await seedCertificate('U', 'ACTIVE');

    const createRes = await request(app)
      .post(`/api/movies/${movie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: lang.languageId, certificateId: cert.certificateId, movieDuration: 130, releaseDate: '2026-07-20' });
    expect(createRes.status).toBe(201);
    const releaseId = createRes.body.movieReleaseId;

    // Deactivate linked language and certificate via metadata routes
    expect((await request(app).post(`/api/languages/${lang.languageId}/deactivate`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);
    expect((await request(app).post(`/api/certificates/${cert.certificateId}/deactivate`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);

    // Non-admin GET omits inactive language & certificate properties completely
    const custDetail = await request(app)
      .get(`/api/movies/${movie.movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${custToken}`);
    expect(custDetail.status).toBe(200);
    expect('language' in custDetail.body).toBe(false);
    expect('certificate' in custDetail.body).toBe(false);

    // Public list omits inactive language & certificate
    const publicList = await request(app).get(`/api/movies/${movie.movieId}/releases`);
    expect(publicList.status).toBe(200);
    expect(publicList.body).toHaveLength(1);
    expect('language' in publicList.body[0]).toBe(false);
    expect('certificate' in publicList.body[0]).toBe(false);

    // Admin GET sees full inactive language & certificate
    const adminDetail = await request(app)
      .get(`/api/movies/${movie.movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(adminDetail.status).toBe(200);
    expect(adminDetail.body.language.languageStatus).toBe('INACTIVE');
    expect(adminDetail.body.certificate.certificateStatus).toBe('INACTIVE');

    // Deactivate release -> 204 (and idempotent repeat -> 204)
    expect((await request(app).post(`/api/movies/${movie.movieId}/releases/${releaseId}/deactivate`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);
    expect((await request(app).post(`/api/movies/${movie.movieId}/releases/${releaseId}/deactivate`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);

    // Public/customer hides INACTIVE release (404 detail, empty list); ADMIN still sees it
    expect((await request(app).get(`/api/movies/${movie.movieId}/releases/${releaseId}`)).status).toBe(404);
    expect((await request(app).get(`/api/movies/${movie.movieId}/releases`)).body).toEqual([]);
    expect((await request(app).get(`/api/movies/${movie.movieId}/releases`).set('Authorization', `Bearer ${adminToken}`)).body).toHaveLength(1);
  });

  it('enforces PUT immutability of movieDuration, linked inactive retention, and reactivate active checks', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const movie = await seedMovie('Lifecycle Movie', 'ACTIVE');
    const langActive = await seedLanguage('English', 'ACTIVE');
    const langInactive = await seedLanguage('OldLang2', 'INACTIVE');
    const certActive = await seedCertificate('A', 'ACTIVE');
    const certInactive = await seedCertificate('OldCert2', 'INACTIVE');

    const created = await request(app)
      .post(`/api/movies/${movie.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: langActive.languageId, certificateId: certActive.certificateId, movieDuration: 120, releaseDate: '2026-08-01' });
    const releaseId = created.body.movieReleaseId;

    // Changing movieDuration -> 409 CONFLICT
    const diffDuration = await request(app)
      .put(`/api/movies/${movie.movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ movieDuration: 125 });
    expect(diffDuration.status).toBe(409);
    expect(diffDuration.body.code).toBe('CONFLICT');

    // Same movieDuration + new releaseDate -> 200 OK
    const sameDuration = await request(app)
      .put(`/api/movies/${movie.movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ movieDuration: 120, releaseDate: '2026-08-15' });
    expect(sameDuration.status).toBe(200);
    expect(sameDuration.body.releaseDate).toBe('2026-08-15');

    // Linking unassociated INACTIVE language or certificate -> 409 CONFLICT
    expect(
      (await request(app)
        .put(`/api/movies/${movie.movieId}/releases/${releaseId}`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ languageId: langInactive.languageId })).status
    ).toBe(409);
    expect(
      (await request(app)
        .put(`/api/movies/${movie.movieId}/releases/${releaseId}`)
        .set('Authorization', `Bearer ${adminToken}`)
        .send({ certificateId: certInactive.certificateId })).status
    ).toBe(409);

    // Deactivate langActive after it's already linked -> retaining it in PUT still succeeds!
    await request(app).post(`/api/languages/${langActive.languageId}/deactivate`).set('Authorization', `Bearer ${adminToken}`);
    const retainInactive = await request(app)
      .put(`/api/movies/${movie.movieId}/releases/${releaseId}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: langActive.languageId, releaseDate: '2026-08-20' });
    expect(retainInactive.status).toBe(200);
    expect(retainInactive.body.language.languageStatus).toBe('INACTIVE');

    // Deactivate release; reactivating while language is INACTIVE fails with 409 CONFLICT
    await request(app).post(`/api/movies/${movie.movieId}/releases/${releaseId}/deactivate`).set('Authorization', `Bearer ${adminToken}`);
    const reactivateWithInactiveLang = await request(app)
      .post(`/api/movies/${movie.movieId}/releases/${releaseId}/reactivate`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(reactivateWithInactiveLang.status).toBe(409);

    // Reactivate language; if parent movie is INACTIVE, reactivate release fails with 409
    await request(app).post(`/api/languages/${langActive.languageId}/reactivate`).set('Authorization', `Bearer ${adminToken}`);
    await Movie.updateOne({ movieId: movie.movieId }, { $set: { movieStatus: 'INACTIVE' } });
    const reactivateUnderInactiveMovie = await request(app)
      .post(`/api/movies/${movie.movieId}/releases/${releaseId}/reactivate`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(reactivateUnderInactiveMovie.status).toBe(409);

    // Restore parent movie ACTIVE -> reactivate succeeds (and idempotent repeat -> 200)
    await Movie.updateOne({ movieId: movie.movieId }, { $set: { movieStatus: 'ACTIVE' } });
    const reactivateOk = await request(app)
      .post(`/api/movies/${movie.movieId}/releases/${releaseId}/reactivate`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(reactivateOk.status).toBe(200);
    expect(reactivateOk.body.releaseStatus).toBe('ACTIVE');

    const reactivateRepeat = await request(app)
      .post(`/api/movies/${movie.movieId}/releases/${releaseId}/reactivate`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(reactivateRepeat.status).toBe(200);
  });

  it('wires dependencies to metadata delete guards (409) and GET /api/movies languageId/certificateId filters', async () => {
    const adminToken = await seedUserAndLogin('ADMIN');
    const movieA = await seedMovie('Filter Movie A', 'ACTIVE');
    const movieB = await seedMovie('Filter Movie B', 'ACTIVE');
    const lang = await seedLanguage('Malayalam', 'ACTIVE');
    const cert = await seedCertificate('U/A', 'ACTIVE');

    const created = await request(app)
      .post(`/api/movies/${movieA.movieId}/releases`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ languageId: lang.languageId, certificateId: cert.certificateId, movieDuration: 135, releaseDate: '2026-09-01' });
    const releaseId = created.body.movieReleaseId;

    // Metadata deletion blocked while release exists -> 409 CONFLICT
    const delLangBlocked = await request(app)
      .delete(`/api/languages/${lang.languageId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delLangBlocked.status).toBe(409);
    expect(delLangBlocked.body.code).toBe('CONFLICT');

    const delCertBlocked = await request(app)
      .delete(`/api/certificates/${cert.certificateId}`)
      .set('Authorization', `Bearer ${adminToken}`);
    expect(delCertBlocked.status).toBe(409);
    expect(delCertBlocked.body.code).toBe('CONFLICT');

    // GET /api/movies filters by languageId & certificateId -> only movieA matches
    const filterBoth = await request(app).get(`/api/movies?languageId=${lang.languageId}&certificateId=${cert.certificateId}`);
    expect(filterBoth.status).toBe(200);
    expect(filterBoth.body.totalElements).toBe(1);
    expect(filterBoth.body.content.map((m) => m.movieId)).toEqual([movieA.movieId]);

    // Deactivate release -> public filter sees 0, ADMIN still sees movieA!
    await request(app).post(`/api/movies/${movieA.movieId}/releases/${releaseId}/deactivate`).set('Authorization', `Bearer ${adminToken}`);
    expect((await request(app).get(`/api/movies?languageId=${lang.languageId}`)).body.totalElements).toBe(0);
    expect(
      (await request(app).get(`/api/movies?languageId=${lang.languageId}`).set('Authorization', `Bearer ${adminToken}`)).body.totalElements
    ).toBe(1);

    // Confirm movieB not included
    expect(movieB.movieId).not.toBe(movieA.movieId);

    // Delete release -> 204, then language & certificate deletion succeed -> 204
    expect((await request(app).delete(`/api/movies/${movieA.movieId}/releases/${releaseId}`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);
    expect((await request(app).get(`/api/movies/${movieA.movieId}/releases/${releaseId}`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(404);
    expect((await request(app).delete(`/api/languages/${lang.languageId}`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);
    expect((await request(app).delete(`/api/certificates/${cert.certificateId}`).set('Authorization', `Bearer ${adminToken}`)).status).toBe(204);
  });
});
