import { ConflictError, NotFoundError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Certificate, Language } from '../metadata/metadata.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { Show } from '../shows/show.model.js';
import { assertCanDeactivateMovieRelease } from '../shows/show.guards.js';
import { Movie } from './movie.model.js';
import { MovieRelease } from './movieRelease.model.js';

function toLanguageDto(langDoc) {
  return {
    languageId: langDoc.languageId,
    languageName: langDoc.languageName,
    languageStatus: langDoc.languageStatus
  };
}

function toCertificateDto(certDoc) {
  return {
    certificateId: certDoc.certificateId,
    certificateSymbol: certDoc.certificateSymbol,
    certificateDescription: certDoc.certificateDescription ?? null,
    certificateStatus: certDoc.certificateStatus
  };
}

function toReleaseResponse(releaseDoc, langDoc, certDoc, { isAdmin = false } = {}) {
  const response = {
    movieId: releaseDoc.movieId,
    movieReleaseId: releaseDoc.movieReleaseId,
    releaseStatus: releaseDoc.releaseStatus,
    movieDuration: releaseDoc.movieDuration,
    releaseDate: releaseDoc.releaseDate,
    createdAt: releaseDoc.createdAt.toISOString(),
    updatedAt: releaseDoc.updatedAt.toISOString()
  };

  if (langDoc && (isAdmin || langDoc.languageStatus === 'ACTIVE')) {
    response.language = toLanguageDto(langDoc);
  }

  if (certDoc && (isAdmin || certDoc.certificateStatus === 'ACTIVE')) {
    response.certificate = toCertificateDto(certDoc);
  }

  return response;
}

async function ensureMovieExists(movieId) {
  const movie = await Movie.findOne({ movieId }).lean();
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }
  return movie;
}

async function loadLanguagesAndCertificates(releaseDocs) {
  const languageIds = [...new Set(releaseDocs.map((r) => r.languageId))];
  const certificateIds = [...new Set(releaseDocs.map((r) => r.certificateId))];

  const [languages, certificates] = await Promise.all([
    languageIds.length > 0 ? Language.find({ languageId: { $in: languageIds } }).lean() : [],
    certificateIds.length > 0 ? Certificate.find({ certificateId: { $in: certificateIds } }).lean() : []
  ]);

  return {
    langMap: new Map(languages.map((l) => [l.languageId, l])),
    certMap: new Map(certificates.map((c) => [c.certificateId, c]))
  };
}

