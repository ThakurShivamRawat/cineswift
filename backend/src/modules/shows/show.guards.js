import { ConflictError } from '../../common/errors/appError.js';
import { Booking } from '../bookings/booking.model.js';
import { BookingSeat } from '../bookings/bookingSeat.model.js';
import { onBookingsCancelledPayments } from '../payments/paymentRefund.service.js';
import { onBookingsCancelledTickets } from '../tickets/ticket.service.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Section } from '../theatres/section.model.js';
import { Show } from './show.model.js';
import { ShowInventory } from './showInventory.model.js';

const showMutexChains = new Map();

export function withShowLock(showId, fn) {
  const prev = showMutexChains.get(showId) ?? Promise.resolve();
  const next = prev.then(fn, fn);
  const settled = next.catch(() => {});
  settled.then(() => {
    if (showMutexChains.get(showId) === settled) {
      showMutexChains.delete(showId);
    }
  });
  showMutexChains.set(showId, settled);
  return next;
}

export async function assertLayoutCanBeModified(auditoriumId) {
  if (!auditoriumId) {
    return;
  }
  const hasShows = await Show.exists({ auditoriumId });
  if (hasShows) {
    throw new ConflictError(
      `Physical layout is frozen: shows exist for auditorium ${auditoriumId}`
    );
  }
}

export async function assertNoScheduledShowsForAuditoriums(auditoriumIds, message) {
  if (!auditoriumIds || auditoriumIds.length === 0) {
    return;
  }
  const hasScheduledShows = await Show.exists({
    auditoriumId: { $in: auditoriumIds },
    showStatus: 'SCHEDULED'
  });
  if (hasScheduledShows) {
    throw new ConflictError(message);
  }
}

export async function assertCanDeactivateMovie(movieId) {
  if (!movieId) {
    return;
  }
  const hasScheduledShows = await Show.exists({
    movieId,
    showStatus: 'SCHEDULED'
  });
  if (hasScheduledShows) {
    throw new ConflictError(
      `Cannot deactivate movie ${movieId}: scheduled shows exist for this movie`
    );
  }
  const showDocs = await Show.find({ movieId }).select('showId').lean();
  if (showDocs.length > 0) {
    const showIds = showDocs.map((s) => s.showId);
    const hasBlockingBookings = await Booking.exists({
      showId: { $in: showIds },
      bookingStatus: { $in: ['PENDING_PAYMENT', 'CONFIRMED'] }
    });
    if (hasBlockingBookings) {
      throw new ConflictError(
        `Cannot deactivate movie ${movieId}: active bookings exist for this movie`
      );
    }
  }
}

export async function assertCanDeactivateMovieRelease(movieId, movieReleaseId) {
  const hasScheduledShows = await Show.exists({
    movieId,
    movieReleaseId,
    showStatus: 'SCHEDULED'
  });
  if (hasScheduledShows) {
    throw new ConflictError(
      `Cannot deactivate movie release (${movieId}, ${movieReleaseId}): scheduled shows exist for this release`
    );
  }
  const showDocs = await Show.find({ movieId, movieReleaseId }).select('showId').lean();
  if (showDocs.length > 0) {
    const showIds = showDocs.map((s) => s.showId);
    const hasBlockingBookings = await Booking.exists({
      showId: { $in: showIds },
      bookingStatus: { $in: ['PENDING_PAYMENT', 'CONFIRMED'] }
    });
    if (hasBlockingBookings) {
      throw new ConflictError(
        `Cannot deactivate movie release (${movieId}, ${movieReleaseId}): active bookings exist for this release`
      );
    }
  }
}

export async function assertCanDeactivateProjection(projectionId) {
  const hasScheduledShows = await Show.exists({
    projectionId,
    showStatus: 'SCHEDULED'
  });
  if (hasScheduledShows) {
    throw new ConflictError(
      `Cannot deactivate projection ${projectionId}: scheduled shows exist for this projection format`
    );
  }
}

