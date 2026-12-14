import crypto from 'node:crypto';
import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { Projection } from '../metadata/metadata.model.js';
import { Movie } from '../movies/movie.model.js';
import { MovieRelease } from '../movies/movieRelease.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Section } from '../theatres/section.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import { Booking } from '../bookings/booking.model.js';
import { getHoldDurationSeconds } from '../bookings/reservationSettings.service.js';
import {
  resolveRestorableStatusesForAuditorium,
  withShowLock
} from './show.guards.js';
import { Show } from './show.model.js';
import { ShowInventory } from './showInventory.model.js';
import { ShowSectionPrice } from './showSectionPrice.model.js';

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

async function getHoldTtlSeconds() {
  return getHoldDurationSeconds();
}

async function releaseHoldGroupRespectingParents(showId, auditoriumId, holdId, { onlyIfExpiredAt = null } = {}) {
  const groupRows = await ShowInventory.find({ showId, holdId, status: 'HELD' })
    .select('seatId holdExpiresAt')
    .lean();
  if (groupRows.length === 0) {
    return false;
  }

  if (onlyIfExpiredAt) {
    const stillActive = groupRows.some(
      (r) => r.holdExpiresAt && r.holdExpiresAt > onlyIfExpiredAt
    );
    if (stillActive) {
      return false;
    }
  }

  const restorable = await resolveRestorableStatusesForAuditorium(auditoriumId);
  const availableIds = [];
  const inactiveIds = [];
  for (const row of groupRows) {
    const targetStatus = restorable.get(row.seatId) ?? 'INACTIVE';
    if (targetStatus === 'AVAILABLE') {
      availableIds.push(row.seatId);
    } else {
      inactiveIds.push(row.seatId);
    }
  }

  if (availableIds.length > 0) {
    const filter = { showId, holdId, status: 'HELD', seatId: { $in: availableIds } };
    if (onlyIfExpiredAt) {
      filter.holdExpiresAt = { $lte: onlyIfExpiredAt };
    }
    await ShowInventory.updateMany(filter, {
      $set: { status: 'AVAILABLE', holdId: null, heldByUserId: null, holdExpiresAt: null }
    });
  }
  if (inactiveIds.length > 0) {
    const filter = { showId, holdId, status: 'HELD', seatId: { $in: inactiveIds } };
    if (onlyIfExpiredAt) {
      filter.holdExpiresAt = { $lte: onlyIfExpiredAt };
    }
    await ShowInventory.updateMany(filter, {
      $set: { status: 'INACTIVE', holdId: null, heldByUserId: null, holdExpiresAt: null }
    });
  }
  return true;
}

async function validateEligiblePricingAndQuotes(show, sortedSeatIds, seatMap) {
  const sections = await Section.find({ auditoriumId: show.auditoriumId }).lean();
  const activeSections = sections.filter((s) => s.sectionStatus === 'ACTIVE');

  const pricingDocs = await ShowSectionPrice.find({ showId: show.showId }).lean();
  const priceBySectionId = new Map(pricingDocs.map((p) => [p.sectionId, p.price]));

  for (const sec of activeSections) {
    const hasActiveSeat = await Seat.exists({ sectionId: sec.sectionId, seatStatus: 'ACTIVE' });
    if (hasActiveSeat) {
      const price = priceBySectionId.get(sec.sectionId);
      if (price === undefined || price === null || Number(price) <= 0) {
        throw new ConflictError(
          `Pricing not configured for active section ${sec.sectionId} in show ${show.showId}`
        );
      }
    }
  }

  const quotes = [];
  let totalCents = 0;
  for (const seatId of sortedSeatIds) {
    const seat = seatMap.get(seatId);
    const price = priceBySectionId.get(seat.sectionId);
    if (price === undefined || price === null || Number(price) <= 0) {
      throw new ConflictError(
        `Pricing not configured for section ${seat.sectionId} in show ${show.showId}`
      );
    }
    quotes.push({
      seatId,
      sectionId: seat.sectionId,
      price: Number(Number(price).toFixed(2))
    });
    totalCents += Math.round(Number(price) * 100);
  }

  return {
    quotes,
    totalAmount: Number((totalCents / 100).toFixed(2))
  };
}

