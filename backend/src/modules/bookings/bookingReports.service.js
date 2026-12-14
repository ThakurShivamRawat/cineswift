import { ForbiddenError, NotFoundError } from '../../common/errors/appError.js';
import { Movie } from '../movies/movie.model.js';
import { resolveRestorableStatusesForAuditorium } from '../shows/show.guards.js';
import { Show } from '../shows/show.model.js';
import { ShowInventory } from '../shows/showInventory.model.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import { User } from '../users/user.model.js';
import { Booking } from './booking.model.js';
import { BookingSeat } from './bookingSeat.model.js';
import { toBookingResponse } from './booking.service.js';

function escapeRegex(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function emptyPage(page, size) {
  return {
    content: [],
    page,
    size,
    totalElements: 0,
    totalPages: 0
  };
}

function buildDateFilter(fromDate, toDate) {
  if (!fromDate && !toDate) return undefined;
  const cond = {};
  if (fromDate) cond.$gte = fromDate;
  if (toDate) cond.$lte = toDate;
  return cond;
}

export async function getHostBookings(
  hostUserId,
  { theatreId, showId, status, fromDate, toDate, page = 0, size = 20 } = {}
) {
  const hostTheatres = await Theatre.find({
    ownerUserId: hostUserId,
    theatreStatus: { $ne: 'DELETED' }
  }).lean();

  const ownedTheatreIds = hostTheatres.map((t) => t.theatreId);
  if (theatreId !== undefined && !ownedTheatreIds.includes(theatreId)) {
    throw new ForbiddenError(`Host does not own theatre ${theatreId}`);
  }

  let scopedShow = null;
  if (showId !== undefined) {
    scopedShow = await Show.findOne({ showId }).lean();
    if (!scopedShow) {
      throw new NotFoundError(`Show not found with id: ${showId}`);
    }
    const audi = await Auditorium.findOne({ auditoriumId: scopedShow.auditoriumId }).lean();
    if (!audi || !ownedTheatreIds.includes(audi.theatreId)) {
      throw new ForbiddenError(`Host does not own theatre for show ${showId}`);
    }
    if (theatreId !== undefined && audi.theatreId !== theatreId) {
      return emptyPage(page, size);
    }
  }

  if (ownedTheatreIds.length === 0) {
    return emptyPage(page, size);
  }

  const targetTheatreIds = theatreId !== undefined ? [theatreId] : ownedTheatreIds;
  const auditoriums = await Auditorium.find({ theatreId: { $in: targetTheatreIds } }).lean();
  if (auditoriums.length === 0) {
    return emptyPage(page, size);
  }

  const showFilter = {
    auditoriumId: { $in: auditoriums.map((a) => a.auditoriumId) }
  };
  if (showId !== undefined) {
    showFilter.showId = showId;
  }
  const dateCond = buildDateFilter(fromDate, toDate);
  if (dateCond) {
    showFilter.showDate = dateCond;
  }

  const matchingShows = await Show.find(showFilter).lean();
  if (matchingShows.length === 0) {
    return emptyPage(page, size);
  }

  const bookingFilter = {
    showId: { $in: matchingShows.map((s) => s.showId) }
  };
  if (status) {
    bookingFilter.bookingStatus = status;
  }

  const [bookings, totalElements] = await Promise.all([
    Booking.find(bookingFilter)
      .sort({ bookingTime: -1, bookingId: -1 })
      .skip(page * size)
      .limit(size)
      .lean(),
    Booking.countDocuments(bookingFilter)
  ]);

  if (bookings.length === 0) {
    return emptyPage(page, size);
  }

  const showById = new Map(matchingShows.map((s) => [s.showId, s]));
  const audiById = new Map(auditoriums.map((a) => [a.auditoriumId, a]));
  const theatreById = new Map(hostTheatres.map((t) => [t.theatreId, t]));

  const bookingIds = bookings.map((b) => b.bookingId);
  const userIds = [...new Set(bookings.map((b) => b.userId))];
  const movieIds = [...new Set(bookings.map((b) => showById.get(b.showId)?.movieId).filter(Boolean))];

  const [bookingSeats, users, movies] = await Promise.all([
    BookingSeat.find({ bookingId: { $in: bookingIds } }).sort({ seatId: 1 }).lean(),
    userIds.length > 0 ? User.find({ userId: { $in: userIds } }).lean() : [],
    movieIds.length > 0 ? Movie.find({ movieId: { $in: movieIds } }).lean() : []
  ]);

  const seatIds = [...new Set(bookingSeats.map((bs) => bs.seatId))];
  const seats =
    seatIds.length > 0
      ? await Seat.find({ seatId: { $in: seatIds } })
          .select('seatId rowName seatPosition')
          .lean()
      : [];

  const userById = new Map(users.map((u) => [u.userId, u]));
  const movieById = new Map(movies.map((m) => [m.movieId, m]));
  const seatById = new Map(seats.map((s) => [s.seatId, s]));
  const seatsByBookingId = new Map();
  for (const bs of bookingSeats) {
    if (!seatsByBookingId.has(bs.bookingId)) {
      seatsByBookingId.set(bs.bookingId, []);
    }
    seatsByBookingId.get(bs.bookingId).push(bs);
  }

  const content = bookings.map((b) => {
    const s = showById.get(b.showId);
    const a = s ? audiById.get(s.auditoriumId) : null;
    const t = a ? theatreById.get(a.theatreId) : null;
    const m = s ? movieById.get(s.movieId) : null;
    const u = userById.get(b.userId);
    const bSeats = seatsByBookingId.get(b.bookingId) || [];

    const seatLabels = bSeats.map((bs) => {
      const seat = seatById.get(bs.seatId);
      return seat ? `${seat.rowName}${seat.seatPosition}` : `Seat-${bs.seatId}`;
    });

    return {
      bookingId: b.bookingId,
      bookingReference: b.bookingReference,
      showId: b.showId,
      showDate: s?.showDate ?? null,
      showStartTime: s?.showStartTime ?? null,
      movieTitle: m?.movieTitle ?? 'Unknown',
      theatreId: a?.theatreId ?? null,
      theatreName: t?.theatreName ?? 'Unknown',
      auditoriumId: a?.auditoriumId ?? null,
      auditoriumName: a?.auditoriumName ?? 'Unknown',
      customerFullName: u?.userFullName ?? 'Customer',
      seatLabels,
      totalAmount: b.totalAmount,
      bookingStatus: b.bookingStatus,
      bookingTime: b.bookingTime ? new Date(b.bookingTime).toISOString() : null
    };
  });

  const totalPages = size > 0 ? Math.ceil(totalElements / size) : 0;
  return {
    content,
    page,
    size,
    totalElements,
    totalPages
  };
}

export async function getShowOccupancy(authUserId, showId, { isAdmin = false } = {}) {
  const show = await Show.findOne({ showId }).lean();
  if (!show) {
    throw new NotFoundError(`Show not found with id: ${showId}`);
  }

  const auditorium = await Auditorium.findOne({ auditoriumId: show.auditoriumId }).lean();
  if (!auditorium) {
    throw new NotFoundError(`Auditorium not found with id: ${show.auditoriumId}`);
  }

  const theatre = await Theatre.findOne({ theatreId: auditorium.theatreId }).lean();
  if (!theatre || theatre.theatreStatus === 'DELETED') {
    throw new NotFoundError(`Theatre not found with id: ${auditorium.theatreId}`);
  }

  if (!isAdmin && theatre.ownerUserId !== authUserId) {
    throw new ForbiddenError(`Host does not own the theatre for show ${showId}`);
  }

  const [inventory, restorableMap] = await Promise.all([
    ShowInventory.find({ showId }).sort({ seatId: 1 }).lean(),
    resolveRestorableStatusesForAuditorium(show.auditoriumId)
  ]);

  const nowMs = Date.now();
  let bookedSeats = 0;
  let heldSeats = 0;
  let availableSeats = 0;
  let inactiveSeats = 0;

  for (const row of inventory) {
    if (row.status === 'BOOKED') {
      bookedSeats += 1;
    } else if (row.status === 'HELD') {
      const expiresMs = row.holdExpiresAt ? new Date(row.holdExpiresAt).getTime() : null;
      const isExpired = expiresMs !== null && nowMs >= expiresMs;
      if (isExpired) {
        const resolved = restorableMap.get(row.seatId) ?? 'INACTIVE';
        if (resolved === 'AVAILABLE') {
          availableSeats += 1;
        } else {
          inactiveSeats += 1;
        }
      } else {
        heldSeats += 1;
      }
    } else if (row.status === 'AVAILABLE') {
      availableSeats += 1;
    } else {
      inactiveSeats += 1;
    }
  }

  const totalSeats = inventory.length;
  const eligibleCapacity = bookedSeats + heldSeats + availableSeats;
  const occupancyPercentage =
    eligibleCapacity > 0
      ? Math.round(((bookedSeats / eligibleCapacity) * 100.0) * 100.0) / 100.0
      : 0.0;

  return {
    showId,
    totalSeats,
    eligibleCapacity,
    bookedSeats,
    heldSeats,
    availableSeats,
    inactiveSeats,
    occupancyPercentage
  };
}

export async function searchAdminBookings({
  bookingReference,
  userId,
  showId,
  theatreId,
  status,
  fromDate,
  toDate,
  page = 0,
  size = 20
} = {}) {
  const filter = {};
  if (bookingReference) {
    filter.bookingReference = new RegExp(`^${escapeRegex(bookingReference)}$`, 'i');
  }
  if (userId !== undefined) {
    filter.userId = userId;
  }
  if (status) {
    filter.bookingStatus = status;
  }

  if (theatreId !== undefined || fromDate !== undefined || toDate !== undefined) {
    const showFilter = {};
    if (showId !== undefined) {
      showFilter.showId = showId;
    }
    if (theatreId !== undefined) {
      const auds = await Auditorium.find({ theatreId }).select('auditoriumId').lean();
      if (auds.length === 0) {
        return emptyPage(page, size);
      }
      showFilter.auditoriumId = { $in: auds.map((a) => a.auditoriumId) };
    }
    const dateCond = buildDateFilter(fromDate, toDate);
    if (dateCond) {
      showFilter.showDate = dateCond;
    }

    const shows = await Show.find(showFilter).select('showId').lean();
    if (shows.length === 0) {
      return emptyPage(page, size);
    }
    filter.showId = { $in: shows.map((s) => s.showId) };
  } else if (showId !== undefined) {
    filter.showId = showId;
  }

  const [bookings, totalElements] = await Promise.all([
    Booking.find(filter)
      .sort({ bookingTime: -1, bookingId: -1 })
      .skip(page * size)
      .limit(size)
      .lean(),
    Booking.countDocuments(filter)
  ]);

  if (bookings.length === 0) {
    return emptyPage(page, size);
  }

  const bookingIds = bookings.map((b) => b.bookingId);
  const allSeats = await BookingSeat.find({ bookingId: { $in: bookingIds } })
    .sort({ seatId: 1 })
    .lean();
  const seatsByBookingId = new Map();
  for (const bs of allSeats) {
    if (!seatsByBookingId.has(bs.bookingId)) {
      seatsByBookingId.set(bs.bookingId, []);
    }
    seatsByBookingId.get(bs.bookingId).push(bs);
  }

  const content = await Promise.all(
    bookings.map((b) => toBookingResponse(b, seatsByBookingId.get(b.bookingId) || []))
  );

  return {
    content,
    page,
    size,
    totalElements,
    totalPages: size > 0 ? Math.ceil(totalElements / size) : 0
  };
}
