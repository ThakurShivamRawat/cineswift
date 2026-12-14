import { Router } from 'express';
import { validateBody, validateParams, validateQuery } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createMovieController } from './movie.controller.js';
import { createMoviePosterRouter } from './moviePoster.routes.js';
import { createMovieProjectionRouter } from './movieProjection.routes.js';
import { createMovieReleaseRouter } from './movieRelease.routes.js';
import {
  createMovieSchema,
  listMovieShowsQuerySchema,
  listMoviesQuerySchema,
  movieIdParamSchema,
  updateMovieSchema
} from './movie.validation.js';

export function createMovieRouter({ jwtConfig, mediaConfig = {} }) {
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const controller = createMovieController(mediaConfig);

  router.use('/:movieId/releases', createMovieReleaseRouter({ jwtConfig }));
  router.use('/:movieId/projections', createMovieProjectionRouter({ jwtConfig }));
  router.use(
    '/:movieId/posters',
    createMoviePosterRouter({ jwtConfig, cloudinaryClient: mediaConfig.cloudinaryClient })
  );
  router.post('/', authenticate, adminOnly, validateBody(createMovieSchema), controller.create);
  router.get('/', optionalAuth, validateQuery(listMoviesQuerySchema), controller.list);
  router.get(
    '/:movieId/shows',
    optionalAuth,
    validateParams(movieIdParamSchema),
    validateQuery(listMovieShowsQuerySchema),
    controller.getShows
  );
  router.get('/:movieId', optionalAuth, validateParams(movieIdParamSchema), controller.getById);
  router.put(
    '/:movieId',
    authenticate,
    adminOnly,
    validateParams(movieIdParamSchema),
    validateBody(updateMovieSchema),
    controller.update
  );
  router.delete(
    '/:movieId',
    authenticate,
    adminOnly,
    validateParams(movieIdParamSchema),
    controller.remove
  );
  router.post(
    '/:movieId/deactivate',
    authenticate,
    adminOnly,
    validateParams(movieIdParamSchema),
    controller.deactivate
  );
  router.post(
    '/:movieId/reactivate',
    authenticate,
    adminOnly,
    validateParams(movieIdParamSchema),
    controller.reactivate
  );

  return router;
}
