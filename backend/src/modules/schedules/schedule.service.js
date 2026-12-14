import {
  ConflictError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Movie } from '../movies/movie.model.js';
import { MovieRelease } from '../movies/movieRelease.model.js';
import { Show } from '../shows/show.model.js';
import { releaseHoldsForShowIds } from '../shows/show.guards.js';
import { ShowInventory } from '../shows/showInventory.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import {
  assertActiveHostOwner,
  assertParentTheatreActive,
  findTheatreOrThrow,
  validateOwnershipOrThrow
} from '../theatres/theatreHierarchy.helpers.js';
import { Schedule } from './schedule.model.js';

function getCurrentIstDate() {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Kolkata',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(new Date());
}

function addDays(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function getDayOfWeek(dateStr) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d)).getUTCDay(); // 5 = Friday
}

function validateScheduleDatesOrThrow(fromDate, toDate, bookingStartDate) {
  if (getDayOfWeek(fromDate) !== 5) {
    throw new ValidationError('Schedule fromDate must be a Friday');
  }
  if (toDate !== addDays(fromDate, 6)) {
    throw new ValidationError('Schedule toDate must be exactly 6 days after fromDate (Thursday)');
  }
  if (bookingStartDate > fromDate) {
    throw new ValidationError('bookingStartDate cannot be after fromDate');
  }
  if (bookingStartDate < addDays(fromDate, -7)) {
    throw new ValidationError('bookingStartDate cannot be earlier than 7 days before fromDate');
  }
}

function toScheduleResponse(doc) {
  return {
    scheduleId: doc.scheduleId,
    theatreId: doc.theatreId,
    fromDate: doc.fromDate,
    toDate: doc.toDate,
    bookingStartDate: doc.bookingStartDate,
    scheduleStatus: doc.scheduleStatus,
    movieReleases: (doc.movieReleases || []).map((ref) => ({
      movieId: ref.movieId,
      movieReleaseId: ref.movieReleaseId
    })),
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

async function findScheduleDocOrThrow(scheduleId) {
  const schedule = await Schedule.findOne({ scheduleId });
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${scheduleId} not found`);
  }
  return schedule;
}

function canManageTheatre(theatre, userId, role) {
  if (role === 'ADMIN') {
    return true;
  }
  return (
    role === 'HOST' &&
    theatre.ownerUserId === userId &&
    theatre.theatreStatus !== 'DELETED'
  );
}

async function resolveVisibleSchedule(scheduleId, { userId, role } = {}) {
  const schedule = await Schedule.findOne({ scheduleId }).lean();
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${scheduleId} not found`);
  }

  const theatre = await Theatre.findOne({ theatreId: schedule.theatreId }).lean();
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }

  if (canManageTheatre(theatre, userId, role)) {
    return schedule;
  }

  if (theatre.theatreStatus !== 'ACTIVE' || schedule.scheduleStatus !== 'ACTIVE') {
    throw new NotFoundError(`Schedule with id ${scheduleId} not found`);
  }
  return schedule;
}

async function assertNoOverlappingSchedule(theatreId, fromDate, toDate, excludeScheduleId = null) {
  const filter = {
    theatreId,
    fromDate: { $lte: toDate },
    toDate: { $gte: fromDate }
  };
  if (excludeScheduleId !== null) {
    filter.scheduleId = { $ne: excludeScheduleId };
  }
  const overlap = await Schedule.findOne(filter).lean();
  if (overlap) {
    throw new ConflictError(
      `Schedule already exists for theatre ${theatreId} between ${fromDate} and ${toDate}`
    );
  }
}

