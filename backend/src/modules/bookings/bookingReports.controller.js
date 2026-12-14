import {
  getHostBookings,
  getShowOccupancy,
  searchAdminBookings
} from './bookingReports.service.js';

export function createBookingReportsController() {
  async function listHostBookings(req, res, next) {
    try {
      const response = await getHostBookings(req.user.userId, req.query);
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  async function showOccupancy(req, res, next) {
    try {
      const response = await getShowOccupancy(req.user.userId, req.params.showId, {
        isAdmin: req.user.role === 'ADMIN'
      });
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  async function listAdminBookings(req, res, next) {
    try {
      const response = await searchAdminBookings(req.query);
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  return {
    listHostBookings,
    showOccupancy,
    listAdminBookings
  };
}