export async function acquireHold(showId, authUserId, seatIds) {
  const sortedSeatIds = [...seatIds].sort((a, b) => a - b);

  return withShowLock(showId, async () => {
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
      throw new ConflictError(`Theatre ${theatre.theatreId} is ${theatre.theatreStatus} and cannot accept holds`);
    }
    if (!auditorium || auditorium.auditoriumStatus !== 'ACTIVE') {
      throw new ConflictError(`Auditorium ${show.auditoriumId} is not ACTIVE and cannot accept holds`);
    }

    if (show.showStatus !== 'SCHEDULED') {
      throw new ConflictError(`Show is not open for booking/holds (status: ${show.showStatus})`);
    }
    if (schedule.scheduleStatus !== 'ACTIVE') {
      throw new ConflictError(
        `Cannot acquire hold for schedule ${schedule.scheduleId} with status: ${schedule.scheduleStatus}`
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
        `Cannot acquire hold because show ${showId} has already started (start time: ${show.showDate}T${show.showStartTime})`
      );
    }

    const requestedSeats = await Seat.find({ seatId: { $in: sortedSeatIds } }).lean();
    const seatMap = new Map(requestedSeats.map((s) => [s.seatId, s]));
    if (seatMap.size !== sortedSeatIds.length) {
      const missingId = sortedSeatIds.find((id) => !seatMap.has(id));
      throw new ValidationError(`Seat ${missingId} does not exist in show inventory`);
    }

    const sectionIds = [...new Set(requestedSeats.map((s) => s.sectionId))];
    const sections = await Section.find({ sectionId: { $in: sectionIds } }).lean();
    const sectionMap = new Map(sections.map((s) => [s.sectionId, s]));

    for (const seatId of sortedSeatIds) {
      const seat = seatMap.get(seatId);
      const section = sectionMap.get(seat.sectionId);
      if (!section || section.auditoriumId !== show.auditoriumId) {
        throw new ValidationError(
          `Seat ${seatId} does not belong to auditorium ${show.auditoriumId}`
        );
      }
      if (section.sectionStatus !== 'ACTIVE') {
        throw new ConflictError(
          `Section ${section.sectionId} is ${section.sectionStatus} and cannot be held`
        );
      }
      if (seat.seatStatus !== 'ACTIVE') {
        throw new ConflictError(
          `Seat ${seat.seatId} is ${seat.seatStatus} and cannot be held`
        );
      }
    }

    const { quotes, totalAmount } = await validateEligiblePricingAndQuotes(
      show,
      sortedSeatIds,
      seatMap
    );

    const now = new Date();
    let inventoryRows = await ShowInventory.find({
      showId,
      seatId: { $in: sortedSeatIds }
    })
      .sort({ seatId: 1 })
      .lean();
    let invBySeatId = new Map(inventoryRows.map((r) => [r.seatId, r]));

    for (const seatId of sortedSeatIds) {
      if (!invBySeatId.has(seatId)) {
        throw new ValidationError(`Seat ${seatId} does not exist in show inventory`);
      }
    }

    const expiredHoldIds = new Set();
    for (const seatId of sortedSeatIds) {
      const row = invBySeatId.get(seatId);
      if (row.status === 'INACTIVE') {
        throw new ConflictError('One or more selected seats are inactive');
      }
      if (row.status === 'BOOKED') {
        throw new ConflictError('One or more selected seats are already booked');
      }
      if (row.status === 'HELD') {
        if (row.holdExpiresAt && row.holdExpiresAt > now) {
          throw new ConflictError('One or more selected seats are already held');
        }
        if (row.holdId) {
          expiredHoldIds.add(row.holdId);
        }
      }
    }

    if (expiredHoldIds.size > 0) {
      for (const expiredId of expiredHoldIds) {
        await releaseHoldGroupRespectingParents(showId, show.auditoriumId, expiredId, {
          onlyIfExpiredAt: now
        });
      }
      inventoryRows = await ShowInventory.find({
        showId,
        seatId: { $in: sortedSeatIds }
      })
        .sort({ seatId: 1 })
        .lean();
      invBySeatId = new Map(inventoryRows.map((r) => [r.seatId, r]));
    }

    for (const seatId of sortedSeatIds) {
      const row = invBySeatId.get(seatId);
      if (row.status !== 'AVAILABLE') {
        throw new ConflictError('One or more selected seats are already held');
      }
    }

    const ttlSeconds = await getHoldTtlSeconds();
    const holdId = crypto.randomUUID();
    const expiresAt = new Date(now.getTime() + ttlSeconds * 1000);

    const updateResult = await ShowInventory.updateMany(
      {
        showId,
        seatId: { $in: sortedSeatIds },
        status: 'AVAILABLE'
      },
      {
        $set: {
          status: 'HELD',
          holdId,
          heldByUserId: authUserId,
          holdExpiresAt: expiresAt
        }
      }
    );

    if (updateResult.modifiedCount !== sortedSeatIds.length) {
      await ShowInventory.updateMany(
        { showId, holdId },
        {
          $set: {
            status: 'AVAILABLE',
            holdId: null,
            heldByUserId: null,
            holdExpiresAt: null
          }
        }
      );
      throw new ConflictError('One or more selected seats are already held');
    }

    return {
      holdId,
      showId,
      userId: authUserId,
      seatIds: sortedSeatIds,
      quotes,
      totalAmount,
      expiresAt: expiresAt.toISOString()
    };
  });
}

