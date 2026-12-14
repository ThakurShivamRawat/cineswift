import { Router } from 'express';
import { validateParams } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createTicketController } from './ticket.controller.js';
import {
  ticketBookingIdParamSchema,
  ticketVerifyParamSchema
} from './ticket.validation.js';

export function createTicketRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const ticketRoles = requireRoles('CUSTOMER', 'HOST', 'ADMIN');
  const validateBookingId = validateParams(ticketBookingIdParamSchema);
  const validateVerify = validateParams(ticketVerifyParamSchema);
  const controller = createTicketController();

  router.get(
    '/booking/:bookingId',
    authenticate,
    ticketRoles,
    validateBookingId,
    controller.getByBooking
  );
  router.get(
    '/booking/:bookingId/download',
    authenticate,
    ticketRoles,
    validateBookingId,
    controller.downloadPdf
  );
  router.get('/:ticketNumber/verify', validateVerify, controller.verify);

  return router;
}
