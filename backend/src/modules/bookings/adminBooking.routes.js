import { Router } from 'express';
import { validateQuery } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createBookingReportsController } from './bookingReports.controller.js';
import { adminBookingsQuerySchema } from './bookingReports.validation.js';

export function createAdminBookingRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const controller = createBookingReportsController();

  router.get(
    '/',
    authenticate,
    adminOnly,
    validateQuery(adminBookingsQuerySchema),
    controller.listAdminBookings
  );

  return router;
}