export async function getHoldSession(showId, holdId, authUserId) {
  const rows = await ShowInventory.find({ showId, holdId }).sort({ seatId: 1 }).lean();
  if (rows.length === 0) {
    const convertedBooking = await Booking.findOne({ holdId }).lean();
    if (convertedBooking) {
      if (convertedBooking.userId !== authUserId) {
        throw new ForbiddenError(`Hold does not belong to user ${authUserId}`);
      }
      return {
        holdId,
        userId: authUserId,
        showId,
        status: 'CONVERTED',
        seatIds: [],
        quotes: [],
        totalAmount:
          convertedBooking.totalAmount !== undefined && convertedBooking.totalAmount !== null
            ? Number(convertedBooking.totalAmount).toFixed(2)
            : '0.00',
        expiresAt: Date.now()
      };
    }
    throw new NotFoundError(`Hold session not found or already expired: ${holdId}`);
  }

  const first = rows[0];
  if (first.heldByUserId !== authUserId) {
    throw new ForbiddenError(`Hold does not belong to user ${authUserId}`);
  }

  const now = new Date();
  if (
    first.status !== 'HELD' ||
    !first.holdExpiresAt ||
    first.holdExpiresAt <= now
  ) {
    throw new NotFoundError(`Hold session not found or already expired: ${holdId}`);
  }

  const seatIds = rows.map((r) => r.seatId).sort((a, b) => a - b);
  const [seats, pricingDocs] = await Promise.all([
    Seat.find({ seatId: { $in: seatIds } }).select('seatId sectionId').lean(),
    ShowSectionPrice.find({ showId }).sort({ sectionId: 1 }).lean()
  ]);

  const seatMap = new Map(seats.map((s) => [s.seatId, s]));
  const priceMap = new Map(pricingDocs.map((p) => [p.sectionId, p.price]));

  const quotes = [];
  let totalCents = 0;
  for (const seatId of seatIds) {
    const seat = seatMap.get(seatId);
    const price = seat ? priceMap.get(seat.sectionId) : undefined;
    if (price === undefined || price === null) {
      throw new ConflictError(
        `Pricing not configured for section ${seat?.sectionId ?? 'unknown'} in show ${showId}`
      );
    }
    const fixed = Number(price).toFixed(2);
    quotes.push({
      seatId,
      sectionId: seat.sectionId,
      price: fixed
    });
    totalCents += Math.round(Number(price) * 100);
  }

  return {
    holdId,
    userId: authUserId,
    showId,
    status: 'HELD',
    seatIds,
    quotes,
    totalAmount: (totalCents / 100).toFixed(2),
    expiresAt: first.holdExpiresAt.getTime()
  };
}

export async function releaseHold(showId, holdId, authUserId) {
  return withShowLock(showId, async () => {
    const rows = await ShowInventory.find({ showId, holdId }).sort({ seatId: 1 }).lean();
    if (rows.length === 0) {
      throw new NotFoundError(`Hold session not found or already expired: ${holdId}`);
    }

    const first = rows[0];
    if (first.heldByUserId !== authUserId) {
      throw new ForbiddenError(`Hold does not belong to user ${authUserId}`);
    }

    const show = await Show.findOne({ showId }).select('auditoriumId').lean();
    const auditoriumId = show?.auditoriumId;
    const now = new Date();

    for (const row of rows) {
      if (row.status === 'BOOKED') {
        throw new ConflictError('Hold is already booked');
      }
      if (row.status !== 'HELD') {
        throw new ConflictError('Hold is in an invalid state for release');
      }
      if (!row.holdExpiresAt || row.holdExpiresAt <= now) {
        if (auditoriumId) {
          await releaseHoldGroupRespectingParents(showId, auditoriumId, holdId);
        } else {
          await ShowInventory.updateMany(
            { showId, holdId, status: 'HELD' },
            { $set: { status: 'AVAILABLE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
          );
        }
        throw new NotFoundError(`Hold session expired: ${holdId}`);
      }
    }

    if (auditoriumId) {
      await releaseHoldGroupRespectingParents(showId, auditoriumId, holdId);
    } else {
      await ShowInventory.updateMany(
        { showId, holdId, status: 'HELD' },
        { $set: { status: 'AVAILABLE', holdId: null, heldByUserId: null, holdExpiresAt: null } }
      );
    }
  });
}

export async function reclaimExpiredHoldsBatch(batchSize = 50) {
  const now = new Date();
  const limit = Math.max(1, batchSize);
  const expiredCandidates = await ShowInventory.aggregate([
    {
      $match: {
        status: 'HELD',
        holdId: { $ne: null },
        holdExpiresAt: { $lte: now }
      }
    },
    {
      $group: {
        _id: '$holdId',
        showId: { $first: '$showId' }
      }
    },
    { $limit: limit }
  ]);

  let reclaimed = 0;
  for (const candidate of expiredCandidates) {
    const holdId = candidate._id;
    const showId = candidate.showId;
    await withShowLock(showId, async () => {
      const show = await Show.findOne({ showId }).select('auditoriumId').lean();
      if (!show) {
        return;
      }
      const didReclaim = await releaseHoldGroupRespectingParents(showId, show.auditoriumId, holdId, {
        onlyIfExpiredAt: new Date()
      });
      if (didReclaim) {
        reclaimed += 1;
      }
    });
  }
  return reclaimed;
}
