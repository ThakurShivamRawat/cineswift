import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createSeatController } from './seat.controller.js';
import { seatIdParamSchema, updateSeatSchema } from './seat.validation.js';

export function createSeatRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const adminOnly = requireRoles('ADMIN');
  const validateId = validateParams(seatIdParamSchema);
  const controller = createSeatController();

  router.get('/:seatId', authenticate, validateId, controller.getById);
  router.put('/:seatId', authenticate, hostOrAdmin, validateId, validateBody(updateSeatSchema), controller.update);
  router.delete('/:seatId', authenticate, adminOnly, validateId, controller.remove);
  router.post('/:seatId/deactivate', authenticate, hostOrAdmin, validateId, controller.deactivate);
  router.post('/:seatId/reactivate', authenticate, hostOrAdmin, validateId, controller.reactivate);
  router.post('/:seatId/restore', authenticate, adminOnly, validateId, controller.restore);

  return router;
}
