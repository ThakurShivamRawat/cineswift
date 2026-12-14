import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createAuditoriumController } from './auditorium.controller.js';
import {
  auditoriumIdParamSchema,
  updateAuditoriumSchema
} from './auditorium.validation.js';
import { createSectionController } from './section.controller.js';
import { createSectionSchema } from './section.validation.js';

export function createAuditoriumRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const adminOnly = requireRoles('ADMIN');
  const validateId = validateParams(auditoriumIdParamSchema);
  const controller = createAuditoriumController();
  const sectionController = createSectionController();

  router.get('/:auditoriumId/sections', authenticate, validateId, sectionController.listByAuditorium);
  router.post(
    '/:auditoriumId/sections',
    authenticate,
    hostOrAdmin,
    validateId,
    validateBody(createSectionSchema),
    sectionController.create
  );

  router.get('/:auditoriumId', authenticate, validateId, controller.getById);
  router.put('/:auditoriumId', authenticate, hostOrAdmin, validateId, validateBody(updateAuditoriumSchema), controller.update);
  router.delete('/:auditoriumId', authenticate, hostOrAdmin, validateId, controller.remove);
  router.post('/:auditoriumId/deactivate', authenticate, hostOrAdmin, validateId, controller.deactivate);
  router.post('/:auditoriumId/reactivate', authenticate, hostOrAdmin, validateId, controller.reactivate);
  router.post('/:auditoriumId/restore', authenticate, adminOnly, validateId, controller.restore);

  return router;
}
