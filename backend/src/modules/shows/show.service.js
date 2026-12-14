import {
  ConflictError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Projection } from '../metadata/metadata.model.js';
import { Movie } from '../movies/movie.model.js';
import { MovieProjection } from '../movies/movieProjection.model.js';
import { MovieRelease } from '../movies/movieRelease.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Section } from '../theatres/section.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import {
  assertActiveHostOwner,
  validateOwnershipOrThrow
} from '../theatres/theatreHierarchy.helpers.js';
import { Show } from './show.model.js';
import {
  assertNoActiveHoldsForShow,
  releaseHoldsForShowIds
} from './show.guards.js';
import {
  buildShowInventoryResponse,
  deprovisionInventoryForShow,
  provisionInventoryForShow,
  rebuildInventoryForShow
} from './showInventory.service.js';

function getCurrentIstDateTime() {
  const ist = new Date(Date.now() + 330 * 60 * 1000);
  const date = ist.toISOString().slice(0, 10);
  const time = ist.toISOString().slice(11, 19);
  return { date, time, ms: ist.getTime() };
}

function toShowStartMs(showDate, showStartTime) {
  return Date.parse(`${showDate}T${showStartTime}Z`);
}

function addDays(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function toShowResponse(doc) {
  return {
    showId: doc.showId,
    scheduleId: doc.scheduleId,
    movieId: doc.movieId,
    movieReleaseId: doc.movieReleaseId,
    auditoriumId: doc.auditoriumId,
    projectionId: doc.projectionId,
    showDate: doc.showDate,
    showStartTime: doc.showStartTime,
    showStatus: doc.showStatus,
    cancellationReason: doc.cancellationReason ?? null,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

async function findShowDocOrThrow(showId) {
  const show = await Show.findOne({ showId });
  if (!show) {
    throw new NotFoundError(`Show not found with id: ${showId}`);
  }
  return show;
}

function canManageTheatre(theatre, userId, role) {
  if (!theatre) return false;
  if (role === 'ADMIN') return true;
  return role === 'HOST' && theatre.ownerUserId === userId && theatre.theatreStatus !== 'DELETED';
}

async function isShowPubliclyVisible(show, schedule, theatre) {
  if (show.showStatus !== 'SCHEDULED') {
    return false;
  }
  if (!schedule || schedule.scheduleStatus !== 'ACTIVE') {
    return false;
  }
  if (!theatre || theatre.theatreStatus !== 'ACTIVE') {
    return false;
  }

  const [auditorium, movie, release, projection] = await Promise.all([
    Auditorium.findOne({ auditoriumId: show.auditoriumId }).lean(),
    Movie.findOne({ movieId: show.movieId }).lean(),
    MovieRelease.findOne({ movieId: show.movieId, movieReleaseId: show.movieReleaseId }).lean(),
    Projection.findOne({ projectionId: show.projectionId }).lean()
  ]);

  return Boolean(
    auditorium &&
      auditorium.auditoriumStatus === 'ACTIVE' &&
      movie &&
      movie.movieStatus === 'ACTIVE' &&
      release &&
      release.releaseStatus === 'ACTIVE' &&
      projection &&
      projection.projectionStatus === 'ACTIVE'
  );
}

async function validateShowConfiguration({
  scheduleId,
  auditoriumId,
  movieId,
  movieReleaseId,
  projectionId,
  existingProjectionId,
  targetStatus,
  showDate,
  authUserId,
  isAdmin
}) {
  const schedule = await Schedule.findOne({ scheduleId }).lean();
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${scheduleId} not found`);
  }
  if (schedule.scheduleStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot schedule show for schedule ${scheduleId} with status: ${schedule.scheduleStatus}`
    );
  }

  const theatre = await Theatre.findOne({ theatreId: schedule.theatreId }).lean();
  if (!theatre || (!isAdmin && theatre.theatreStatus === 'DELETED')) {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  if (theatre.theatreStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot schedule show for inactive theatre: ${schedule.theatreId}`);
  }
  await assertActiveHostOwner(theatre.ownerUserId, 'schedule show');

  const auditorium = await Auditorium.findOne({ auditoriumId }).lean();
  if (!auditorium) {
    throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
  }
  if (auditorium.theatreId !== schedule.theatreId) {
    throw new ValidationError(
      `Auditorium ${auditoriumId} belongs to theatre ${auditorium.theatreId}, but schedule belongs to theatre ${schedule.theatreId}`
    );
  }
  if (auditorium.auditoriumStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot schedule show for inactive auditorium: ${auditoriumId}`);
  }

  const movie = await Movie.findOne({ movieId }).lean();
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }
  if (movie.movieStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot schedule show for inactive movie: ${movieId}`);
  }

  const release = await MovieRelease.findOne({ movieId, movieReleaseId }).lean();
  if (!release) {
    throw new NotFoundError(`Movie release not found with id (${movieId}, ${movieReleaseId})`);
  }
  if (release.releaseStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot schedule show for inactive movie release: (${movieId}, ${movieReleaseId})`
    );
  }

  const releaseScheduled = (schedule.movieReleases || []).some(
    (ref) => ref.movieId === movieId && ref.movieReleaseId === movieReleaseId
  );
  if (!releaseScheduled) {
    throw new ValidationError(
      `Movie release (movieId=${movieId}, movieReleaseId=${movieReleaseId}) is not programmed in schedule ${scheduleId}`
    );
  }

  const projection = await Projection.findOne({ projectionId }).lean();
  if (!projection) {
    throw new NotFoundError(`Projection not found with id: ${projectionId}`);
  }
  const supported = await MovieProjection.exists({ movieId, projectionId });
  if (!supported) {
    throw new ValidationError(
      `Movie with id ${movieId} does not support projection format with id ${projectionId}`
    );
  }
  if (targetStatus === 'SCHEDULED' || projectionId !== existingProjectionId) {
    if (projection.projectionStatus !== 'ACTIVE') {
      throw new ConflictError(`Cannot schedule show with inactive projection: ${projectionId}`);
    }
  }

  if (showDate < schedule.fromDate || showDate > schedule.toDate) {
    throw new ValidationError(
      `Show date ${showDate} is outside the parent schedule window [${schedule.fromDate} to ${schedule.toDate}]`
    );
  }

  return release;
}

