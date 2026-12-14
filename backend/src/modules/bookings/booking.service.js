import crypto from 'node:crypto';
import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Projection } from '../metadata/metadata.model.js';
import { Movie } from '../movies/movie.model.js';
import { MovieRelease } from '../movies/movieRelease.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Section } from '../theatres/section.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import {
  resolveRestorableStatusesForAuditorium,
  withShowLock
} from '../shows/show.guards.js';
import { Show } from '../shows/show.model.js';
import { ShowInventory } from '../shows/showInventory.model.js';
import { ShowSectionPrice } from '../shows/showSectionPrice.model.js';
import {
  getPaymentStatusSummary,
  onBookingsCancelledPayments
} from '../payments/paymentRefund.service.js';
import { onBookingsCancelledTickets } from '../tickets/ticket.service.js';
import { Booking } from './booking.model.js';
import { BookingSeat } from './bookingSeat.model.js';
import { getPaymentDeadlineSecondsFromSettings } from './reservationSettings.service.js';

function getCurrentIstDateTime() {
  const ist = new Date(Date.now() + 330 * 60 * 1000);
  return {
    date: ist.toISOString().slice(0, 10),
    time: ist.toISOString().slice(11, 19),
    ms: ist.getTime()
  };
}

function toShowStartMs(showDate, showStartTime) {
  return Date.parse(`${showDate}T${showStartTime}Z`);
}

async function getPaymentDeadlineSeconds() {
  return getPaymentDeadlineSecondsFromSettings();
}

