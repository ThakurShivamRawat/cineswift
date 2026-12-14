import crypto from 'node:crypto';
import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Booking } from '../bookings/booking.model.js';
import { BookingSeat } from '../bookings/bookingSeat.model.js';
import { Movie } from '../movies/movie.model.js';
import { Show } from '../shows/show.model.js';
import { Auditorium } from '../theatres/auditorium.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import { Ticket } from './ticket.model.js';
import { generateTicketPdfBuffer } from './ticketPdf.js';

function toTicketResponse(ticket) {
  return {
    ticketId: ticket.ticketId,
    ticketNumber: ticket.ticketNumber,
    bookingId: ticket.bookingId,
    userId: ticket.userId,
    showId: ticket.showId,
    status: ticket.status,
    issuedAt: ticket.issuedAt ? new Date(ticket.issuedAt).toISOString() : null
  };
}

export function computeTicketVerificationState({ ticketStatus, bookingStatus, showStatus }) {
  const valid =
    ticketStatus === 'ACTIVE' &&
    bookingStatus === 'CONFIRMED' &&
    showStatus !== 'COMPLETED' &&
    showStatus !== 'CANCELLED';

  const reportedStatus =
    bookingStatus === 'CANCELLED' || showStatus === 'CANCELLED' ? 'CANCELLED' : ticketStatus;

  return { valid, reportedStatus };
}