export async function createMovieRelease(movieId, payload, { isAdmin = false } = {}) {
  const movie = await ensureMovieExists(movieId);
  if (movie.movieStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot create movie release: parent movie ${movieId} is ${movie.movieStatus}`);
  }

  const [language, certificate] = await Promise.all([
    Language.findOne({ languageId: payload.languageId }).lean(),
    Certificate.findOne({ certificateId: payload.certificateId }).lean()
  ]);

  if (!language) {
    throw new NotFoundError(`Language not found with id: ${payload.languageId}`);
  }
  if (language.languageStatus === 'INACTIVE') {
    throw new ConflictError(`Cannot create movie release with inactive language: ${language.languageName}`);
  }

  if (!certificate) {
    throw new NotFoundError(`Certificate not found with id: ${payload.certificateId}`);
  }
  if (certificate.certificateStatus === 'INACTIVE') {
    throw new ConflictError(`Cannot create movie release with inactive certificate: ${certificate.certificateSymbol}`);
  }

  const nextReleaseId = await getNextSequence(`movie_releases:${movieId}`);
  try {
    const created = await MovieRelease.create({
      movieId,
      movieReleaseId: nextReleaseId,
      languageId: language.languageId,
      certificateId: certificate.certificateId,
      releaseStatus: 'ACTIVE',
      movieDuration: payload.movieDuration,
      releaseDate: payload.releaseDate
    });
    return toReleaseResponse(created, language, certificate, { isAdmin });
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(`Movie release already exists with id (${movieId}, ${nextReleaseId})`);
    }
    throw err;
  }
}

export async function getMovieRelease(movieId, releaseId, { isAdmin = false } = {}) {
  await ensureMovieExists(movieId);

  const release = await MovieRelease.findOne({ movieId, movieReleaseId: releaseId }).lean();
  if (!release || (!isAdmin && release.releaseStatus === 'INACTIVE')) {
    throw new NotFoundError(`Movie release not found with id (${movieId}, ${releaseId})`);
  }

  const [language, certificate] = await Promise.all([
    Language.findOne({ languageId: release.languageId }).lean(),
    Certificate.findOne({ certificateId: release.certificateId }).lean()
  ]);

  return toReleaseResponse(release, language, certificate, { isAdmin });
}

export async function listMovieReleases(movieId, { isAdmin = false } = {}) {
  await ensureMovieExists(movieId);

  const filter = isAdmin ? { movieId } : { movieId, releaseStatus: 'ACTIVE' };
  const releases = await MovieRelease.find(filter).sort({ movieReleaseId: 1 }).lean();

  const { langMap, certMap } = await loadLanguagesAndCertificates(releases);
  return releases.map((release) =>
    toReleaseResponse(release, langMap.get(release.languageId), certMap.get(release.certificateId), { isAdmin })
  );
}

export async function updateMovieRelease(movieId, releaseId, payload, { isAdmin = false } = {}) {
  await ensureMovieExists(movieId);

  const release = await MovieRelease.findOne({ movieId, movieReleaseId: releaseId });
  if (!release) {
    throw new NotFoundError(`Movie release not found with id (${movieId}, ${releaseId})`);
  }

  if (payload.languageId !== undefined) {
    const language = await Language.findOne({ languageId: payload.languageId }).lean();
    if (!language) {
      throw new NotFoundError(`Language not found with id: ${payload.languageId}`);
    }
    if (language.languageStatus === 'INACTIVE' && release.languageId !== language.languageId) {
      throw new ConflictError(`Cannot associate inactive language: ${language.languageName}`);
    }
    release.languageId = language.languageId;
  }

  if (payload.certificateId !== undefined) {
    const certificate = await Certificate.findOne({ certificateId: payload.certificateId }).lean();
    if (!certificate) {
      throw new NotFoundError(`Certificate not found with id: ${payload.certificateId}`);
    }
    if (certificate.certificateStatus === 'INACTIVE' && release.certificateId !== certificate.certificateId) {
      throw new ConflictError(`Cannot associate inactive certificate: ${certificate.certificateSymbol}`);
    }
    release.certificateId = certificate.certificateId;
  }

  if (payload.movieDuration !== undefined && payload.movieDuration !== release.movieDuration) {
    throw new ConflictError(
      `Movie duration is immutable once created. Current duration: ${release.movieDuration}, Requested: ${payload.movieDuration}`
    );
  }

  if (payload.releaseDate !== undefined) {
    release.releaseDate = payload.releaseDate;
  }

  const updated = await release.save();
  const [language, certificate] = await Promise.all([
    Language.findOne({ languageId: updated.languageId }).lean(),
    Certificate.findOne({ certificateId: updated.certificateId }).lean()
  ]);

  return toReleaseResponse(updated, language, certificate, { isAdmin });
}

export async function deactivateMovieRelease(movieId, releaseId) {
  await ensureMovieExists(movieId);

  const release = await MovieRelease.findOne({ movieId, movieReleaseId: releaseId });
  if (!release) {
    throw new NotFoundError(`Movie release not found with id (${movieId}, ${releaseId})`);
  }

  if (release.releaseStatus === 'INACTIVE') {
    return;
  }

  await assertCanDeactivateMovieRelease(movieId, releaseId);
  release.releaseStatus = 'INACTIVE';
  await release.save();
}

export async function reactivateMovieRelease(movieId, releaseId, { isAdmin = true } = {}) {
  const movie = await ensureMovieExists(movieId);
  if (movie.movieStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot reactivate movie release (${movieId}, ${releaseId}): parent movie is ${movie.movieStatus}`
    );
  }

  const release = await MovieRelease.findOne({ movieId, movieReleaseId: releaseId });
  if (!release) {
    throw new NotFoundError(`Movie release not found with id (${movieId}, ${releaseId})`);
  }

  const [language, certificate] = await Promise.all([
    Language.findOne({ languageId: release.languageId }).lean(),
    Certificate.findOne({ certificateId: release.certificateId }).lean()
  ]);

  if (release.releaseStatus === 'ACTIVE') {
    return toReleaseResponse(release, language, certificate, { isAdmin });
  }

  if (!language) {
    throw new ConflictError(
      `Cannot reactivate movie release (${movieId}, ${releaseId}): associated language is missing`
    );
  }
  if (language.languageStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot reactivate movie release (${movieId}, ${releaseId}): associated language is ${language.languageStatus}`
    );
  }

  if (!certificate) {
    throw new ConflictError(
      `Cannot reactivate movie release (${movieId}, ${releaseId}): associated certificate is missing`
    );
  }
  if (certificate.certificateStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot reactivate movie release (${movieId}, ${releaseId}): associated certificate is ${certificate.certificateStatus}`
    );
  }

  release.releaseStatus = 'ACTIVE';
  const saved = await release.save();
  return toReleaseResponse(saved, language, certificate, { isAdmin });
}

export async function deleteMovieRelease(movieId, releaseId) {
  await ensureMovieExists(movieId);

  const release = await MovieRelease.findOne({ movieId, movieReleaseId: releaseId }).lean();
  if (!release) {
    throw new NotFoundError(`Movie release not found with id (${movieId}, ${releaseId})`);
  }

  const inSchedule = await Schedule.exists({
    movieReleases: { $elemMatch: { movieId, movieReleaseId: releaseId } }
  });
  const inShow = await Show.exists({ movieId, movieReleaseId: releaseId });
  if (inSchedule || inShow) {
    throw new ConflictError(
      `Cannot delete movie release (${movieId}, ${releaseId}) because existing schedules or shows reference it`
    );
  }
  await MovieRelease.deleteOne({ movieId, movieReleaseId: releaseId });
}