async function assertNoShowTimeConflict({
  excludeShowId = null,
  auditoriumId,
  showDate,
  showStartTime,
  durationMinutes
}) {
  const candidateStartMs = toShowStartMs(showDate, showStartTime);
  const candidateEndMs = candidateStartMs + durationMinutes * 60 * 1000;
  const endDate = new Date(candidateEndMs).toISOString().slice(0, 10);
  const fromDate = addDays(showDate, -1);

  const existingShows = await Show.find({
    auditoriumId,
    showStatus: 'SCHEDULED',
    showDate: { $gte: fromDate, $lte: endDate }
  }).lean();

  const durationCache = new Map();
  for (const existing of existingShows) {
    if (excludeShowId !== null && existing.showId === excludeShowId) {
      continue;
    }
    const key = `${existing.movieId}:${existing.movieReleaseId}`;
    let existingDuration = durationCache.get(key);
    if (existingDuration === undefined) {
      const rel = await MovieRelease.findOne({
        movieId: existing.movieId,
        movieReleaseId: existing.movieReleaseId
      }).lean();
      if (!rel || !rel.movieDuration || rel.movieDuration <= 0) {
        throw new ConflictError('Existing show release duration is unavailable');
      }
      existingDuration = rel.movieDuration;
      durationCache.set(key, existingDuration);
    }

    const existStartMs = toShowStartMs(existing.showDate, existing.showStartTime);
    const existEndMs = existStartMs + existingDuration * 60 * 1000;

    if (candidateStartMs < existEndMs && existStartMs < candidateEndMs) {
      throw new ConflictError(
        `Show time conflicts with an existing show (id: ${existing.showId}) in auditorium with id ${auditoriumId} on ${showDate}`
      );
    }
  }
}

