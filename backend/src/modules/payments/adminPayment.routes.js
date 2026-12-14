import { Router } from 'express';
import { validateParams, validateQuery } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createPaymentController } from './payment.controller.js';
import { adminPaymentsQuerySchema, paymentIdParamSchema } from './payment.validation.js';

export function createAdminPaymentRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const controller = createPaymentController();

  router.get(
    '/',
    authenticate,
    adminOnly,
    validateQuery(adminPaymentsQuerySchema),
    controller.searchAdmin
  );
  router.post(
    '/:paymentId/refund/retry',
    authenticate,
    adminOnly,
    validateParams(paymentIdParamSchema),
    controller.retryRefund
  );

  return router;
}