async function getScheduledShowIdsForAuditorium(auditoriumId) {
  const shows = await Show.find({ auditoriumId, showStatus: 'SCHEDULED' })
    .select('showId')
    .sort({ showId: 1 })
    .lean();
  return shows.map((s) => s.showId);
}

export async function syncDeactivatedSeatsInInventory(auditoriumId, seatIds) {
  if (!auditoriumId || !seatIds || seatIds.length === 0) {
    return;
  }
  const showIds = await getScheduledShowIdsForAuditorium(auditoriumId);
  if (showIds.length === 0) {
    return;
  }

  await ShowInventory.updateMany(
    {
      showId: { $in: showIds },
      seatId: { $in: seatIds },
      status: { $ne: 'BOOKED' }
    },
    {
      $set: {
        status: 'INACTIVE',
        holdId: null,
        heldByUserId: null,
        holdExpiresAt: null
      }
    }
  );
}

export async function syncReactivatedSeatsInInventory(auditoriumId, seatIds) {
  if (!auditoriumId || !seatIds || seatIds.length === 0) {
    return;
  }
  const showIds = await getScheduledShowIdsForAuditorium(auditoriumId);
  if (showIds.length === 0) {
    return;
  }

  const [sections, seats] = await Promise.all([
    Section.find({ auditoriumId }).select('sectionId sectionStatus').lean(),
    Seat.find({ seatId: { $in: seatIds } }).select('seatId sectionId seatStatus').lean()
  ]);

  const activeSectionIds = new Set(
    sections.filter((s) => s.sectionStatus === 'ACTIVE').map((s) => s.sectionId)
  );
  const restorableSeatIds = seats
    .filter((s) => s.seatStatus === 'ACTIVE' && activeSectionIds.has(s.sectionId))
    .map((s) => s.seatId);

  if (restorableSeatIds.length === 0) {
    return;
  }

  await ShowInventory.updateMany(
    {
      showId: { $in: showIds },
      seatId: { $in: restorableSeatIds },
      status: 'INACTIVE'
    },
    {
      $set: {
        status: 'AVAILABLE',
        holdId: null,
        heldByUserId: null,
        holdExpiresAt: null
      }
    }
  );
}

export async function resolveRestorableStatusesForAuditorium(auditoriumId) {
  const [auditorium, sections] = await Promise.all([
    Auditorium.findOne({ auditoriumId }).select('auditoriumStatus').lean(),
    Section.find({ auditoriumId }).select('sectionId sectionStatus').lean()
  ]);
  const auditoriumActive = Boolean(auditorium && auditorium.auditoriumStatus === 'ACTIVE');
  const sectionIds = sections.map((s) => s.sectionId);
  const seats =
    sectionIds.length > 0
      ? await Seat.find({ sectionId: { $in: sectionIds } })
          .select('seatId sectionId seatStatus')
          .lean()
      : [];

  const sectionStatusById = new Map(sections.map((s) => [s.sectionId, s.sectionStatus]));
  const statusBySeatId = new Map();
  for (const seat of seats) {
    const secActive = sectionStatusById.get(seat.sectionId) === 'ACTIVE';
    const seatActive = seat.seatStatus === 'ACTIVE';
    statusBySeatId.set(
      seat.seatId,
      auditoriumActive && secActive && seatActive ? 'AVAILABLE' : 'INACTIVE'
    );
  }
  return statusBySeatId;
}