async function assertAuditoriumHasSeats(auditoriumId) {
  const sections = await Section.find({
    auditoriumId,
    sectionStatus: { $ne: 'DELETED' }
  })
    .select('sectionId')
    .lean();
  const sectionIds = sections.map((s) => s.sectionId);
  const seatCount =
    sectionIds.length > 0
      ? await Seat.countDocuments({
          sectionId: { $in: sectionIds },
          seatStatus: { $ne: 'DELETED' }
        })
      : 0;
  if (seatCount === 0) {
    throw new ConflictError(
      `Cannot provision inventory for show: auditorium ${auditoriumId} has no physical seats`
    );
  }
}

export async function createShow(payload, authUserId, { isAdmin = false } = {}) {
  if (!payload.scheduleId) {
    throw new ValidationError('Schedule ID is required');
  }

  const release = await validateShowConfiguration({
    scheduleId: payload.scheduleId,
    auditoriumId: payload.auditoriumId,
    movieId: payload.movieId,
    movieReleaseId: payload.movieReleaseId,
    projectionId: payload.projectionId,
    existingProjectionId: null,
    targetStatus: 'SCHEDULED',
    showDate: payload.showDate,
    authUserId,
    isAdmin
  });

  await assertNoShowTimeConflict({
    auditoriumId: payload.auditoriumId,
    showDate: payload.showDate,
    showStartTime: payload.showStartTime,
    durationMinutes: release.movieDuration
  });

  const now = getCurrentIstDateTime();
  if (toShowStartMs(payload.showDate, payload.showStartTime) <= now.ms) {
    throw new ValidationError(
      `Show start time (${payload.showDate}T${payload.showStartTime}) must be in the future`
    );
  }

  await assertAuditoriumHasSeats(payload.auditoriumId);

  const showId = await getNextSequence('shows');
  const created = await Show.create({
    showId,
    scheduleId: payload.scheduleId,
    movieId: payload.movieId,
    movieReleaseId: payload.movieReleaseId,
    auditoriumId: payload.auditoriumId,
    projectionId: payload.projectionId,
    showDate: payload.showDate,
    showStartTime: payload.showStartTime,
    showStatus: 'SCHEDULED',
    cancellationReason: null
  });

  try {
    await provisionInventoryForShow(created.showId, created.auditoriumId);
  } catch (err) {
    await Show.deleteOne({ showId: created.showId });
    throw err;
  }

  return toShowResponse(created);
}

export async function getShowById(showId, { userId, role } = {}) {
  const show = await Show.findOne({ showId }).lean();
  if (!show) {
    throw new NotFoundError(`Show not found with id: ${showId}`);
  }
  const schedule = await Schedule.findOne({ scheduleId: show.scheduleId }).lean();
  const theatre = schedule
    ? await Theatre.findOne({ theatreId: schedule.theatreId }).lean()
    : null;

  if (!canManageTheatre(theatre, userId, role)) {
    const visible = await isShowPubliclyVisible(show, schedule, theatre);
    if (!visible) {
      throw new NotFoundError(`Show not found with id: ${showId}`);
    }
  }
  return toShowResponse(show);
}

