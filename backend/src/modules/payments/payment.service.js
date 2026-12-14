import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Booking } from '../bookings/booking.model.js';
import { withShowLock } from '../shows/show.guards.js';
import {
  chargePayment,
  generateInitialGatewayReference,
  refundPayment
} from './mockPaymentGateway.js';
import { Payment } from './payment.model.js';
import { claimAndProcessRefund } from './paymentRefund.service.js';
import { issueTicket } from '../tickets/ticket.service.js';

function toPaymentResponse(doc) {
  return {
    paymentId: doc.paymentId,
    bookingId: doc.bookingId,
    userId: doc.userId,
    amount: doc.amount,
    currency: doc.currency,
    idempotencyKey: doc.idempotencyKey,
    status: doc.status,
    refundStatus: doc.refundStatus,
    appliedToBooking: Boolean(doc.appliedToBooking),
    gatewayReference: doc.gatewayReference ?? null,
    failureReason: doc.failureReason ?? null,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

function toAdminPaymentResponse(doc) {
  return {
    paymentId: doc.paymentId,
    bookingId: doc.bookingId,
    userId: doc.userId,
    amount: doc.amount,
    currency: doc.currency,
    idempotencyKey: doc.idempotencyKey,
    status: doc.status,
    refundStatus: doc.refundStatus,
    appliedToBooking: Boolean(doc.appliedToBooking),
    gatewayReference: doc.gatewayReference ?? null,
    failureReason: doc.failureReason ?? null,
    automaticRefundAttempts: doc.automaticRefundAttempts ?? 0,
    manualRefundAttempts: doc.manualRefundAttempts ?? 0,
    lastRefundAttemptAt: doc.lastRefundAttemptAt ? doc.lastRefundAttemptAt.toISOString() : null,
    lastRefundFailureReason: doc.lastRefundFailureReason ?? null,
    lastAdminRefundUserId: doc.lastAdminRefundUserId ?? null,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

export async function initiatePayment(request, idempotencyKeyHeader, authUserId) {
  const headerKey =
    typeof idempotencyKeyHeader === 'string' && idempotencyKeyHeader.trim().length > 0
      ? idempotencyKeyHeader.trim()
      : null;
  const bodyKey =
    typeof request.idempotencyKey === 'string' && request.idempotencyKey.trim().length > 0
      ? request.idempotencyKey.trim()
      : null;

  if (headerKey && bodyKey && headerKey !== bodyKey) {
    throw new ValidationError(
      'Header Idempotency-Key and request body idempotencyKey do not match'
    );
  }

  const idempotencyKey = headerKey ?? bodyKey;
  if (!idempotencyKey) {
    throw new ValidationError(
      'Idempotency-Key is required either as an HTTP header or in the request body'
    );
  }
  if (idempotencyKey.length > 64) {
    throw new ValidationError('Idempotency key must not exceed 64 characters');
  }

  const { bookingId } = request;

  const existingPre = await Payment.findOne({ userId: authUserId, idempotencyKey }).lean();
  if (existingPre) {
    if (existingPre.bookingId !== bookingId) {
      throw new ConflictError('Idempotency key has already been used for a different booking');
    }
    return toPaymentResponse(existingPre);
  }

  const bookingLookup = await Booking.findOne({ bookingId }).select('showId').lean();
  if (!bookingLookup) {
    throw new NotFoundError(`Booking not found: ${bookingId}`);
  }

  return withShowLock(bookingLookup.showId, async () => {
    const booking = await Booking.findOne({ bookingId }).lean();
    if (!booking) {
      throw new NotFoundError(`Booking not found: ${bookingId}`);
    }
    if (booking.userId !== authUserId) {
      throw new ForbiddenError('Booking does not belong to authenticated user');
    }

    const existingLocked = await Payment.findOne({ userId: authUserId, idempotencyKey }).lean();
    if (existingLocked) {
      if (existingLocked.bookingId !== bookingId) {
        throw new ConflictError('Idempotency key has already been used for a different booking');
      }
      return toPaymentResponse(existingLocked);
    }

    const hasActiveAttempt = await Payment.exists({
      bookingId,
      status: { $in: ['INITIATED', 'PENDING'] }
    });
    if (hasActiveAttempt) {
      throw new ConflictError(`An active payment attempt already exists for booking ${bookingId}`);
    }

    if (booking.bookingStatus !== 'PENDING_PAYMENT') {
      throw new ConflictError(
        `Booking is not in PENDING_PAYMENT status: ${booking.bookingStatus}`
      );
    }

    const now = new Date();
    if (!booking.paymentDeadline || booking.paymentDeadline <= now) {
      throw new ConflictError(`Payment deadline has expired for booking: ${bookingId}`);
    }

    const paymentId = await getNextSequence('payments');
    try {
      const created = await Payment.create({
        paymentId,
        bookingId,
        userId: authUserId,
        amount: booking.totalAmount,
        currency: 'INR',
        idempotencyKey,
        status: 'PENDING',
        refundStatus: 'NONE',
        appliedToBooking: false,
        gatewayReference: generateInitialGatewayReference()
      });
      return toPaymentResponse(created.toObject());
    } catch (err) {
      if (err?.code === 11000) {
        const recovered = await Payment.findOne({ userId: authUserId, idempotencyKey }).lean();
        if (recovered) {
          if (recovered.bookingId !== bookingId) {
            throw new ConflictError(
              'Idempotency key has already been used for a different booking'
            );
          }
          return toPaymentResponse(recovered);
        }
      }
      throw err;
    }
  });
}

export async function getPayment(paymentId, authUserId, { isAdmin = false } = {}) {
  const payment = await Payment.findOne({ paymentId }).lean();
  if (!payment) {
    throw new NotFoundError(`Payment not found: ${paymentId}`);
  }
  if (!isAdmin && payment.userId !== authUserId) {
    throw new ForbiddenError('Payment does not belong to authenticated user');
  }
  return toPaymentResponse(payment);
}

export async function getPaymentsForBooking(bookingId, authUserId, { isAdmin = false } = {}) {
  const booking = await Booking.findOne({ bookingId }).lean();
  if (!booking) {
    throw new NotFoundError(`Booking not found: ${bookingId}`);
  }
  if (!isAdmin && booking.userId !== authUserId) {
    throw new ForbiddenError('Booking does not belong to authenticated user');
  }
  const payments = await Payment.find({ bookingId }).sort({ paymentId: 1 }).lean();
  return payments.map(toPaymentResponse);
}

export async function simulatePaymentOutcome(
  paymentId,
  { outcome, reason },
  authUserId,
  { isAdmin = false } = {}
) {
  const prePayment = await Payment.findOne({ paymentId }).select('bookingId').lean();
  if (!prePayment) {
    throw new NotFoundError(`Payment not found: ${paymentId}`);
  }
  const preBooking = await Booking.findOne({ bookingId: prePayment.bookingId })
    .select('showId')
    .lean();
  if (!preBooking) {
    throw new NotFoundError(`Booking not found: ${prePayment.bookingId}`);
  }

  return withShowLock(preBooking.showId, async () => {
    const payment = await Payment.findOne({ paymentId });
    if (!payment) {
      throw new NotFoundError(`Payment not found: ${paymentId}`);
    }
    const booking = await Booking.findOne({ bookingId: payment.bookingId });
    if (!booking) {
      throw new NotFoundError(`Booking not found: ${payment.bookingId}`);
    }
    if (!isAdmin && booking.userId !== authUserId) {
      throw new ForbiddenError('Payment does not belong to authenticated user');
    }

    if (payment.status === 'SUCCEEDED') {
      if (outcome === 'SUCCESS') {
        return toPaymentResponse(payment.toObject());
      }
      throw new ConflictError(
        `Payment has already succeeded; conflicting terminal transition to ${outcome} is not permitted`
      );
    }

    if (payment.status === 'FAILED') {
      if (outcome === 'FAILURE') {
        return toPaymentResponse(payment.toObject());
      }
      throw new ConflictError(
        `Payment has already failed; conflicting terminal transition to ${outcome} is not permitted`
      );
    }

    if (payment.status === 'EXPIRED') {
      if (outcome === 'EXPIRED') {
        return toPaymentResponse(payment.toObject());
      }
      if (outcome !== 'SUCCESS') {
        throw new ConflictError(
          `Payment has already expired; conflicting transition to ${outcome} is not permitted`
        );
      }
    }

    if (payment.status === 'PENDING' && outcome === 'PENDING') {
      return toPaymentResponse(payment.toObject());
    }

    const gwResult = chargePayment(
      payment.gatewayReference,
      payment.amount,
      payment.currency,
      outcome
    );
    const now = new Date();

    if (outcome === 'SUCCESS') {
      const canSettle =
        booking.bookingStatus === 'PENDING_PAYMENT' &&
        booking.paymentDeadline &&
        booking.paymentDeadline > now;

      if (canSettle) {
        booking.bookingStatus = 'CONFIRMED';
        await booking.save();

        payment.status = 'SUCCEEDED';
        payment.appliedToBooking = true;
        payment.refundStatus = 'NONE';
        payment.gatewayReference = gwResult.gatewayReference;
        await payment.save();

        // Issue persistent Ticket
        await issueTicket(booking.bookingId);
      } else {
        payment.status = 'SUCCEEDED';
        payment.appliedToBooking = false;
        payment.refundStatus = 'REQUIRED';
        payment.gatewayReference = gwResult.gatewayReference;
        payment.failureReason = `Booking status was ${booking.bookingStatus} at payment confirmation`;
        await payment.save();

        await claimAndProcessRefund(payment.paymentId);
        const refreshed = await Payment.findOne({ paymentId }).lean();
        return toPaymentResponse(refreshed);
      }
    } else if (outcome === 'FAILURE') {
      const failureReason =
        reason && reason.length > 0 ? reason : 'Payment rejected by bank';
      payment.status = 'FAILED';
      payment.appliedToBooking = false;
      payment.failureReason = failureReason;
      payment.gatewayReference = gwResult.gatewayReference;
      await payment.save();
    } else if (outcome === 'EXPIRED') {
      payment.status = 'EXPIRED';
      payment.appliedToBooking = false;
      payment.failureReason = 'Payment expired by user or bank';
      payment.gatewayReference = gwResult.gatewayReference;
      await payment.save();
    } else if (outcome === 'PENDING') {
      payment.status = 'PENDING';
      payment.gatewayReference = gwResult.gatewayReference;
      await payment.save();
    }

    return toPaymentResponse(payment.toObject());
  });
}

export async function searchAdminPayments({
  bookingId,
  userId,
  status,
  paymentStatus,
  refundStatus,
  failedRefundsOnly = false,
  page = 0,
  size = 20
} = {}) {
  const filter = {};
  if (bookingId !== undefined) {
    filter.bookingId = bookingId;
  }
  if (userId !== undefined) {
    filter.userId = userId;
  }
  const effectiveStatus = status ?? paymentStatus;
  if (effectiveStatus !== undefined) {
    filter.status = effectiveStatus;
  }
  if (refundStatus !== undefined) {
    filter.refundStatus = refundStatus;
  } else if (failedRefundsOnly) {
    filter.refundStatus = 'FAILED';
  }

  const [totalElements, docs] = await Promise.all([
    Payment.countDocuments(filter),
    Payment.find(filter)
      .sort({ createdAt: -1, paymentId: -1 })
      .skip(page * size)
      .limit(size)
      .lean()
  ]);

  const totalPages = size > 0 ? Math.ceil(totalElements / size) : 0;
  return {
    content: docs.map(toAdminPaymentResponse),
    page,
    size,
    totalElements,
    totalPages
  };
}

export async function retryRefund(paymentId, adminUserId) {
  const payment = await Payment.findOne({ paymentId });
  if (!payment) {
    throw new NotFoundError(`Payment not found: ${paymentId}`);
  }

  if (payment.refundStatus === 'COMPLETED') {
    throw new ConflictError(`Refund has already been completed for payment ${paymentId}`);
  }
  if (payment.refundStatus !== 'FAILED') {
    throw new ConflictError(
      `Payment is not in FAILED refund status: current status is ${payment.refundStatus}`
    );
  }
  if (payment.status !== 'SUCCEEDED') {
    throw new ConflictError('Payment must be in SUCCEEDED status to refund');
  }

  payment.manualRefundAttempts = (payment.manualRefundAttempts ?? 0) + 1;
  payment.lastRefundAttemptAt = new Date();
  payment.lastAdminRefundUserId = adminUserId;

  let refundResult;
  try {
    refundResult = refundPayment(payment.gatewayReference, payment.amount, payment.currency);
  } catch (err) {
    refundResult = {
      status: 'FAILED',
      refundReference: null,
      errorMessage: err?.message || 'Admin manual refund threw exception'
    };
  }

  if (refundResult && refundResult.status === 'COMPLETED') {
    payment.refundStatus = 'COMPLETED';
    payment.lastRefundFailureReason = null;
  } else {
    payment.refundStatus = 'FAILED';
    let lastFailure = refundResult?.errorMessage || 'Admin manual refund attempt failed';
    if (lastFailure.length > 255) {
      lastFailure = lastFailure.slice(0, 255);
    }
    payment.lastRefundFailureReason = lastFailure;
  }

  const saved = await payment.save();
  return toAdminPaymentResponse(saved.toObject());
}
