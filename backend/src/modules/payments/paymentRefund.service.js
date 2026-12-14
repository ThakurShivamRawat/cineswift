import { refundPayment } from './mockPaymentGateway.js';
import { Payment } from './payment.model.js';

export async function claimAndProcessRefund(paymentId) {
  if (!paymentId) {
    return 'SKIPPED';
  }

  const payment = await Payment.findOne({ paymentId });
  if (!payment) {
    return 'SKIPPED';
  }
  if (payment.refundStatus !== 'REQUIRED') {
    return 'SKIPPED';
  }
  if (payment.automaticRefundAttempts >= 3) {
    payment.refundStatus = 'FAILED';
    await payment.save();
    return 'FAILED';
  }

  const currentAttempt = payment.automaticRefundAttempts + 1;
  payment.automaticRefundAttempts = currentAttempt;
  payment.lastRefundAttemptAt = new Date();

  let refundResult;
  try {
    refundResult = refundPayment(payment.gatewayReference, payment.amount, payment.currency);
  } catch (err) {
    refundResult = {
      status: 'FAILED',
      refundReference: null,
      errorMessage: err?.message || 'Gateway refund threw exception'
    };
  }

  if (refundResult && refundResult.status === 'COMPLETED') {
    payment.refundStatus = 'COMPLETED';
    payment.lastRefundFailureReason = null;
    await payment.save();
    return 'COMPLETED';
  }

  let failureReason = refundResult?.errorMessage || 'Gateway refund did not complete';
  if (failureReason.length > 255) {
    failureReason = failureReason.slice(0, 255);
  }
  payment.lastRefundFailureReason = failureReason;
  payment.refundStatus = currentAttempt >= 3 ? 'FAILED' : 'REQUIRED';
  await payment.save();
  return 'FAILED';
}

export async function onBookingsCancelledPayments(bookingIds) {
  if (!bookingIds || bookingIds.length === 0) {
    return;
  }

  const payments = await Payment.find({ bookingId: { $in: bookingIds } }).sort({ paymentId: 1 });
  for (const payment of payments) {
    if (payment.status === 'INITIATED' || payment.status === 'PENDING') {
      payment.status = 'EXPIRED';
      payment.failureReason = 'Booking cancelled';
      await payment.save();
    } else if (
      payment.status === 'SUCCEEDED' &&
      payment.appliedToBooking === true &&
      payment.refundStatus === 'NONE'
    ) {
      payment.refundStatus = 'REQUIRED';
      await payment.save();
      await claimAndProcessRefund(payment.paymentId);
    }
  }
}

export async function getPaymentStatusSummary(bookingId) {
  if (!bookingId) {
    return { paymentStatus: null, refundStatus: 'NONE' };
  }

  const payments = await Payment.find({ bookingId }).sort({ paymentId: 1 }).lean();
  if (payments.length === 0) {
    return { paymentStatus: null, refundStatus: 'NONE' };
  }

  const appliedOrSucceeded = payments.find(
    (p) => p.appliedToBooking === true || p.status === 'SUCCEEDED'
  );

  let aggregatedRefundStatus = 'NONE';
  if (appliedOrSucceeded || payments.some((p) => p.refundStatus !== 'NONE')) {
    if (payments.some((p) => p.refundStatus === 'REQUIRED')) {
      aggregatedRefundStatus = 'REQUIRED';
    } else if (payments.some((p) => p.refundStatus === 'FAILED')) {
      aggregatedRefundStatus = 'FAILED';
    } else if (payments.some((p) => p.refundStatus === 'COMPLETED')) {
      aggregatedRefundStatus = 'COMPLETED';
    }
  }

  const aggregatedPaymentStatus = appliedOrSucceeded
    ? 'SUCCEEDED'
    : payments[payments.length - 1].status;

  return {
    paymentStatus: aggregatedPaymentStatus,
    refundStatus: aggregatedRefundStatus
  };
}
