import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createMovieReleaseController } from './movieRelease.controller.js';
import {
  createMovieReleaseSchema,
  movieReleaseMovieParamSchema,
  movieReleasePairParamsSchema,
  updateMovieReleaseSchema
} from './movieRelease.validation.js';

export function createMovieReleaseRouter({ jwtConfig }) {
  const router = Router({ mergeParams: true });
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const validateMovieOnly = validateParams(movieReleaseMovieParamSchema);
  const validatePair = validateParams(movieReleasePairParamsSchema);
  const controller = createMovieReleaseController();

  router.post(
    '/',
    authenticate,
    adminOnly,
    validateMovieOnly,
    validateBody(createMovieReleaseSchema),
    controller.create
  );
  router.get('/:releaseId', optionalAuth, validatePair, controller.getById);
  router.get('/', optionalAuth, validateMovieOnly, controller.list);
  router.put(
    '/:releaseId',
    authenticate,
    adminOnly,
    validatePair,
    validateBody(updateMovieReleaseSchema),
    controller.update
  );
  router.post('/:releaseId/deactivate', authenticate, adminOnly, validatePair, controller.deactivate);
  router.post('/:releaseId/reactivate', authenticate, adminOnly, validatePair, controller.reactivate);
  router.delete('/:releaseId', authenticate, adminOnly, validatePair, controller.remove);

  return router;
}
