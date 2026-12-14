import { Router } from 'express';
import { validateParams, validateQuery } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createBookingReportsController } from './bookingReports.controller.js';
import {
  hostBookingsQuerySchema,
  hostOccupancyShowIdParamSchema
} from './bookingReports.validation.js';

export function createHostBookingRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const hostOnly = requireRoles('HOST');
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const controller = createBookingReportsController();

  router.get(
    '/bookings',
    authenticate,
    hostOnly,
    validateQuery(hostBookingsQuerySchema),
    controller.listHostBookings
  );
  router.get(
    '/shows/:showId/occupancy',
    authenticate,
    hostOrAdmin,
    validateParams(hostOccupancyShowIdParamSchema),
    controller.showOccupancy
  );

  return router;
}