async function resolveTicketDisplayContext(booking, showId) {
  const show = await Show.findOne({ showId }).lean();
  if (!show) {
    throw new NotFoundError(`Show not found for ticket: ${showId}`);
  }

  const [movie, auditorium, bookingSeats] = await Promise.all([
    Movie.findOne({ movieId: show.movieId }).lean(),
    Auditorium.findOne({ auditoriumId: show.auditoriumId }).lean(),
    BookingSeat.find({ bookingId: booking.bookingId }).sort({ seatId: 1 }).lean()
  ]);

  if (!movie) {
    throw new NotFoundError(`Movie not found with id: ${show.movieId}`);
  }
  if (!auditorium) {
    throw new NotFoundError(`Auditorium not found with id: ${show.auditoriumId}`);
  }

  const theatre = await Theatre.findOne({ theatreId: auditorium.theatreId }).lean();
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${auditorium.theatreId}`);
  }

  const seatIds = bookingSeats.map((s) => s.seatId);
  const seats =
    seatIds.length > 0
      ? await Seat.find({ seatId: { $in: seatIds } })
          .select('seatId rowName seatPosition')
          .lean()
      : [];
  const seatMap = new Map(seats.map((s) => [s.seatId, s]));

  const seatNumbers = bookingSeats.map((bs) => {
    const seat = seatMap.get(bs.seatId);
    if (!seat) {
      throw new NotFoundError(`Seat not found with id: ${bs.seatId}`);
    }
    return `${seat.rowName}${seat.seatPosition}`;
  });

  return { show, movie, auditorium, theatre, seatNumbers };
}

export async function issueTicket(bookingId) {
  if (bookingId == null) {
    throw new ValidationError('Booking ID must not be null');
  }

  const existing = await Ticket.findOne({ bookingId }).lean();
  if (existing) {
    return toTicketResponse(existing);
  }

  const booking = await Booking.findOne({ bookingId }).lean();
  if (!booking) {
    throw new NotFoundError(`Booking not found: ${bookingId}`);
  }

  const ticketNumber = `TKT-${crypto.randomUUID().replace(/-/g, '').toUpperCase()}`;
  const ticketId = await getNextSequence('tickets');

  try {
    const created = await Ticket.create({
      ticketId,
      ticketNumber,
      bookingId,
      userId: booking.userId,
      showId: booking.showId,
      status: 'ACTIVE',
      issuedAt: new Date()
    });
    return toTicketResponse(created.toObject());
  } catch (err) {
    if (err?.code === 11000) {
      const recovered = await Ticket.findOne({ bookingId }).lean();
      if (recovered) {
        return toTicketResponse(recovered);
      }
    }
    throw err;
  }
}

export async function onBookingsCancelledTickets(bookingIds) {
  if (!bookingIds || bookingIds.length === 0) {
    return;
  }
  await Ticket.updateMany(
    {
      bookingId: { $in: bookingIds },
      status: { $ne: 'CANCELLED' }
    },
    { $set: { status: 'CANCELLED' } }
  );
}

export async function getTicketByBookingId(bookingId, authUserId, { isAdmin = false } = {}) {
  const ticket = await Ticket.findOne({ bookingId }).lean();
  if (!ticket) {
    throw new NotFoundError(`Ticket not found for booking: ${bookingId}`);
  }
  if (!isAdmin && ticket.userId !== authUserId) {
    throw new ForbiddenError('Ticket does not belong to authenticated user');
  }
  return toTicketResponse(ticket);
}

export async function generateTicketPdf(bookingId, authUserId, { isAdmin = false } = {}) {
  const ticket = await Ticket.findOne({ bookingId }).lean();
  if (!ticket) {
    throw new NotFoundError(`Ticket not found for booking: ${bookingId}`);
  }
  if (!isAdmin && ticket.userId !== authUserId) {
    throw new ForbiddenError('Ticket does not belong to authenticated user');
  }

  const booking = await Booking.findOne({ bookingId }).lean();
  if (!booking) {
    throw new NotFoundError(`Booking not found: ${bookingId}`);
  }
  if (ticket.status === 'CANCELLED' || booking.bookingStatus !== 'CONFIRMED') {
    throw new ConflictError('Ticket is cancelled and cannot be generated');
  }

  const { show, movie, auditorium, theatre, seatNumbers } = await resolveTicketDisplayContext(
    booking,
    booking.showId
  );

  const verificationData = `CINESWIFT:TKT=${ticket.ticketNumber}|BKG=${booking.bookingReference}`;

  return generateTicketPdfBuffer({
    ticketNumber: ticket.ticketNumber,
    bookingReference: booking.bookingReference,
    movieTitle: movie.movieTitle,
    theatreName: theatre.theatreName,
    auditoriumName: auditorium.auditoriumName,
    showDate: show.showDate,
    showStartTime: show.showStartTime,
    seatNumbers,
    totalAmount: booking.totalAmount,
    currency: 'INR',
    verificationData
  });
}

export async function verifyTicket(ticketNumber) {
  if (typeof ticketNumber !== 'string' || ticketNumber.trim().length === 0) {
    return { valid: false };
  }

  const normalizedNumber = ticketNumber.trim();
  const ticket = await Ticket.findOne({ ticketNumber: normalizedNumber }).lean();
  if (!ticket) {
    return {
      valid: false,
      ticketNumber: normalizedNumber
    };
  }

  const booking = await Booking.findOne({ bookingId: ticket.bookingId }).lean();
  if (!booking) {
    throw new NotFoundError(`Booking not found for ticket: ${ticket.bookingId}`);
  }

  const { show, movie, auditorium, theatre, seatNumbers } = await resolveTicketDisplayContext(
    booking,
    ticket.showId
  );

  const { valid, reportedStatus } = computeTicketVerificationState({
    ticketStatus: ticket.status,
    bookingStatus: booking.bookingStatus,
    showStatus: show.showStatus
  });

  return {
    valid,
    ticketNumber: ticket.ticketNumber,
    bookingReference: booking.bookingReference,
    showId: ticket.showId,
    movieTitle: movie.movieTitle,
    theatreName: theatre.theatreName,
    auditoriumName: auditorium.auditoriumName,
    showDate: show.showDate,
    showStartTime: show.showStartTime,
    seatNumbers,
    ticketStatus: reportedStatus,
    issuedAt: ticket.issuedAt ? new Date(ticket.issuedAt).toISOString() : null
  };
}