export async function releaseHoldsForShowIds(showIds) {
  if (!showIds || showIds.length === 0) {
    return;
  }
  const activeBookings = await Booking.find({
    showId: { $in: showIds },
    bookingStatus: { $in: ['PENDING_PAYMENT', 'CONFIRMED'] }
  })
    .select('bookingId')
    .lean();

  if (activeBookings.length > 0) {
    const bookingIds = activeBookings.map((b) => b.bookingId);
    await Booking.updateMany(
      { bookingId: { $in: bookingIds } },
      { $set: { bookingStatus: 'CANCELLED', cancellationReason: 'Show cancelled' } }
    );
    await BookingSeat.updateMany(
      { bookingId: { $in: bookingIds }, seatStatus: 'BOOKED' },
      { $set: { seatStatus: 'CANCELLED' } }
    );
    await onBookingsCancelledPayments(bookingIds);
    await onBookingsCancelledTickets(bookingIds);
  }

  const shows = await Show.find({ showId: { $in: showIds } })
    .select('showId auditoriumId')
    .lean();
  const statusCacheByAuditorium = new Map();

  for (const show of shows) {
    const rowsToRelease = await ShowInventory.find({
      showId: show.showId,
      status: { $in: ['HELD', 'BOOKED'] }
    })
      .select('seatId')
      .lean();
    if (rowsToRelease.length === 0) {
      continue;
    }

    if (!statusCacheByAuditorium.has(show.auditoriumId)) {
      statusCacheByAuditorium.set(
        show.auditoriumId,
        await resolveRestorableStatusesForAuditorium(show.auditoriumId)
      );
    }
    const statusBySeatId = statusCacheByAuditorium.get(show.auditoriumId);

    const availableSeatIds = [];
    const inactiveSeatIds = [];
    for (const row of rowsToRelease) {
      const targetStatus = statusBySeatId.get(row.seatId) ?? 'INACTIVE';
      if (targetStatus === 'AVAILABLE') {
        availableSeatIds.push(row.seatId);
      } else {
        inactiveSeatIds.push(row.seatId);
      }
    }

    if (availableSeatIds.length > 0) {
      await ShowInventory.updateMany(
        {
          showId: show.showId,
          seatId: { $in: availableSeatIds },
          status: { $in: ['HELD', 'BOOKED'] }
        },
        { $set: { status: 'AVAILABLE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
      );
    }
    if (inactiveSeatIds.length > 0) {
      await ShowInventory.updateMany(
        {
          showId: show.showId,
          seatId: { $in: inactiveSeatIds },
          status: { $in: ['HELD', 'BOOKED'] }
        },
        { $set: { status: 'INACTIVE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
      );
    }
  }
}

export async function assertNoActiveHoldsForShow(showId, operation = 'modify') {
  const hasBookingHistory = await Booking.exists({ showId });
  if (hasBookingHistory) {
    throw new ConflictError(
      `Cannot ${operation} show ${showId} because booking records exist`
    );
  }
  const hasActiveHolds = await ShowInventory.exists({
    showId,
    status: 'HELD',
    holdExpiresAt: { $gt: new Date() }
  });
  if (hasActiveHolds) {
    throw new ConflictError(
      `Cannot ${operation} show ${showId} because active seat holds are in progress`
    );
  }
}

export async function assertNoActiveHoldsForAuditoriums(auditoriumIds, message) {
  if (!auditoriumIds || auditoriumIds.length === 0) {
    return;
  }
  const shows = await Show.find({ auditoriumId: { $in: auditoriumIds } })
    .select('showId')
    .lean();
  const showIds = shows.map((s) => s.showId);
  if (showIds.length === 0) {
    return;
  }
  const hasBlockingBookings = await Booking.exists({
    showId: { $in: showIds },
    bookingStatus: { $in: ['CONFIRMED', 'PENDING_PAYMENT'] }
  });
  if (hasBlockingBookings) {
    throw new ConflictError(message);
  }
  const hasActiveHolds = await ShowInventory.exists({
    showId: { $in: showIds },
    status: 'HELD',
    holdExpiresAt: { $gt: new Date() }
  });
  if (hasActiveHolds) {
    throw new ConflictError(message);
  }
}

export async function assertNoActiveHoldsForSeats(seatIds, message) {
  if (!seatIds || seatIds.length === 0) {
    return;
  }
  const hasBlockingBookingSeats = await BookingSeat.exists({
    seatId: { $in: seatIds },
    seatStatus: 'BOOKED'
  });
  if (hasBlockingBookingSeats) {
    throw new ConflictError(message);
  }
  const hasActiveHolds = await ShowInventory.exists({
    seatId: { $in: seatIds },
    status: 'HELD',
    holdExpiresAt: { $gt: new Date() }
  });
  if (hasActiveHolds) {
    throw new ConflictError(message);
  }
}
