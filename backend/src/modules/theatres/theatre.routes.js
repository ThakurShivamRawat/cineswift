import { Router } from 'express';
import { validateBody, validateParams, validateQuery } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createAuditoriumController } from './auditorium.controller.js';
import { createAuditoriumSchema } from './auditorium.validation.js';
import { createTheatreController } from './theatre.controller.js';
import {
  createTheatreSchema,
  listTheatresQuerySchema,
  nearbyTheatresQuerySchema,
  theatreIdParamSchema,
  theatreWeeklyScheduleQuerySchema,
  updateTheatreSchema
} from './theatre.validation.js';

export function createTheatreRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const adminOnly = requireRoles('ADMIN');
  const validateId = validateParams(theatreIdParamSchema);
  const controller = createTheatreController();
  const auditoriumController = createAuditoriumController();

  router.get('/cities', optionalAuth, controller.cities);
  router.get('/nearby', optionalAuth, validateQuery(nearbyTheatresQuerySchema), controller.nearby);
  router.get('/mine', authenticate, controller.mine);
  router.get('/', optionalAuth, validateQuery(listTheatresQuerySchema), controller.list);
  router.post('/', authenticate, hostOrAdmin, validateBody(createTheatreSchema), controller.create);

  router.get('/:theatreId/auditoriums', authenticate, validateId, auditoriumController.listByTheatre);
  router.post(
    '/:theatreId/auditoriums',
    authenticate,
    hostOrAdmin,
    validateId,
    validateBody(createAuditoriumSchema),
    auditoriumController.create
  );

  router.get(
    '/:theatreId/schedule',
    optionalAuth,
    validateId,
    validateQuery(theatreWeeklyScheduleQuerySchema),
    controller.weeklySchedule
  );
  router.get('/:theatreId', authenticate, validateId, controller.getById);
  router.put('/:theatreId', authenticate, hostOrAdmin, validateId, validateBody(updateTheatreSchema), controller.update);
  router.delete('/:theatreId', authenticate, hostOrAdmin, validateId, controller.remove);
  router.post('/:theatreId/deactivate', authenticate, hostOrAdmin, validateId, controller.deactivate);
  router.post('/:theatreId/reactivate', authenticate, hostOrAdmin, validateId, controller.reactivate);
  router.post('/:theatreId/restore', authenticate, adminOnly, validateId, controller.restore);

  return router;
}