async function releaseHoldGroupRespectingParents(showId, auditoriumId, holdId) {
  const holdRows = await ShowInventory.find({ showId, holdId, status: 'HELD' })
    .select('seatId')
    .lean();
  if (holdRows.length === 0) {
    return;
  }
  const restorable = await resolveRestorableStatusesForAuditorium(auditoriumId);
  const availableIds = [];
  const inactiveIds = [];
  for (const row of holdRows) {
    if ((restorable.get(row.seatId) ?? 'INACTIVE') === 'AVAILABLE') {
      availableIds.push(row.seatId);
    } else {
      inactiveIds.push(row.seatId);
    }
  }
  if (availableIds.length > 0) {
    await ShowInventory.updateMany(
      { showId, holdId, status: 'HELD', seatId: { $in: availableIds } },
      { $set: { status: 'AVAILABLE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
    );
  }
  if (inactiveIds.length > 0) {
    await ShowInventory.updateMany(
      { showId, holdId, status: 'HELD', seatId: { $in: inactiveIds } },
      { $set: { status: 'INACTIVE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
    );
  }
}

async function releaseBookedRowsRespectingParents(showId, auditoriumId, bookingSeats) {
  const inventoryIds = bookingSeats
    .map((s) => s.showInventoryId)
    .filter((id) => id !== null && id !== undefined);
  const seatIds = bookingSeats.map((s) => s.seatId);
  const filter =
    inventoryIds.length > 0
      ? { showId, showInventoryId: { $in: inventoryIds }, status: 'BOOKED' }
      : { showId, seatId: { $in: seatIds }, status: 'BOOKED' };

  const bookedRows = await ShowInventory.find(filter).select('seatId').lean();
  if (bookedRows.length === 0) {
    return;
  }

  const restorable = await resolveRestorableStatusesForAuditorium(auditoriumId);
  const availableIds = [];
  const inactiveIds = [];
  for (const row of bookedRows) {
    if ((restorable.get(row.seatId) ?? 'INACTIVE') === 'AVAILABLE') {
      availableIds.push(row.seatId);
    } else {
      inactiveIds.push(row.seatId);
    }
  }

  if (availableIds.length > 0) {
    await ShowInventory.updateMany(
      { ...filter, seatId: { $in: availableIds } },
      { $set: { status: 'AVAILABLE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
    );
  }
  if (inactiveIds.length > 0) {
    await ShowInventory.updateMany(
      { ...filter, seatId: { $in: inactiveIds } },
      { $set: { status: 'INACTIVE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
    );
  }
}

export async function toBookingResponse(booking, bookingSeats) {
  const sortedSeats = [...bookingSeats].sort((a, b) => a.seatId - b.seatId);
  const seatIds = [...new Set(sortedSeats.map((s) => s.seatId))];
  const sectionIds = [...new Set(sortedSeats.map((s) => s.sectionId))];

  const [seatDocs, sectionDocs, show] = await Promise.all([
    seatIds.length > 0 ? Seat.find({ seatId: { $in: seatIds } }).lean() : [],
    sectionIds.length > 0 ? Section.find({ sectionId: { $in: sectionIds } }).lean() : [],
    Show.findOne({ showId: booking.showId }).lean()
  ]);

  const seatById = new Map(seatDocs.map((s) => [s.seatId, s]));
  const sectionById = new Map(sectionDocs.map((s) => [s.sectionId, s]));

  const seatResponses = sortedSeats.map((bs) => {
    const seat = seatById.get(bs.seatId);
    const section = sectionById.get(bs.sectionId);
    const rowName = seat?.rowName ?? null;
    const seatPosition = seat?.seatPosition ?? null;
    const sectionName = section?.sectionName ?? null;
    const seatLabel =
      rowName !== null && seatPosition !== null
        ? `${sectionName ? `${sectionName} - ` : ''}${rowName}${seatPosition}`
        : `Seat ${bs.seatId}`;
    return {
      bookingSeatId: bs.bookingSeatId,
      seatId: bs.seatId,
      sectionId: bs.sectionId,
      price: bs.price,
      seatStatus: bs.seatStatus,
      rowName,
      seatPosition,
      sectionName,
      seatLabel
    };
  });

  const showStatus = show?.showStatus ?? null;
  const effectiveCancellationReason =
    showStatus === 'CANCELLED' && show?.cancellationReason
      ? show.cancellationReason
      : booking.cancellationReason ?? null;

  let canCancel = false;
  if (booking.bookingStatus === 'CONFIRMED' && show && showStatus === 'SCHEDULED') {
    const istNow = getCurrentIstDateTime();
    canCancel = istNow.ms < toShowStartMs(show.showDate, show.showStartTime);
  }

  const paymentSummary = await getPaymentStatusSummary(booking.bookingId);

  return {
    bookingId: booking.bookingId,
    bookingReference: booking.bookingReference,
    holdId: booking.holdId,
    userId: booking.userId,
    showId: booking.showId,
    bookingStatus: booking.bookingStatus,
    paymentDeadline: booking.paymentDeadline ? booking.paymentDeadline.toISOString() : null,
    cancellationReason: effectiveCancellationReason,
    totalAmount: booking.totalAmount,
    bookingTime: booking.bookingTime.toISOString(),
    seats: seatResponses,
    showStatus,
    paymentStatus: paymentSummary.paymentStatus,
    refundStatus: paymentSummary.refundStatus,
    canCancel
  };
}

export async function createBooking(showId, holdId, authUserId) {
  const existingPre = await Booking.findOne({ holdId }).lean();
  if (existingPre) {
    if (existingPre.userId !== authUserId) {
      throw new ConflictError("Hold is already associated with another customer's booking");
    }
    if (existingPre.showId !== showId) {
      throw new ConflictError('Booking show mismatch');
    }
    const existingSeats = await BookingSeat.find({ bookingId: existingPre.bookingId })
      .sort({ seatId: 1 })
      .lean();
    return toBookingResponse(existingPre, existingSeats);
  }

  return withShowLock(showId, async () => {
    const existingLocked = await Booking.findOne({ holdId }).lean();
    if (existingLocked) {
      if (existingLocked.userId !== authUserId) {
        throw new ConflictError("Hold is already associated with another customer's booking");
      }
      if (existingLocked.showId !== showId) {
        throw new ConflictError('Booking show mismatch');
      }
      const existingSeats = await BookingSeat.find({ bookingId: existingLocked.bookingId })
        .sort({ seatId: 1 })
        .lean();
      return toBookingResponse(existingLocked, existingSeats);
    }

    const show = await Show.findOne({ showId }).lean();
    if (!show) {
      throw new NotFoundError(`Show not found with id: ${showId}`);
    }

    const schedule = await Schedule.findOne({ scheduleId: show.scheduleId }).lean();
    if (!schedule) {
      throw new NotFoundError(`Schedule with id ${show.scheduleId} not found`);
    }

    const [theatre, auditorium] = await Promise.all([
      Theatre.findOne({ theatreId: schedule.theatreId }).lean(),
      Auditorium.findOne({ auditoriumId: show.auditoriumId }).lean()
    ]);

    if (!theatre || theatre.theatreStatus === 'DELETED') {
      throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
    }
    if (theatre.theatreStatus !== 'ACTIVE') {
      throw new ConflictError(
        `Theatre ${theatre.theatreId} is ${theatre.theatreStatus} and cannot accept bookings`
      );
    }
    if (!auditorium || auditorium.auditoriumStatus !== 'ACTIVE') {
      throw new ConflictError(
        `Auditorium ${show.auditoriumId} is not ACTIVE and cannot accept bookings`
      );
    }
    if (show.showStatus !== 'SCHEDULED') {
      throw new ConflictError(`Show is not open for booking (status: ${show.showStatus})`);
    }
    if (schedule.scheduleStatus !== 'ACTIVE') {
      throw new ConflictError(
        `Cannot create booking for schedule ${schedule.scheduleId} with status: ${schedule.scheduleStatus}`
      );
    }

    const [movie, release, projection] = await Promise.all([
      Movie.findOne({ movieId: show.movieId }).lean(),
      MovieRelease.findOne({ movieId: show.movieId, movieReleaseId: show.movieReleaseId }).lean(),
      Projection.findOne({ projectionId: show.projectionId }).lean()
    ]);
    if (!movie || movie.movieStatus !== 'ACTIVE') {
      throw new ConflictError(`Movie ${show.movieId} is not ACTIVE`);
    }
    if (!release || release.releaseStatus !== 'ACTIVE') {
      throw new ConflictError(`Movie release ${show.movieReleaseId} is not ACTIVE`);
    }
    if (!projection || projection.projectionStatus !== 'ACTIVE') {
      throw new ConflictError(`Projection ${show.projectionId} is not ACTIVE`);
    }

    const istNow = getCurrentIstDateTime();
    if (istNow.date < schedule.bookingStartDate) {
      throw new ConflictError(
        `Booking has not opened yet for this schedule (booking opens: ${schedule.bookingStartDate}, current date: ${istNow.date})`
      );
    }
    if (istNow.ms >= toShowStartMs(show.showDate, show.showStartTime)) {
      throw new ConflictError(
        `Cannot create booking because show ${showId} has already started (start time: ${show.showDate}T${show.showStartTime})`
      );
    }

    const inventoryRows = await ShowInventory.find({ showId, holdId }).sort({ seatId: 1 }).lean();
    if (inventoryRows.length === 0) {
      throw new NotFoundError(`Hold session not found or already expired: ${holdId}`);
    }

    if (inventoryRows.length > 10) {
      throw new ValidationError('Hold contains more than maximum allowed seats (10)');
    }

    const first = inventoryRows[0];
    if (first.heldByUserId !== authUserId) {
      throw new ForbiddenError(`Hold does not belong to user ${authUserId}`);
    }
    if (first.showId !== showId) {
      throw new ConflictError(`Hold does not belong to show ${showId}`);
    }

    const now = new Date();
    for (const row of inventoryRows) {
      if (row.status === 'BOOKED') {
        throw new ConflictError('Hold is already booked');
      }
      if (row.status !== 'HELD') {
        throw new ConflictError(`Hold is not in a valid state for booking: ${row.status}`);
      }
      if (!row.holdExpiresAt || row.holdExpiresAt <= now) {
        await releaseHoldGroupRespectingParents(showId, show.auditoriumId, holdId);
        throw new NotFoundError(`Hold session expired: ${holdId}`);
      }
    }

    // Validate section/seat active status & pricing completeness
    const auditoriumSections = await Section.find({ auditoriumId: show.auditoriumId }).lean();
    const pricingDocs = await ShowSectionPrice.find({ showId }).lean();
    const priceBySectionId = new Map(pricingDocs.map((p) => [p.sectionId, p.price]));

    for (const sec of auditoriumSections) {
      if (sec.sectionStatus !== 'ACTIVE') {
        continue;
      }
      const hasActiveSeat = await Seat.exists({ sectionId: sec.sectionId, seatStatus: 'ACTIVE' });
      if (hasActiveSeat) {
        const secPrice = priceBySectionId.get(sec.sectionId);
        if (secPrice === undefined || secPrice === null || Number(secPrice) <= 0) {
          throw new ConflictError(
            `Pricing not configured for active section ${sec.sectionId} in show ${showId}`
          );
        }
      }
    }

    const heldSeatIds = inventoryRows.map((r) => r.seatId);
    const heldSeats = await Seat.find({ seatId: { $in: heldSeatIds } }).lean();
    const seatById = new Map(heldSeats.map((s) => [s.seatId, s]));
    const sectionById = new Map(auditoriumSections.map((s) => [s.sectionId, s]));

    let totalCents = 0;
    const seatItemsToSave = [];
    for (const inv of inventoryRows) {
      const seat = seatById.get(inv.seatId);
      if (!seat || seat.seatStatus !== 'ACTIVE') {
        throw new ConflictError(
          `Seat ${inv.seatId} is ${seat?.seatStatus ?? 'MISSING'} and cannot be booked`
        );
      }
      const section = sectionById.get(seat.sectionId);
      if (!section || section.sectionStatus !== 'ACTIVE') {
        throw new ConflictError(
          `Section ${seat.sectionId} is ${section?.sectionStatus ?? 'MISSING'} and cannot be booked`
        );
      }
      const price = priceBySectionId.get(seat.sectionId);
      if (price === undefined || price === null) {
        throw new ConflictError(
          `Pricing not configured for section ${seat.sectionId} in show ${showId}`
        );
      }
      const normalizedPrice = Number(Number(price).toFixed(2));
      totalCents += Math.round(normalizedPrice * 100);
      seatItemsToSave.push({
        seatId: inv.seatId,
        sectionId: seat.sectionId,
        showInventoryId: inv.showInventoryId,
        price: normalizedPrice
      });
    }

    const totalAmount = Number((totalCents / 100).toFixed(2));
    const originalHoldExpiresAt = first.holdExpiresAt;

    // Atomically transition ShowInventory rows HELD -> BOOKED
    const invUpdate = await ShowInventory.updateMany(
      { showId, holdId, status: 'HELD', holdExpiresAt: { $gt: now } },
      { $set: { status: 'BOOKED', holdId: null, heldByUserId: null, holdExpiresAt: null } }
    );
    if (invUpdate.modifiedCount !== inventoryRows.length) {
      await ShowInventory.updateMany(
        { showId, seatId: { $in: heldSeatIds }, status: 'BOOKED', holdId: null },
        {
          $set: {
            status: 'HELD',
            holdId,
            heldByUserId: authUserId,
            holdExpiresAt: originalHoldExpiresAt
          }
        }
      );
      throw new ConflictError('Hold state changed concurrently; please retry');
    }

    const paymentDeadlineSeconds = await getPaymentDeadlineSeconds();
    const paymentDeadline = new Date(now.getTime() + paymentDeadlineSeconds * 1000);
    const bookingId = await getNextSequence('bookings');
    const bookingReference = `BKG-${crypto.randomUUID().replaceAll('-', '').slice(0, 8).toUpperCase()}`;

    let createdBooking;
    const savedSeats = [];
    try {
      createdBooking = await Booking.create({
        bookingId,
        bookingReference,
        holdId,
        userId: authUserId,
        showId,
        bookingStatus: 'PENDING_PAYMENT',
        cancellationReason: null,
        totalAmount,
        bookingTime: now,
        paymentDeadline
      });

      for (const item of seatItemsToSave) {
        const bookingSeatId = await getNextSequence('booking_seats');
        const createdSeat = await BookingSeat.create({
          bookingSeatId,
          bookingId,
          showId,
          seatId: item.seatId,
          sectionId: item.sectionId,
          showInventoryId: item.showInventoryId,
          price: item.price,
          seatStatus: 'BOOKED'
        });
        savedSeats.push(createdSeat.toObject());
      }
    } catch (err) {
      await BookingSeat.deleteMany({ bookingId }).catch(() => {});
      await Booking.deleteOne({ bookingId }).catch(() => {});
      await ShowInventory.updateMany(
        { showId, seatId: { $in: heldSeatIds }, status: 'BOOKED', holdId: null },
        {
          $set: {
            status: 'HELD',
            holdId,
            heldByUserId: authUserId,
            holdExpiresAt: originalHoldExpiresAt
          }
        }
      ).catch(() => {});
      if (err?.code === 11000) {
        throw new ConflictError('Seat or hold is already booked');
      }
      throw err;
    }

    return toBookingResponse(createdBooking.toObject(), savedSeats);
  });
}

export async function getBooking(bookingId, authUserId, { isAdmin = false } = {}) {
  const booking = await Booking.findOne({ bookingId }).lean();
  if (!booking) {
    throw new NotFoundError(`Booking not found: ${bookingId}`);
  }
  if (!isAdmin && booking.userId !== authUserId) {
    throw new ForbiddenError('Booking does not belong to authenticated user');
  }
  const seats = await BookingSeat.find({ bookingId }).sort({ seatId: 1 }).lean();
  return toBookingResponse(booking, seats);
}

export async function getMyBookings(authUserId, { page, size, status, timeline } = {}) {
  const filter = { userId: authUserId };
  if (status) {
    filter.bookingStatus = status;
  }

  const bookings = await Booking.find(filter)
    .sort({ bookingTime: -1, bookingId: -1 })
    .lean();

  const istNow = getCurrentIstDateTime();
  const responses = [];
  for (const booking of bookings) {
    const seats = await BookingSeat.find({ bookingId: booking.bookingId })
      .sort({ seatId: 1 })
      .lean();
    const resp = await toBookingResponse(booking, seats);

    if (timeline) {
      const show = await Show.findOne({ showId: booking.showId }).lean();
      if (show) {
        const showStartMs = toShowStartMs(show.showDate, show.showStartTime);
        const isUpcoming = showStartMs > istNow.ms && show.showStatus !== 'COMPLETED';
        if (timeline === 'UPCOMING' && !isUpcoming) {
          continue;
        }
        if (timeline === 'PAST' && isUpcoming) {
          continue;
        }
      }
    }
    responses.push(resp);
  }

  if (page !== undefined || size !== undefined) {
    const pageIndex = page ?? 0;
    const pageSize = size ?? 20;
    const totalElements = responses.length;
    const totalPages = pageSize > 0 ? Math.ceil(totalElements / pageSize) : 0;
    const fromIndex = Math.min(pageIndex * pageSize, totalElements);
    const toIndex = Math.min(fromIndex + pageSize, totalElements);
    return {
      content: responses.slice(fromIndex, toIndex),
      page: pageIndex,
      size: pageSize,
      totalElements,
      totalPages
    };
  }

  return responses;
}

export async function cancelBooking(
  bookingId,
  cancellationReason,
  authUserId,
  { isAdmin = false } = {}
) {
  const preBooking = await Booking.findOne({ bookingId }).select('showId').lean();
  if (!preBooking) {
    throw new NotFoundError(`Booking not found: ${bookingId}`);
  }

  return withShowLock(preBooking.showId, async () => {
    const booking = await Booking.findOne({ bookingId });
    if (!booking) {
      throw new NotFoundError(`Booking not found: ${bookingId}`);
    }
    if (!isAdmin && booking.userId !== authUserId) {
      throw new ForbiddenError('Booking does not belong to authenticated user');
    }

    const show = await Show.findOne({ showId: booking.showId }).lean();
    if (!isAdmin && show) {
      if (show.showStatus === 'COMPLETED') {
        throw new ConflictError('Cannot cancel booking for a completed show');
      }
      const istNow = getCurrentIstDateTime();
      if (istNow.ms >= toShowStartMs(show.showDate, show.showStartTime)) {
        throw new ConflictError(
          `Customer cancellation is not permitted once the show has started (start time: ${show.showDate}T${show.showStartTime})`
        );
      }
    }

    if (booking.bookingStatus === 'CANCELLED') {
      throw new ConflictError('Booking is already cancelled');
    }

    booking.bookingStatus = 'CANCELLED';
    booking.cancellationReason = cancellationReason;
    const savedBooking = await booking.save();

    await onBookingsCancelledPayments([bookingId]);
    await onBookingsCancelledTickets([bookingId]);

    const bookingSeats = await BookingSeat.find({ bookingId }).sort({ seatId: 1 });
    if (show) {
      await releaseBookedRowsRespectingParents(show.showId, show.auditoriumId, bookingSeats);
    }

    for (const seat of bookingSeats) {
      if (seat.seatStatus === 'BOOKED') {
        seat.seatStatus = 'CANCELLED';
        await seat.save();
      }
    }

    return toBookingResponse(
      savedBooking.toObject(),
      bookingSeats.map((s) => s.toObject())
    );
  });
}

export async function reclaimExpiredPendingBookingsBatch(limit = 50) {
  const now = new Date();
  const expired = await Booking.find({
    bookingStatus: 'PENDING_PAYMENT',
    paymentDeadline: { $ne: null, $lte: now }
  })
    .sort({ paymentDeadline: 1, bookingId: 1 })
    .limit(Math.max(1, limit))
    .select('bookingId showId')
    .lean();

  let reclaimed = 0;
  for (const item of expired) {
    const didReclaim = await withShowLock(item.showId, async () => {
      const booking = await Booking.findOne({ bookingId: item.bookingId });
      if (!booking || booking.bookingStatus !== 'PENDING_PAYMENT') {
        return false;
      }
      if (!booking.paymentDeadline || booking.paymentDeadline > new Date()) {
        return false;
      }

      booking.bookingStatus = 'CANCELLED';
      booking.cancellationReason = 'Payment deadline expired';
      await booking.save();

      await onBookingsCancelledPayments([booking.bookingId]);
      await onBookingsCancelledTickets([booking.bookingId]);

      const seats = await BookingSeat.find({ bookingId: booking.bookingId }).sort({ seatId: 1 });
      const show = await Show.findOne({ showId: booking.showId }).lean();
      if (show) {
        await releaseBookedRowsRespectingParents(show.showId, show.auditoriumId, seats);
      }
      for (const s of seats) {
        if (s.seatStatus === 'BOOKED') {
          s.seatStatus = 'CANCELLED';
          await s.save();
        }
      }
      return true;
    });
    if (didReclaim) {
      reclaimed += 1;
    }
  }
  return reclaimed;
}
