import {
  getPayment,
  getPaymentsForBooking,
  initiatePayment,
  retryRefund,
  searchAdminPayments,
  simulatePaymentOutcome
} from './payment.service.js';

export function createPaymentController() {
  return {
    async initiate(req, res, next) {
      try {
        const result = await initiatePayment(
          req.body,
          req.get('Idempotency-Key'),
          req.user.userId
        );
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await getPayment(req.params.paymentId, req.user.userId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getForBooking(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await getPaymentsForBooking(
          req.params.bookingId,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async simulate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await simulatePaymentOutcome(
          req.params.paymentId,
          req.body,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async searchAdmin(req, res, next) {
      try {
        const result = await searchAdminPayments(req.query);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async retryRefund(req, res, next) {
      try {
        const result = await retryRefund(req.params.paymentId, req.user.userId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
