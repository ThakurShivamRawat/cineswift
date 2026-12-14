import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createMovieProjectionController } from './movieProjection.controller.js';
import {
  addProjectionToMovieSchema,
  movieProjectionMovieParamSchema,
  movieProjectionPairParamsSchema
} from './movieProjection.validation.js';

export function createMovieProjectionRouter({ jwtConfig }) {
  const router = Router({ mergeParams: true });
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const validateMovieOnly = validateParams(movieProjectionMovieParamSchema);
  const validatePair = validateParams(movieProjectionPairParamsSchema);
  const controller = createMovieProjectionController();

  router.post(
    '/',
    authenticate,
    adminOnly,
    validateMovieOnly,
    validateBody(addProjectionToMovieSchema),
    controller.add
  );
  router.get('/', optionalAuth, validateMovieOnly, controller.list);
  router.delete('/:projectionId', authenticate, adminOnly, validatePair, controller.remove);

  return router;
}
