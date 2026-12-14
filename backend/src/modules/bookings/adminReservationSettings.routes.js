import { Router } from 'express';
import { validateBody } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createReservationSettingsController } from './reservationSettings.controller.js';
import { updateReservationSettingsSchema } from './reservationSettings.validation.js';

export function createAdminReservationSettingsRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const controller = createReservationSettingsController();

  router.get('/', authenticate, adminOnly, controller.getSettings);
  router.put(
    '/',
    authenticate,
    adminOnly,
    validateBody(updateReservationSettingsSchema),
    controller.updateSettings
  );

  return router;
}
