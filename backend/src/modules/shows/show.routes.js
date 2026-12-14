import { Router } from 'express';
import { validateBody, validateParams, validateQuery } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createBookingController } from '../bookings/booking.controller.js';
import { createBookingSchema } from '../bookings/booking.validation.js';
import { createShowController } from './show.controller.js';
import {
  cancelShowSchema,
  createHoldSchema,
  createShowSchema,
  holdParamsSchema,
  listShowsQuerySchema,
  replaceShowPricingSchema,
  showIdParamSchema,
  updateShowSchema
} from './show.validation.js';

export function createShowRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const bookingRoles = requireRoles('CUSTOMER', 'HOST', 'ADMIN');
  const validateId = validateParams(showIdParamSchema);
  const validateHoldParams = validateParams(holdParamsSchema);
  const controller = createShowController();
  const bookingController = createBookingController();

  router.get('/', optionalAuth, validateQuery(listShowsQuerySchema), controller.listByQuery);
  router.post('/', authenticate, hostOrAdmin, validateBody(createShowSchema), controller.createRoot);

  router.get('/:showId/inventory', optionalAuth, validateId, controller.getInventory);
  router.get('/:showId/pricing', optionalAuth, validateId, controller.getPricing);
  router.put(
    '/:showId/pricing',
    authenticate,
    hostOrAdmin,
    validateId,
    validateBody(replaceShowPricingSchema),
    controller.replacePricing
  );
  router.patch(
    '/:showId/pricing',
    authenticate,
    hostOrAdmin,
    validateId,
    validateBody(replaceShowPricingSchema),
    controller.replacePricing
  );
  router.post(
    '/:showId/holds',
    authenticate,
    bookingRoles,
    validateId,
    validateBody(createHoldSchema),
    controller.acquireHold
  );
  router.get(
    '/:showId/holds/:holdId',
    authenticate,
    bookingRoles,
    validateHoldParams,
    controller.getHoldSession
  );
  router.delete(
    '/:showId/holds/:holdId',
    authenticate,
    bookingRoles,
    validateHoldParams,
    controller.releaseHold
  );
  router.post(
    '/:showId/bookings',
    authenticate,
    bookingRoles,
    validateId,
    validateBody(createBookingSchema),
    bookingController.createForShow
  );
  router.get('/:showId', optionalAuth, validateId, controller.getById);
  router.put('/:showId', authenticate, hostOrAdmin, validateId, validateBody(updateShowSchema), controller.update);
  router.post(
    '/:showId/cancel',
    authenticate,
    hostOrAdmin,
    validateId,
    validateBody(cancelShowSchema),
    controller.cancel
  );
  router.delete('/:showId', authenticate, hostOrAdmin, validateId, controller.remove);

  return router;
}
