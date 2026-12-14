import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Projection } from '../metadata/metadata.model.js';
import { Movie } from '../movies/movie.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { deactivateAllSchedulesForTheatres } from '../schedules/schedule.service.js';
import { Show } from '../shows/show.model.js';
import { User } from '../users/user.model.js';
import {
  assertNoActiveHoldsForAuditoriums,
  assertNoScheduledShowsForAuditoriums
} from '../shows/show.guards.js';
import { Auditorium } from './auditorium.model.js';
import {
  deactivateAuditoriumsForTheatre,
  deactivateAuditoriumsForTheatres,
  deleteAuditoriumsForTheatre
} from './auditorium.service.js';
import { Theatre } from './theatre.model.js';

function escapeRegex(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function toPublicResponse(doc) {
  return {
    theatreId: doc.theatreId,
    theatreName: doc.theatreName,
    theatreLatitude: doc.theatreLatitude,
    theatreLongitude: doc.theatreLongitude,
    theatreStatus: doc.theatreStatus,
    state: doc.state,
    addressLine: doc.addressLine,
    locality: doc.locality,
    pincode: doc.pincode,
    city: doc.city
  };
}

function toManagementResponse(doc) {
  return {
    theatreId: doc.theatreId,
    ownerUserId: doc.ownerUserId,
    theatreName: doc.theatreName,
    theatreLatitude: doc.theatreLatitude,
    theatreLongitude: doc.theatreLongitude,
    theatreStatus: doc.theatreStatus,
    state: doc.state,
    addressLine: doc.addressLine,
    locality: doc.locality,
    pincode: doc.pincode,
    city: doc.city,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

function haversineDistanceKm(lat1, lon1, lat2, lon2) {
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const sinDLat = Math.sin(dLat / 2);
  const sinDLon = Math.sin(dLon / 2);
  const aRaw =
    sinDLat * sinDLat +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * sinDLon * sinDLon;
  const a = Math.min(1.0, Math.max(0.0, aRaw));
  return 2.0 * 6371.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
}

async function ensureActiveHostOrThrow(userId, messageFactory) {
  const user = await User.findOne({ userId }).lean();
  if (!user || user.userRole !== 'HOST' || user.userAccountStatus !== 'ACTIVE') {
    throw new ValidationError(messageFactory(userId));
  }
  return user;
}

function validateOwnershipOrThrow(theatre, authUserId, isAdmin) {
  if (!isAdmin && theatre.ownerUserId !== authUserId) {
    throw new ForbiddenError(
      `User ${authUserId} does not have ownership permission for theatre ${theatre.theatreId}`
    );
  }
}

export async function createTheatre(payload, authUserId, { isAdmin = false } = {}) {
  let ownerUserId;
  if (isAdmin) {
    if (payload.ownerUserId === undefined) {
      throw new ValidationError('Admin-created theatres must specify an existing active host as the owner');
    }
    await ensureActiveHostOrThrow(
      payload.ownerUserId,
      (id) => `Owner user ID ${id} is not an existing active user with HOST role`
    );
    ownerUserId = payload.ownerUserId;
  } else {
    await ensureActiveHostOrThrow(
      authUserId,
      (id) => `User ${id} is not an existing active HOST`
    );
    ownerUserId = authUserId;
  }

  const theatreId = await getNextSequence('theatres');
  const created = await Theatre.create({
    theatreId,
    ownerUserId,
    theatreName: payload.theatreName,
    theatreLatitude: payload.theatreLatitude,
    theatreLongitude: payload.theatreLongitude,
    theatreStatus: 'ACTIVE',
    state: payload.state,
    addressLine: payload.addressLine,
    locality: payload.locality,
    pincode: payload.pincode,
    city: payload.city
  });

  return toManagementResponse(created);
}

export async function getDistinctActiveCities() {
  const cities = await Theatre.distinct('city', { theatreStatus: 'ACTIVE' });
  return cities.sort((a, b) => a.localeCompare(b));
}

export async function getNearbyTheatres({ latitude, longitude, radiusKm, page, size }) {
  const activeTheatres = await Theatre.find({ theatreStatus: 'ACTIVE' }).lean();

  const matching = activeTheatres
    .map((t) => ({
      theatre: t,
      rawDistanceKm: haversineDistanceKm(latitude, longitude, t.theatreLatitude, t.theatreLongitude)
    }))
    .filter((entry) => entry.rawDistanceKm <= radiusKm)
    .sort((a, b) => a.rawDistanceKm - b.rawDistanceKm || a.theatre.theatreId - b.theatre.theatreId);

  const totalElements = matching.length;
  const totalPages = size > 0 ? Math.ceil(totalElements / size) : 0;
  const start = page * size;
  const paged = matching.slice(start, start + size);

  const content = paged.map(({ theatre, rawDistanceKm }) => ({
    theatreId: theatre.theatreId,
    theatreName: theatre.theatreName,
    theatreLatitude: theatre.theatreLatitude,
    theatreLongitude: theatre.theatreLongitude,
    theatreStatus: theatre.theatreStatus,
    addressLine: theatre.addressLine,
    locality: theatre.locality,
    city: theatre.city,
    state: theatre.state,
    pincode: theatre.pincode,
    distanceKm: Math.round(rawDistanceKm * 100) / 100
  }));

  return {
    content,
    page,
    size,
    totalElements,
    totalPages
  };
}

function buildSearchFilter({ ownerUserId, status, excludeStatus, search, city, state, locality, pincode }) {
  const filter = {};
  if (ownerUserId !== undefined) {
    filter.ownerUserId = ownerUserId;
  }
  if (status !== undefined) {
    filter.theatreStatus = status;
  } else if (excludeStatus !== undefined) {
    filter.theatreStatus = { $ne: excludeStatus };
  }
  if (search) {
    filter.theatreName = new RegExp(escapeRegex(search), 'i');
  }
  if (city) {
    filter.city = new RegExp(`^${escapeRegex(city)}$`, 'i');
  }
  if (state) {
    filter.state = new RegExp(`^${escapeRegex(state)}$`, 'i');
  }
  if (locality) {
    filter.locality = new RegExp(`^${escapeRegex(locality)}$`, 'i');
  }
  if (pincode) {
    filter.pincode = pincode;
  }
  return filter;
}

export async function getMyTheatres(authUserId) {
  const docs = await Theatre.find({
    ownerUserId: authUserId,
    theatreStatus: { $ne: 'DELETED' }
  })
    .sort({ theatreId: 1 })
    .lean();
  return docs.map(toManagementResponse);
}

export async function listTheatres(query, { userId, role } = {}) {
  const { search, city, state, locality, pincode, status } = query;
  const hasFilter = Boolean(search || city || state || locality || pincode || status);

  if (role === 'ADMIN') {
    if (!hasFilter) {
      const all = await Theatre.find({}).sort({ theatreId: 1 }).lean();
      return all.map(toManagementResponse);
    }
    const filter = buildSearchFilter({ status, search, city, state, locality, pincode });
    const docs = await Theatre.find(filter).sort({ theatreName: 1, theatreId: 1 }).lean();
    return docs.map(toManagementResponse);
  }

  if (role === 'HOST') {
    if (!hasFilter) {
      return getMyTheatres(userId);
    }
    const filter =
      status && status !== 'DELETED'
        ? buildSearchFilter({ ownerUserId: userId, status, search, city, state, locality, pincode })
        : buildSearchFilter({ ownerUserId: userId, excludeStatus: 'DELETED', search, city, state, locality, pincode });
    const docs = await Theatre.find(filter).sort({ theatreName: 1, theatreId: 1 }).lean();
    return docs.map(toManagementResponse);
  }

  if (status && status !== 'ACTIVE') {
    return [];
  }

  const filter = hasFilter
    ? buildSearchFilter({ status: 'ACTIVE', search, city, state, locality, pincode })
    : { theatreStatus: 'ACTIVE' };
  const sort = hasFilter ? { theatreName: 1, theatreId: 1 } : { theatreId: 1 };
  const docs = await Theatre.find(filter).sort(sort).lean();
  return docs.map(toPublicResponse);
}

export async function getTheatreById(theatreId, { userId, role } = {}) {
  const theatre = await Theatre.findOne({ theatreId }).lean();
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  if (!role || role === 'CUSTOMER') {
    if (theatre.theatreStatus !== 'ACTIVE') {
      throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
    }
    return toPublicResponse(theatre);
  }

  const isAdmin = role === 'ADMIN';
  if (!isAdmin) {
    validateOwnershipOrThrow(theatre, userId, false);
    if (theatre.theatreStatus === 'DELETED') {
      throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
    }
  }

  return toManagementResponse(theatre);
}

export async function updateTheatre(theatreId, payload, authUserId, { isAdmin = false } = {}) {
  const theatre = await Theatre.findOne({ theatreId });
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  if (payload.ownerUserId !== undefined) {
    if (!isAdmin) {
      throw new ForbiddenError('Hosts cannot transfer theatre ownership');
    }
    if (payload.ownerUserId !== theatre.ownerUserId) {
      await ensureActiveHostOrThrow(
        payload.ownerUserId,
        (id) => `Owner user ID ${id} is not an existing active user with HOST role`
      );
      theatre.ownerUserId = payload.ownerUserId;
    }
  } else {
    validateOwnershipOrThrow(theatre, authUserId, isAdmin);
    if (!isAdmin && theatre.theatreStatus === 'DELETED') {
      throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
    }
  }

  theatre.theatreName = payload.theatreName;
  theatre.theatreLatitude = payload.theatreLatitude;
  theatre.theatreLongitude = payload.theatreLongitude;
  theatre.state = payload.state;
  theatre.addressLine = payload.addressLine;
  theatre.locality = payload.locality;
  theatre.pincode = payload.pincode;
  theatre.city = payload.city;

  const saved = await theatre.save();
  return toManagementResponse(saved);
}

export async function deactivateTheatre(theatreId, authUserId, { isAdmin = false } = {}) {
  const theatre = await Theatre.findOne({ theatreId });
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (theatre.theatreStatus === 'DELETED') {
    if (!isAdmin) {
      throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
    }
    throw new ConflictError('Cannot deactivate a DELETED theatre');
  }

  if (theatre.theatreStatus === 'INACTIVE') {
    return;
  }

  // Phase 3c/3d/4 extension hooks:
  // - TheatreDeactivationGuard.validateCanDeactivateTheatre(theatreId, auditoriumIds)
  // - Cascade INACTIVE to owned Sections, Seats, and publish hierarchy status change
  await deactivateAuditoriumsForTheatre(theatreId);
  theatre.theatreStatus = 'INACTIVE';
  await theatre.save();
}

export async function reactivateTheatre(theatreId, authUserId, { isAdmin = false } = {}) {
  const theatre = await Theatre.findOne({ theatreId });
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (!isAdmin && theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  const owner = await User.findOne({ userId: theatre.ownerUserId }).lean();
  if (!owner || owner.userRole !== 'HOST' || owner.userAccountStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot reactivate theatre: owner ${theatre.ownerUserId} is not an active host`
    );
  }

  theatre.theatreStatus = 'ACTIVE';
  const saved = await theatre.save();
  return toManagementResponse(saved);
}

export async function deleteTheatre(theatreId, authUserId, { isAdmin = false } = {}) {
  const theatre = await Theatre.findOne({ theatreId });
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (theatre.theatreStatus === 'DELETED') {
    if (!isAdmin) {
      throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
    }
    return;
  }

  const auditoriumDocs = await Auditorium.find({ theatreId }).select('auditoriumId').lean();
  const audIds = auditoriumDocs.map((doc) => doc.auditoriumId);
  await assertNoScheduledShowsForAuditoriums(
    audIds,
    'Cannot delete theatre while active or upcoming scheduled shows exist'
  );
  await assertNoActiveHoldsForAuditoriums(
    audIds,
    'Cannot delete theatre: one or more auditoriums have unexpired active seat holds'
  );
  await deleteAuditoriumsForTheatre(theatreId);
  theatre.theatreStatus = 'DELETED';
  await theatre.save();
}

export async function restoreTheatre(theatreId) {
  const theatre = await Theatre.findOne({ theatreId });
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  const owner = await User.findOne({ userId: theatre.ownerUserId }).lean();
  if (!owner || owner.userRole !== 'HOST' || owner.userAccountStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot restore theatre: owner ${theatre.ownerUserId} is not an active host`
    );
  }

  theatre.theatreStatus = 'ACTIVE';
  const saved = await theatre.save();
  return toManagementResponse(saved);
}

export async function deactivateAllTheatresForHost(hostUserId) {
  const theatres = await Theatre.find({ ownerUserId: hostUserId }).select('theatreId').lean();
  const theatreIds = theatres.map((t) => t.theatreId);
  if (theatreIds.length === 0) {
    return;
  }
  await Theatre.updateMany(
    { ownerUserId: hostUserId, theatreStatus: 'ACTIVE' },
    { $set: { theatreStatus: 'INACTIVE' } }
  );
  await deactivateAuditoriumsForTheatres(theatreIds);
  await deactivateAllSchedulesForTheatres(theatreIds);
  // Phase 4b/5 extension hooks: evict Show inventory caches.
}

const WEEK_DAY_NAMES = [
  'SUNDAY',
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY'
];

function getUtcDayOfWeek(dateStr) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d)).getUTCDay();
}