export async function createSchedule(payload, authUserId, { isAdmin = false } = {}) {
  validateScheduleDatesOrThrow(payload.fromDate, payload.toDate, payload.bookingStartDate);

  const today = getCurrentIstDate();
  if (payload.toDate < today) {
    throw new ValidationError(
      `Schedule toDate (${payload.toDate}) cannot be before current date (${today})`
    );
  }

  const theatre = await findTheatreOrThrow(payload.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${payload.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertParentTheatreActive(theatre, 'create schedule');
  await assertActiveHostOwner(theatre.ownerUserId, 'create schedule');

  await assertNoOverlappingSchedule(payload.theatreId, payload.fromDate, payload.toDate);

  const scheduleId = await getNextSequence('schedules');
  try {
    const created = await Schedule.create({
      scheduleId,
      theatreId: payload.theatreId,
      fromDate: payload.fromDate,
      toDate: payload.toDate,
      bookingStartDate: payload.bookingStartDate,
      scheduleStatus: 'DRAFT',
      movieReleases: []
    });
    return toScheduleResponse(created);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Schedule already exists for theatre ${payload.theatreId} between ${payload.fromDate} and ${payload.toDate}`
      );
    }
    throw err;
  }
}

export async function getScheduleById(scheduleId, caller) {
  const schedule = await resolveVisibleSchedule(scheduleId, caller);
  return toScheduleResponse(schedule);
}

export async function getSchedulesByTheatre(theatreId, { userId, role } = {}) {
  const theatre = await findTheatreOrThrow(theatreId);

  if (canManageTheatre(theatre, userId, role)) {
    const all = await Schedule.find({ theatreId }).sort({ scheduleId: 1 }).lean();
    return all.map(toScheduleResponse);
  }

  if (theatre.theatreStatus !== 'ACTIVE') {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  const active = await Schedule.find({ theatreId, scheduleStatus: 'ACTIVE' })
    .sort({ scheduleId: 1 })
    .lean();
  return active.map(toScheduleResponse);
}

export async function updateSchedule(scheduleId, payload, authUserId, { isAdmin = false } = {}) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (schedule.scheduleStatus === 'EXPIRED') {
    throw new ConflictError('Cannot modify an EXPIRED schedule');
  }
  if (payload.scheduleStatus && payload.scheduleStatus !== schedule.scheduleStatus) {
    throw new ConflictError(
      'Schedule status cannot be changed via update; use the lifecycle endpoints instead'
    );
  }

  const effectiveFromDate = payload.fromDate || schedule.fromDate;
  const effectiveToDate = payload.toDate || schedule.toDate;
  const effectiveBookingStartDate = payload.bookingStartDate || schedule.bookingStartDate;

  validateScheduleDatesOrThrow(
    effectiveFromDate,
    effectiveToDate,
    effectiveBookingStartDate
  );

  const datesChanged =
    effectiveFromDate !== schedule.fromDate || effectiveToDate !== schedule.toDate;
  const bookingStartChanged = effectiveBookingStartDate !== schedule.bookingStartDate;
  const today = getCurrentIstDate();

  // Phase 5 extension hook: BookingService.hasCustomerActivityForSchedule(scheduleId)
  if (datesChanged) {
    if (effectiveToDate < today) {
      throw new ValidationError(
        `Schedule toDate (${effectiveToDate}) cannot be before current date (${today})`
      );
    }
    await assertNoOverlappingSchedule(
      schedule.theatreId,
      effectiveFromDate,
      effectiveToDate,
      scheduleId
    );
    const showOutsideWindow = await Show.exists({
      scheduleId,
      $or: [
        { showDate: { $lt: effectiveFromDate } },
        { showDate: { $gt: effectiveToDate } }
      ]
    });
    if (showOutsideWindow) {
      throw new ConflictError(
        `Cannot update schedule ${scheduleId}: existing shows fall outside the new window [${effectiveFromDate}, ${effectiveToDate}]`
      );
    }
  }

  if (bookingStartChanged) {
    if (!(today < schedule.bookingStartDate)) {
      throw new ConflictError(
        'Cannot modify bookingStartDate once booking has opened or customer activity exists'
      );
    }
    const scheduleShows = await Show.find({ scheduleId }).select('showId').lean();
    const schedShowIds = scheduleShows.map((s) => s.showId);
    if (schedShowIds.length > 0) {
      const activeHolds = await ShowInventory.exists({
        showId: { $in: schedShowIds },
        status: 'HELD',
        holdExpiresAt: { $gt: new Date() }
      });
      if (activeHolds) {
        throw new ConflictError(
          'Cannot modify bookingStartDate while active seat holds exist for this schedule'
        );
      }
    }
  }

  schedule.fromDate = effectiveFromDate;
  schedule.toDate = effectiveToDate;
  schedule.bookingStartDate = effectiveBookingStartDate;

  try {
    const saved = await schedule.save();
    return toScheduleResponse(saved);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Schedule already exists for theatre ${schedule.theatreId} between ${effectiveFromDate} and ${effectiveToDate}`
      );
    }
    throw err;
  }
}