export async function getShowsBySchedule(scheduleId, { userId, role } = {}) {
  const schedule = await Schedule.findOne({ scheduleId }).lean();
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${scheduleId} not found`);
  }
  const theatre = await Theatre.findOne({ theatreId: schedule.theatreId }).lean();
  const shows = await Show.find({ scheduleId }).sort({ showId: 1 }).lean();

  if (canManageTheatre(theatre, userId, role)) {
    return shows.map(toShowResponse);
  }

  if (schedule.scheduleStatus !== 'ACTIVE' || !theatre || theatre.theatreStatus !== 'ACTIVE') {
    return [];
  }

  const visibleShows = [];
  for (const show of shows) {
    if (await isShowPubliclyVisible(show, schedule, theatre)) {
      visibleShows.push(toShowResponse(show));
    }
  }
  return visibleShows;
}

export async function getShowInventory(showId, caller) {
  const show = await getShowById(showId, caller);
  return buildShowInventoryResponse(show);
}

export async function updateShow(showId, payload, authUserId, { isAdmin = false } = {}) {
  const show = await findShowDocOrThrow(showId);

  if (show.showStatus === 'CANCELLED') {
    throw new ConflictError(`Cannot update show ${showId} because it is CANCELLED`);
  }
  if (show.showStatus === 'COMPLETED') {
    throw new ConflictError(`Cannot update show ${showId} because it is COMPLETED`);
  }
  await assertNoActiveHoldsForShow(showId, 'modify');
  if (payload.showStatus === 'CANCELLED') {
    throw new ConflictError(
      'Cannot cancel show via update endpoint; use POST /api/shows/{showId}/cancel with a cancellation reason'
    );
  }
  if (payload.showStatus === 'COMPLETED') {
    throw new ConflictError(
      'Cannot transition show to COMPLETED via update; completion is handled automatically'
    );
  }

  // Verify caller owns current show's theatre as well as target theatre
  const curSched = await Schedule.findOne({ scheduleId: show.scheduleId }).lean();
  if (curSched) {
    const curTheatre = await Theatre.findOne({ theatreId: curSched.theatreId }).lean();
    if (curTheatre) {
      validateOwnershipOrThrow(curTheatre, authUserId, isAdmin);
    }
  }

  const release = await validateShowConfiguration({
    scheduleId: payload.scheduleId,
    auditoriumId: payload.auditoriumId,
    movieId: payload.movieId,
    movieReleaseId: payload.movieReleaseId,
    projectionId: payload.projectionId,
    existingProjectionId: show.projectionId,
    targetStatus: payload.showStatus,
    showDate: payload.showDate,
    authUserId,
    isAdmin
  });

  await assertNoShowTimeConflict({
    excludeShowId: showId,
    auditoriumId: payload.auditoriumId,
    showDate: payload.showDate,
    showStartTime: payload.showStartTime,
    durationMinutes: release.movieDuration
  });

  const now = getCurrentIstDateTime();
  if (toShowStartMs(payload.showDate, payload.showStartTime) <= now.ms) {
    throw new ValidationError(
      `Show start time (${payload.showDate}T${payload.showStartTime}) must be in the future`
    );
  }

  if (show.auditoriumId !== payload.auditoriumId) {
    await rebuildInventoryForShow(showId, payload.auditoriumId);
  }

  show.scheduleId = payload.scheduleId;
  show.movieId = payload.movieId;
  show.movieReleaseId = payload.movieReleaseId;
  show.auditoriumId = payload.auditoriumId;
  show.projectionId = payload.projectionId;
  show.showDate = payload.showDate;
  show.showStartTime = payload.showStartTime;
  show.showStatus = payload.showStatus;

  const saved = await show.save();
  return toShowResponse(saved);
}

export async function cancelShow(
  showId,
  cancellationReason,
  authUserId,
  { isAdmin = false } = {}
) {
  const show = await findShowDocOrThrow(showId);
  const schedule = await Schedule.findOne({ scheduleId: show.scheduleId }).lean();
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${show.scheduleId} not found`);
  }
  const theatre = await Theatre.findOne({ theatreId: schedule.theatreId }).lean();
  if (!theatre || (!isAdmin && theatre.theatreStatus === 'DELETED')) {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (show.showStatus === 'COMPLETED') {
    throw new ConflictError(`Cannot cancel show ${showId} because it is COMPLETED`);
  }
  if (show.showStatus === 'CANCELLED') {
    return toShowResponse(show);
  }

  await releaseHoldsForShowIds([showId]);
  show.showStatus = 'CANCELLED';
  show.cancellationReason = cancellationReason;
  const saved = await show.save();
  return toShowResponse(saved);
}

export async function deleteShow(showId, authUserId, { isAdmin = false } = {}) {
  const show = await findShowDocOrThrow(showId);
  const schedule = await Schedule.findOne({ scheduleId: show.scheduleId }).lean();
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${show.scheduleId} not found`);
  }
  const theatre = await Theatre.findOne({ theatreId: schedule.theatreId }).lean();
  if (!theatre || (!isAdmin && theatre.theatreStatus === 'DELETED')) {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  await assertNoActiveHoldsForShow(showId, 'delete');
  await deprovisionInventoryForShow(showId);
  await Show.deleteOne({ showId });
}
