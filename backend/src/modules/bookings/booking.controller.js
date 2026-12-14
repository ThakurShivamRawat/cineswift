import {
  cancelBooking,
  createBooking,
  getBooking,
  getMyBookings
} from './booking.service.js';

export function createBookingController() {
  return {
    async createForShow(req, res, next) {
      try {
        const result = await createBooking(
          req.params.showId,
          req.body.holdId,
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
        const result = await getBooking(req.params.bookingId, req.user.userId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getMy(req, res, next) {
      try {
        const result = await getMyBookings(req.user.userId, req.query);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async cancel(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await cancelBooking(
          req.params.bookingId,
          req.body.cancellationReason,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