export async function publishSchedule(scheduleId, authUserId, { isAdmin = false } = {}) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertParentTheatreActive(theatre, 'publish schedule');
  await assertActiveHostOwner(theatre.ownerUserId, 'publish schedule');

  if (schedule.scheduleStatus !== 'DRAFT') {
    throw new ConflictError(
      `Cannot publish schedule ${scheduleId} with status: ${schedule.scheduleStatus}`
    );
  }

  let hasActiveRelease = false;
  for (const link of schedule.movieReleases || []) {
    const [movie, release] = await Promise.all([
      Movie.findOne({ movieId: link.movieId }).lean(),
      MovieRelease.findOne({
        movieId: link.movieId,
        movieReleaseId: link.movieReleaseId
      }).lean()
    ]);
    if (
      movie &&
      movie.movieStatus === 'ACTIVE' &&
      release &&
      release.releaseStatus === 'ACTIVE'
    ) {
      hasActiveRelease = true;
      break;
    }
  }

  if (!hasActiveRelease) {
    throw new ConflictError(
      `Cannot publish schedule ${scheduleId}: schedule must contain at least one active movie release`
    );
  }

  schedule.scheduleStatus = 'ACTIVE';
  const saved = await schedule.save();
  return toScheduleResponse(saved);
}

export async function deactivateSchedule(
  scheduleId,
  payload,
  authUserId,
  { isAdmin = false } = {}
) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (schedule.scheduleStatus === 'DRAFT') {
    throw new ConflictError('Cannot deactivate a DRAFT schedule');
  }
  if (schedule.scheduleStatus === 'EXPIRED') {
    throw new ConflictError('Cannot deactivate an EXPIRED schedule');
  }

  if (payload.mode === 'MAINTENANCE') {
    if (schedule.scheduleStatus === 'INACTIVE') {
      return toScheduleResponse(schedule);
    }
    // Phase 5 extension hook: BookingService & NotificationService maintenance notifications
    schedule.scheduleStatus = 'INACTIVE';
    const saved = await schedule.save();
    return toScheduleResponse(saved);
  }

  // Mode: CANCEL_ALL_SHOWS
  const scheduledShowsToCancel = await Show.find({ scheduleId, showStatus: 'SCHEDULED' })
    .select('showId')
    .lean();
  const cancelledShowIds = scheduledShowsToCancel.map((s) => s.showId);
  await Show.updateMany(
    { scheduleId, showStatus: 'SCHEDULED' },
    { $set: { showStatus: 'CANCELLED', cancellationReason: payload.cancellationReason } }
  );
  await releaseHoldsForShowIds(cancelledShowIds);
  if (schedule.scheduleStatus !== 'INACTIVE') {
    schedule.scheduleStatus = 'INACTIVE';
    const saved = await schedule.save();
    return toScheduleResponse(saved);
  }
  return toScheduleResponse(schedule);
}

export async function reactivateSchedule(scheduleId, authUserId, { isAdmin = false } = {}) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertParentTheatreActive(theatre, 'reactivate schedule');
  await assertActiveHostOwner(theatre.ownerUserId, 'reactivate schedule');

  if (schedule.scheduleStatus === 'ACTIVE') {
    return toScheduleResponse(schedule);
  }
  if (schedule.scheduleStatus === 'EXPIRED') {
    throw new ConflictError('Cannot reactivate an EXPIRED schedule');
  }
  if (schedule.scheduleStatus === 'DRAFT') {
    throw new ConflictError(
      'Cannot reactivate a DRAFT schedule; publish the schedule instead'
    );
  }
  if (schedule.scheduleStatus !== 'INACTIVE') {
    throw new ConflictError(
      `Cannot reactivate schedule with status: ${schedule.scheduleStatus}`
    );
  }

  const today = getCurrentIstDate();
  if (schedule.toDate < today) {
    throw new ConflictError(
      `Cannot reactivate schedule ${scheduleId} because its window has already ended (toDate: ${schedule.toDate}, currentDate: ${today})`
    );
  }

  schedule.scheduleStatus = 'ACTIVE';
  const saved = await schedule.save();
  return toScheduleResponse(saved);
}

