import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createPaymentController } from './payment.controller.js';
import {
  initiatePaymentSchema,
  paymentBookingIdParamSchema,
  paymentIdParamSchema,
  simulatePaymentSchema
} from './payment.validation.js';

export function createPaymentRouter({ jwtConfig, isProduction = false }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const customerOnly = requireRoles('CUSTOMER');
  const bookingRoles = requireRoles('CUSTOMER', 'HOST', 'ADMIN');
  const simulateRoles = requireRoles('CUSTOMER', 'ADMIN');
  const controller = createPaymentController();

  router.post(
    '/',
    authenticate,
    customerOnly,
    validateBody(initiatePaymentSchema),
    controller.initiate
  );
  router.get(
    '/booking/:bookingId',
    authenticate,
    bookingRoles,
    validateParams(paymentBookingIdParamSchema),
    controller.getForBooking
  );
  router.get(
    '/:paymentId',
    authenticate,
    bookingRoles,
    validateParams(paymentIdParamSchema),
    controller.getById
  );

  if (!isProduction) {
    router.post(
      '/:paymentId/simulate',
      authenticate,
      simulateRoles,
      validateParams(paymentIdParamSchema),
      validateBody(simulatePaymentSchema),
      controller.simulate
    );
  }

  return router;
}