function addDaysToIsoDate(dateStr, days) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

function getPreviousOrSameFridayIst() {
  const istToday = new Date(Date.now() + 330 * 60 * 1000).toISOString().slice(0, 10);
  const dow = getUtcDayOfWeek(istToday);
  const daysSinceFriday = (dow - 5 + 7) % 7;
  return addDaysToIsoDate(istToday, -daysSinceFriday);
}

export async function getTheatreWeeklySchedule(
  theatreId,
  weekStartDate,
  { isAdmin = false } = {}
) {
  const theatre = await Theatre.findOne({ theatreId }).lean();
  if (!theatre || (!isAdmin && theatre.theatreStatus !== 'ACTIVE')) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }

  const friday = weekStartDate || getPreviousOrSameFridayIst();
  const thursday = addDaysToIsoDate(friday, 6);

  const schedule = await Schedule.findOne({
    theatreId,
    fromDate: friday,
    toDate: thursday
  }).lean();

  if (!schedule || (!isAdmin && schedule.scheduleStatus !== 'ACTIVE')) {
    const emptyDays = [];
    for (let i = 0; i < 7; i += 1) {
      const date = addDaysToIsoDate(friday, i);
      emptyDays.push({
        date,
        dayOfWeek: WEEK_DAY_NAMES[getUtcDayOfWeek(date)],
        shows: []
      });
    }
    return {
      theatreId: theatre.theatreId,
      theatreName: theatre.theatreName,
      scheduleId: null,
      fromDate: friday,
      toDate: thursday,
      scheduleStatus: null,
      days: emptyDays
    };
  }

  const allShows = await Show.find({ scheduleId: schedule.scheduleId }).lean();
  const visibleShows = allShows
    .filter((s) => isAdmin || s.showStatus === 'SCHEDULED')
    .sort(
      (a, b) =>
        a.showDate.localeCompare(b.showDate) ||
        a.showStartTime.localeCompare(b.showStartTime) ||
        a.showId - b.showId
    );

  const audiIds = [...new Set(visibleShows.map((s) => s.auditoriumId))];
  const movieIds = [...new Set(visibleShows.map((s) => s.movieId))];
  const projIds = [...new Set(visibleShows.map((s) => s.projectionId))];

  const [auditoriums, movies, projections] = await Promise.all([
    audiIds.length > 0 ? Auditorium.find({ auditoriumId: { $in: audiIds } }).lean() : [],
    movieIds.length > 0 ? Movie.find({ movieId: { $in: movieIds } }).lean() : [],
    projIds.length > 0 ? Projection.find({ projectionId: { $in: projIds } }).lean() : []
  ]);

  const audiNameById = new Map(auditoriums.map((a) => [a.auditoriumId, a.auditoriumName]));
  const movieTitleById = new Map(movies.map((m) => [m.movieId, m.movieTitle]));
  const projNameById = new Map(projections.map((p) => [p.projectionId, p.projectionName]));

  const showsByDate = new Map();
  for (const s of visibleShows) {
    const item = {
      showId: s.showId,
      movieId: s.movieId,
      movieTitle: movieTitleById.get(s.movieId) ?? 'Unknown',
      movieReleaseId: s.movieReleaseId,
      auditoriumId: s.auditoriumId,
      auditoriumName: audiNameById.get(s.auditoriumId) ?? 'Unknown',
      projectionId: s.projectionId,
      projectionFormat: projNameById.get(s.projectionId) ?? 'Unknown',
      showDate: s.showDate,
      showStartTime: s.showStartTime,
      showStatus: s.showStatus
    };
    if (!showsByDate.has(s.showDate)) {
      showsByDate.set(s.showDate, []);
    }
    showsByDate.get(s.showDate).push(item);
  }

  const days = [];
  for (let i = 0; i < 7; i += 1) {
    const date = addDaysToIsoDate(friday, i);
    days.push({
      date,
      dayOfWeek: WEEK_DAY_NAMES[getUtcDayOfWeek(date)],
      shows: showsByDate.get(date) || []
    });
  }

  return {
    theatreId: theatre.theatreId,
    theatreName: theatre.theatreName,
    scheduleId: schedule.scheduleId,
    fromDate: schedule.fromDate,
    toDate: schedule.toDate,
    scheduleStatus: schedule.scheduleStatus,
    days
  };
}
