import { ConflictError, NotFoundError, ServiceUnavailableError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Genre, Projection } from '../metadata/metadata.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { assertCanDeactivateMovie } from '../shows/show.guards.js';
import { Show } from '../shows/show.model.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import { Movie } from './movie.model.js';
import { MoviePoster } from './moviePoster.model.js';
import { MovieProjection } from './movieProjection.model.js';
import { MovieRelease } from './movieRelease.model.js';
import {
  extractYouTubeVideoId,
  normalizeAndDeduplicateTrailers,
  validatePosterUrls,
  validateTrailersAvailable
} from './movie.validation.js';

function escapeRegex(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function toGenreDto(genreDoc) {
  return {
    genreId: genreDoc.genreId,
    genreName: genreDoc.genreName,
    genreStatus: genreDoc.genreStatus
  };
}

function toMovieResponse(movieDoc, genresById, { isAdmin = false } = {}) {
  const mappedGenres = (movieDoc.genreIds || [])
    .map((id) => genresById.get(id))
    .filter(Boolean)
    .filter((genre) => isAdmin || genre.genreStatus === 'ACTIVE')
    .sort((a, b) => a.genreName.localeCompare(b.genreName) || a.genreId - b.genreId)
    .map(toGenreDto);

  return {
    movieId: movieDoc.movieId,
    movieTitle: movieDoc.movieTitle,
    movieDescription: movieDoc.movieDescription ?? null,
    movieStatus: movieDoc.movieStatus,
    posterUrls: [...(movieDoc.posterUrls || [])],
    trailerUrls: [...(movieDoc.trailerUrls || [])],
    genres: mappedGenres,
    createdAt: movieDoc.createdAt.toISOString(),
    updatedAt: movieDoc.updatedAt.toISOString()
  };
}

async function loadGenresMapForMovies(movieDocs) {
  const allGenreIds = [...new Set(movieDocs.flatMap((movie) => movie.genreIds || []))];
  if (allGenreIds.length === 0) {
    return new Map();
  }
  const genreDocs = await Genre.find({ genreId: { $in: allGenreIds } }).lean();
  return new Map(genreDocs.map((genre) => [genre.genreId, genre]));
}

async function resolveGenresOrThrow(genreIds, existingGenreIds = new Set()) {
  if (!genreIds || genreIds.length === 0) {
    return [];
  }

  const found = await Genre.find({ genreId: { $in: genreIds } }).lean();
  if (found.length !== genreIds.length) {
    const foundSet = new Set(found.map((genre) => genre.genreId));
    const missingId = genreIds.find((id) => !foundSet.has(id));
    throw new NotFoundError(`Genre not found with id: ${missingId}`);
  }

  for (const genre of found) {
    if (genre.genreStatus === 'INACTIVE' && !existingGenreIds.has(genre.genreId)) {
      const verb = existingGenreIds.size === 0 ? 'create movie with' : 'associate';
      throw new ConflictError(`Cannot ${verb} inactive genre: ${genre.genreName}`);
    }
  }

  return found;
}

async function normalizeAndValidateTrailers(trailerUrls, youtubeConfig) {
  if (!trailerUrls || trailerUrls.length === 0) {
    return [];
  }
  const normalized = normalizeAndDeduplicateTrailers(trailerUrls);
  const videoIds = normalized.map(extractYouTubeVideoId);
  await validateTrailersAvailable(videoIds, youtubeConfig);
  return normalized;
}

export async function createMovie(payload, mediaConfig = {}) {
  const posterUrls = [...(payload.posterUrls || [])];
  validatePosterUrls(posterUrls, mediaConfig.poster);

  const trailerUrls = await normalizeAndValidateTrailers(payload.trailerUrls, mediaConfig.youtube);
  const resolvedGenres = await resolveGenresOrThrow(payload.genreIds);

  const movieId = await getNextSequence('movies');
  const created = await Movie.create({
    movieId,
    movieTitle: payload.movieTitle,
    movieDescription: payload.movieDescription ?? null,
    movieStatus: 'ACTIVE',
    posterUrls,
    trailerUrls,
    genreIds: resolvedGenres.map((genre) => genre.genreId)
  });

  const genresById = new Map(resolvedGenres.map((genre) => [genre.genreId, genre]));
  return toMovieResponse(created, genresById, { isAdmin: true });
}

export async function getMovieById(movieId, { isAdmin = false } = {}) {
  const movie = await Movie.findOne({ movieId }).lean();
  if (!movie || (!isAdmin && movie.movieStatus !== 'ACTIVE')) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  const genresById = await loadGenresMapForMovies([movie]);
  return toMovieResponse(movie, genresById, { isAdmin });
}

export async function listMovies(query, { isAdmin = false } = {}) {
  const {
    page = 0,
    size = 20,
    status,
    genreId,
    search,
    languageId,
    certificateId,
    projectionId,
    sortBy = 'movieTitle',
    sortDir = 'ASC'
  } = query;

  if (genreId !== undefined) {
    const genre = await Genre.findOne({ genreId }).lean();
    if (!genre || (!isAdmin && genre.genreStatus === 'INACTIVE')) {
      throw new NotFoundError(`Genre not found with id: ${genreId}`);
    }
  }

  const filter = {};
  let constrainedMovieIds = null;

  if (languageId !== undefined || certificateId !== undefined) {
    const releaseFilter = {};
    if (!isAdmin) {
      releaseFilter.releaseStatus = 'ACTIVE';
    }
    if (languageId !== undefined) {
      releaseFilter.languageId = languageId;
    }
    if (certificateId !== undefined) {
      releaseFilter.certificateId = certificateId;
    }
    constrainedMovieIds = await MovieRelease.distinct('movieId', releaseFilter);
    if (constrainedMovieIds.length === 0) {
      return {
        content: [],
        page,
        size,
        totalElements: 0,
        totalPages: 0
      };
    }
  }

  if (projectionId !== undefined) {
    const projectionMovieIds = await MovieProjection.distinct('movieId', { projectionId });
    if (constrainedMovieIds !== null) {
      const projectionSet = new Set(projectionMovieIds);
      constrainedMovieIds = constrainedMovieIds.filter((id) => projectionSet.has(id));
    } else {
      constrainedMovieIds = projectionMovieIds;
    }
    if (constrainedMovieIds.length === 0) {
      return {
        content: [],
        page,
        size,
        totalElements: 0,
        totalPages: 0
      };
    }
  }

  if (constrainedMovieIds !== null) {
    filter.movieId = { $in: constrainedMovieIds };
  }

  if (!isAdmin) {
    filter.movieStatus = 'ACTIVE';
  } else if (status) {
    filter.movieStatus = status;
  }

  if (search) {
    filter.movieTitle = new RegExp(escapeRegex(search), 'i');
  }

  if (genreId !== undefined) {
    filter.genreIds = genreId;
  }

  const dir = sortDir === 'DESC' ? -1 : 1;
  const sortSpec = sortBy === 'movieId' ? { movieId: dir } : { [sortBy]: dir, movieId: 1 };

  const [docs, totalElements] = await Promise.all([
    Movie.find(filter)
      .sort(sortSpec)
      .skip(page * size)
      .limit(size)
      .lean(),
    Movie.countDocuments(filter)
  ]);

  const genresById = await loadGenresMapForMovies(docs);

  return {
    content: docs.map((doc) => toMovieResponse(doc, genresById, { isAdmin })),
    page,
    size,
    totalElements,
    totalPages: totalElements === 0 ? 0 : Math.ceil(totalElements / size)
  };
}

export async function updateMovie(movieId, payload, mediaConfig = {}) {
  const movie = await Movie.findOne({ movieId });
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  if (payload.movieTitle !== undefined) {
    movie.movieTitle = payload.movieTitle;
  }

  if (payload.movieDescription !== undefined) {
    movie.movieDescription = payload.movieDescription;
  }

  if (payload.posterUrls !== undefined) {
    const incomingSet = new Set(payload.posterUrls);
    const existingPosters = await MoviePoster.find({ movieId }).lean();
    const removedPosters = existingPosters.filter((p) => !incomingSet.has(p.posterUrl));
    const cloudinaryIdsToDelete = removedPosters
      .map((p) => p.cloudinaryPublicId)
      .filter((id) => id && id.trim().length > 0);

    if (
      cloudinaryIdsToDelete.length > 0 &&
      (!mediaConfig.cloudinaryClient || !mediaConfig.cloudinaryClient.isEnabled())
    ) {
      throw new ServiceUnavailableError('Cloudinary poster storage integration is disabled');
    }

    const existingSet = new Set(movie.posterUrls || []);
    const newlyAdded = payload.posterUrls.filter((url) => !existingSet.has(url));
    validatePosterUrls(newlyAdded, mediaConfig.poster);

    if (removedPosters.length > 0) {
      await MoviePoster.deleteMany({
        movieId,
        posterId: { $in: removedPosters.map((p) => p.posterId) }
      });
      for (const publicId of cloudinaryIdsToDelete) {
        try {
          await mediaConfig.cloudinaryClient.deleteImage(publicId);
        } catch {
          // Best-effort asset cleanup after DB update
        }
      }
    }

    movie.posterUrls = [...payload.posterUrls];
  }

  if (payload.trailerUrls !== undefined) {
    if (payload.trailerUrls.length === 0) {
      movie.trailerUrls = [];
    } else {
      movie.trailerUrls = await normalizeAndValidateTrailers(payload.trailerUrls, mediaConfig.youtube);
    }
  }

  if (payload.genreIds !== undefined) {
    if (payload.genreIds.length === 0) {
      movie.genreIds = [];
    } else {
      const existingGenreIds = new Set(movie.genreIds || []);
      const resolved = await resolveGenresOrThrow(payload.genreIds, existingGenreIds);
      movie.genreIds = resolved.map((genre) => genre.genreId);
    }
  }

  const updated = await movie.save();
  const genresById = await loadGenresMapForMovies([updated]);
  return toMovieResponse(updated, genresById, { isAdmin: true });
}

function getCurrentIstDateString() {
  return new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
}

export async function deleteMovie(movieId, mediaConfig = {}) {
  const movie = await Movie.findOne({ movieId }).lean();
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  const [hasReleases, hasShows, hasSchedules] = await Promise.all([
    MovieRelease.exists({ movieId }),
    Show.exists({ movieId }),
    Schedule.exists({ 'movieReleases.movieId': movieId })
  ]);

  if (hasReleases || hasShows || hasSchedules) {
    throw new ConflictError(
      `Cannot delete movie with id ${movieId} because releases, schedules, or shows reference it`
    );
  }

  const posterDocs = await MoviePoster.find({ movieId }).lean();
  const cloudinaryIdsToDelete = posterDocs
    .map((p) => p.cloudinaryPublicId)
    .filter((id) => typeof id === 'string' && id.trim().length > 0);

  if (
    cloudinaryIdsToDelete.length > 0 &&
    (!mediaConfig.cloudinaryClient || !mediaConfig.cloudinaryClient.isEnabled())
  ) {
    throw new ServiceUnavailableError('Cloudinary poster storage integration is disabled');
  }

  await Promise.all([
    MovieProjection.deleteMany({ movieId }),
    MoviePoster.deleteMany({ movieId }),
    Movie.deleteOne({ movieId })
  ]);

  for (const publicId of cloudinaryIdsToDelete) {
    try {
      await mediaConfig.cloudinaryClient.deleteImage(publicId);
    } catch {
      // Best-effort asset cleanup after DB deletion
    }
  }
}

export async function deactivateMovie(movieId) {
  const movie = await Movie.findOne({ movieId });
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  if (movie.movieStatus === 'INACTIVE') {
    return;
  }

  await assertCanDeactivateMovie(movieId);

  movie.movieStatus = 'INACTIVE';
  await movie.save();

  await MovieRelease.updateMany(
    { movieId, releaseStatus: 'ACTIVE' },
    { $set: { releaseStatus: 'INACTIVE' } }
  );
}

export async function reactivateMovie(movieId) {
  const movie = await Movie.findOne({ movieId });
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  movie.movieStatus = 'ACTIVE';
  const saved = await movie.save();
  const genresById = await loadGenresMapForMovies([saved]);
  return toMovieResponse(saved, genresById, { isAdmin: true });
}

export async function getMovieShowsGroupedByTheatre(
  movieId,
  query = {},
  { isAdmin = false } = {}
) {
  const { city, date, showDate, page = 0, size = 10 } = query;

  const movie = await Movie.findOne({ movieId }).lean();
  if (!movie || (!isAdmin && movie.movieStatus !== 'ACTIVE')) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  const effectiveDate = date ?? showDate ?? getCurrentIstDateString();
  const showFilter = { movieId, showDate: effectiveDate };
  if (!isAdmin) {
    showFilter.showStatus = 'SCHEDULED';
  }

  const candidateShows = await Show.find(showFilter).lean();
  if (candidateShows.length === 0) {
    return {
      content: [],
      page,
      size,
      totalElements: 0,
      totalPages: 0
    };
  }

  const auditoriumIds = [...new Set(candidateShows.map((s) => s.auditoriumId))];
  const scheduleIds = [...new Set(candidateShows.map((s) => s.scheduleId))];
  const releaseIds = [...new Set(candidateShows.map((s) => s.movieReleaseId))];
  const projectionIds = [...new Set(candidateShows.map((s) => s.projectionId))];

  const [auditoriums, schedules, releases, projections] = await Promise.all([
    Auditorium.find({ auditoriumId: { $in: auditoriumIds } }).lean(),
    Schedule.find({ scheduleId: { $in: scheduleIds } }).lean(),
    MovieRelease.find({ movieId, movieReleaseId: { $in: releaseIds } }).lean(),
    Projection.find({ projectionId: { $in: projectionIds } }).lean()
  ]);

  const auditoriumById = new Map(auditoriums.map((a) => [a.auditoriumId, a]));
  const scheduleById = new Map(schedules.map((s) => [s.scheduleId, s]));
  const releaseById = new Map(releases.map((r) => [r.movieReleaseId, r]));
  const projectionById = new Map(projections.map((p) => [p.projectionId, p]));

  const theatreIds = [...new Set(auditoriums.map((a) => a.theatreId))];
  const theatres =
    theatreIds.length > 0
      ? await Theatre.find({ theatreId: { $in: theatreIds } }).lean()
      : [];
  const theatreById = new Map(theatres.map((t) => [t.theatreId, t]));

  const normalizedCity = city ? city.toLowerCase() : null;
  const showsByTheatre = new Map();

  for (const show of candidateShows) {
    const auditorium = auditoriumById.get(show.auditoriumId);
    const schedule = scheduleById.get(show.scheduleId);
    const release = releaseById.get(show.movieReleaseId);
    const projection = projectionById.get(show.projectionId);
    const theatre = auditorium ? theatreById.get(auditorium.theatreId) : null;

    if (!auditorium || !schedule || !release || !projection || !theatre) {
      continue;
    }

    if (!isAdmin) {
      if (
        show.showStatus !== 'SCHEDULED' ||
        auditorium.auditoriumStatus !== 'ACTIVE' ||
        theatre.theatreStatus !== 'ACTIVE' ||
        schedule.scheduleStatus !== 'ACTIVE' ||
        release.releaseStatus !== 'ACTIVE'
      ) {
        continue;
      }
    }

    if (normalizedCity && (theatre.city || '').trim().toLowerCase() !== normalizedCity) {
      continue;
    }

    if (!showsByTheatre.has(theatre.theatreId)) {
      showsByTheatre.set(theatre.theatreId, {
        theatre,
        items: []
      });
    }

    showsByTheatre.get(theatre.theatreId).items.push({
      showId: show.showId,
      auditoriumId: auditorium.auditoriumId,
      auditoriumName: auditorium.auditoriumName,
      projectionId: projection.projectionId,
      projectionFormat: projection.projectionName,
      showDate: show.showDate,
      showStartTime: show.showStartTime,
      showStatus: show.showStatus
    });
  }

  const orderedTheatreIds = [...showsByTheatre.keys()].sort((a, b) => a - b);
  const totalElements = orderedTheatreIds.length;
  const totalPages = totalElements === 0 ? 0 : Math.ceil(totalElements / size);
  const pagedTheatreIds = orderedTheatreIds.slice(page * size, page * size + size);

  const content = pagedTheatreIds.map((tId) => {
    const { theatre, items } = showsByTheatre.get(tId);
    items.sort(
      (a, b) => a.showStartTime.localeCompare(b.showStartTime) || a.showId - b.showId
    );
    return {
      theatreId: theatre.theatreId,
      theatreName: theatre.theatreName,
      city: theatre.city,
      locality: theatre.locality,
      addressLine: theatre.addressLine,
      shows: items
    };
  });

  return {
    content,
    page,
    size,
    totalElements,
    totalPages
  };
}
