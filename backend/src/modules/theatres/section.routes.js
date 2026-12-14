import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createSeatController } from './seat.controller.js';
import { createSeatSchema } from './seat.validation.js';
import { createSectionController } from './section.controller.js';
import { sectionIdParamSchema, updateSectionSchema } from './section.validation.js';

export function createSectionRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const adminOnly = requireRoles('ADMIN');
  const validateId = validateParams(sectionIdParamSchema);
  const controller = createSectionController();
  const seatController = createSeatController();

  router.get('/:sectionId/seats', authenticate, validateId, seatController.listBySection);
  router.post(
    '/:sectionId/seats',
    authenticate,
    hostOrAdmin,
    validateId,
    validateBody(createSeatSchema),
    seatController.create
  );

  router.get('/:sectionId', authenticate, validateId, controller.getById);
  router.put('/:sectionId', authenticate, hostOrAdmin, validateId, validateBody(updateSectionSchema), controller.update);
  router.delete('/:sectionId', authenticate, adminOnly, validateId, controller.remove);
  router.post('/:sectionId/deactivate', authenticate, hostOrAdmin, validateId, controller.deactivate);
  router.post('/:sectionId/reactivate', authenticate, hostOrAdmin, validateId, controller.reactivate);
  router.post('/:sectionId/restore', authenticate, adminOnly, validateId, controller.restore);

  return router;
}
