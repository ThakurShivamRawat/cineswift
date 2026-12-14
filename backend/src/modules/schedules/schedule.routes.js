import { Router } from 'express';
import { validateBody, validateParams, validateQuery } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createShowController } from '../shows/show.controller.js';
import { createShowSchema } from '../shows/show.validation.js';
import { createScheduleController } from './schedule.controller.js';
import {
  addMovieReleaseSchema,
  createScheduleSchema,
  deactivateScheduleSchema,
  listSchedulesQuerySchema,
  scheduleIdParamSchema,
  scheduleMovieReleaseParamsSchema,
  theatreScheduleParamSchema,
  updateScheduleSchema
} from './schedule.validation.js';

export function createScheduleRouter({ jwtConfig }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const hostOrAdmin = requireRoles('HOST', 'ADMIN');
  const validateScheduleId = validateParams(scheduleIdParamSchema);
  const controller = createScheduleController();
  const showController = createShowController();

  router.get('/theatre/:theatreId', optionalAuth, validateParams(theatreScheduleParamSchema), controller.listByTheatre);
  router.get('/', optionalAuth, validateQuery(listSchedulesQuerySchema), controller.list);
  router.post('/', authenticate, hostOrAdmin, validateBody(createScheduleSchema), controller.create);

  router.get('/:scheduleId/shows', optionalAuth, validateScheduleId, showController.listBySchedulePath);
  router.post(
    '/:scheduleId/shows',
    authenticate,
    hostOrAdmin,
    validateScheduleId,
    validateBody(createShowSchema),
    showController.createForSchedule
  );

  router.get('/:scheduleId', optionalAuth, validateScheduleId, controller.getById);
  router.put('/:scheduleId', authenticate, hostOrAdmin, validateScheduleId, validateBody(updateScheduleSchema), controller.update);
  router.delete('/:scheduleId', authenticate, hostOrAdmin, validateScheduleId, controller.remove);

  router.post('/:scheduleId/publish', authenticate, hostOrAdmin, validateScheduleId, controller.publish);
  router.post(
    '/:scheduleId/deactivate',
    authenticate,
    hostOrAdmin,
    validateScheduleId,
    validateBody(deactivateScheduleSchema),
    controller.deactivate
  );
  router.post('/:scheduleId/reactivate', authenticate, hostOrAdmin, validateScheduleId, controller.reactivate);

  router.get('/:scheduleId/movie-releases', optionalAuth, validateScheduleId, controller.listMovieReleases);
  router.post(
    '/:scheduleId/movie-releases',
    authenticate,
    hostOrAdmin,
    validateScheduleId,
    validateBody(addMovieReleaseSchema),
    controller.addMovieRelease
  );
  router.delete(
    '/:scheduleId/movie-releases/:movieId/:movieReleaseId',
    authenticate,
    hostOrAdmin,
    validateParams(scheduleMovieReleaseParamsSchema),
    controller.removeMovieRelease
  );

  return router;
}
