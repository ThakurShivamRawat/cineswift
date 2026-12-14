import multer from 'multer';
import { Router } from 'express';
import { validateParams } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createMoviePosterController } from './moviePoster.controller.js';
import {
  MAX_FILE_SIZE_BYTES,
  moviePosterMovieParamSchema,
  moviePosterPairParamsSchema
} from './moviePoster.validation.js';

export function createMoviePosterRouter({ jwtConfig, cloudinaryClient }) {
  const router = Router({ mergeParams: true });
  const authenticate = createAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const validateMovieOnly = validateParams(moviePosterMovieParamSchema);
  const validatePair = validateParams(moviePosterPairParamsSchema);
  const controller = createMoviePosterController(cloudinaryClient);

  const uploadMiddleware = multer({
    storage: multer.memoryStorage(),
    limits: {
      fileSize: MAX_FILE_SIZE_BYTES,
      files: 1
    }
  }).single('file');

  router.post(
    '/',
    authenticate,
    adminOnly,
    validateMovieOnly,
    uploadMiddleware,
    controller.upload
  );
  router.put(
    '/:posterId',
    authenticate,
    adminOnly,
    validatePair,
    uploadMiddleware,
    controller.replace
  );
  router.delete('/:posterId', authenticate, adminOnly, validatePair, controller.remove);
  router.get('/', authenticate, adminOnly, validateMovieOnly, controller.list);

  return router;
}