export async function deleteSchedule(scheduleId, authUserId, { isAdmin = false } = {}) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (schedule.scheduleStatus === 'EXPIRED') {
    throw new ConflictError('Cannot delete an EXPIRED schedule');
  }

  const hasShows = await Show.exists({ scheduleId });
  if (hasShows) {
    throw new ConflictError('Cannot delete schedule because existing shows reference it');
  }

  await Schedule.deleteOne({ scheduleId });
}

export async function addMovieReleaseToSchedule(
  scheduleId,
  payload,
  authUserId,
  { isAdmin = false } = {}
) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (schedule.scheduleStatus === 'EXPIRED') {
    throw new ConflictError('Cannot add movie release to an EXPIRED schedule');
  }
  if (schedule.scheduleStatus !== 'DRAFT' && schedule.scheduleStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot add movie release to schedule with status: ${schedule.scheduleStatus}`
    );
  }

  const movie = await Movie.findOne({ movieId: payload.movieId }).lean();
  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${payload.movieId}`);
  }
  if (movie.movieStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot add inactive movie ${payload.movieId} to schedule`);
  }

  const release = await MovieRelease.findOne({
    movieId: payload.movieId,
    movieReleaseId: payload.movieReleaseId
  }).lean();
  if (!release) {
    throw new NotFoundError(
      `MovieRelease (${payload.movieId}, ${payload.movieReleaseId}) not found`
    );
  }
  if (release.releaseStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot add inactive movie release (${payload.movieId}, ${payload.movieReleaseId}) to schedule`
    );
  }

  const alreadyLinked = (schedule.movieReleases || []).some(
    (ref) => ref.movieId === payload.movieId && ref.movieReleaseId === payload.movieReleaseId
  );
  if (alreadyLinked) {
    throw new ConflictError(
      `Movie release (${payload.movieId}, ${payload.movieReleaseId}) is already in schedule ${scheduleId}`
    );
  }

  schedule.movieReleases.push({
    movieId: payload.movieId,
    movieReleaseId: payload.movieReleaseId
  });
  await schedule.save();

  return {
    movieId: payload.movieId,
    movieReleaseId: payload.movieReleaseId
  };
}

export async function getMovieReleasesForSchedule(scheduleId, caller) {
  const schedule = await resolveVisibleSchedule(scheduleId, caller);
  return (schedule.movieReleases || []).map((ref) => ({
    movieId: ref.movieId,
    movieReleaseId: ref.movieReleaseId
  }));
}

export async function removeMovieReleaseFromSchedule(
  scheduleId,
  movieId,
  movieReleaseId,
  authUserId,
  { isAdmin = false } = {}
) {
  const schedule = await findScheduleDocOrThrow(scheduleId);
  const theatre = await findTheatreOrThrow(schedule.theatreId);
  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (schedule.scheduleStatus === 'EXPIRED') {
    throw new ConflictError('Cannot remove movie release from an EXPIRED schedule');
  }

  const hasShowsForRelease = await Show.exists({ scheduleId, movieId, movieReleaseId });
  if (hasShowsForRelease) {
    throw new ConflictError(
      'Cannot remove movie release from schedule because existing shows reference it'
    );
  }

  const idx = (schedule.movieReleases || []).findIndex(
    (ref) => ref.movieId === movieId && ref.movieReleaseId === movieReleaseId
  );
  if (idx === -1) {
    throw new NotFoundError(
      `MovieRelease (${movieId}, ${movieReleaseId}) is not linked to schedule ${scheduleId}`
    );
  }

  schedule.movieReleases.splice(idx, 1);
  await schedule.save();
}

export async function deactivateAllSchedulesForTheatres(theatreIds) {
  if (!theatreIds || theatreIds.length === 0) {
    return;
  }
  await Schedule.updateMany(
    { theatreId: { $in: theatreIds }, scheduleStatus: { $in: ['DRAFT', 'ACTIVE'] } },
    { $set: { scheduleStatus: 'INACTIVE' } }
  );
}
