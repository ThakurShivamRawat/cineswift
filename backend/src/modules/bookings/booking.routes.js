import { Router } from 'express';
import { validateBody, validateParams, validateQuery } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createBookingController } from './booking.controller.js';
import {
  bookingIdParamSchema,
  cancelBookingSchema,
  myBookingsQuerySchema
} from './booking.validation.js';

export function createBookingRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const bookingRoles = requireRoles('CUSTOMER', 'HOST', 'ADMIN');
  const validateId = validateParams(bookingIdParamSchema);
  const controller = createBookingController();

  router.get('/my', authenticate, bookingRoles, validateQuery(myBookingsQuerySchema), controller.getMy);
  router.get('/:bookingId', authenticate, bookingRoles, validateId, controller.getById);
  router.put(
    '/:bookingId/cancel',
    authenticate,
    bookingRoles,
    validateId,
    validateBody(cancelBookingSchema),
    controller.cancel
  );
  router.post(
    '/:bookingId/cancel',
    authenticate,
    bookingRoles,
    validateId,
    validateBody(cancelBookingSchema),
    controller.cancel
  );

  return router;
}
