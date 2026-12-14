import { Router } from 'express';
import { validateBody, validateParams } from '../../common/middleware/validate.js';
import {
  createAuthenticateJwt,
  createOptionalAuthenticateJwt,
  requireRoles
} from '../auth/auth.middleware.js';
import { createMetadataController } from './metadata.controller.js';
import { METADATA_RESOURCES } from './metadata.service.js';
import {
  certificateBodySchema,
  createIdParamSchema,
  genreBodySchema,
  languageBodySchema,
  projectionBodySchema
} from './metadata.validation.js';

const RESOURCE_CONFIGS = {
  genre: {
    spec: METADATA_RESOURCES.genre,
    bodySchema: genreBodySchema
  },
  language: {
    spec: METADATA_RESOURCES.language,
    bodySchema: languageBodySchema
  },
  certificate: {
    spec: METADATA_RESOURCES.certificate,
    bodySchema: certificateBodySchema
  },
  projection: {
    spec: METADATA_RESOURCES.projection,
    bodySchema: projectionBodySchema
  }
};

export function createMetadataRouter(resourceKey, { jwtConfig }) {
  const entry = RESOURCE_CONFIGS[resourceKey];
  if (!entry) {
    throw new Error(`Unsupported metadata resource: ${resourceKey}`);
  }

  const { spec, bodySchema } = entry;
  const router = Router();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const optionalAuth = createOptionalAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');
  const validateId = validateParams(createIdParamSchema(spec.idField));
  const validatePayload = validateBody(bodySchema);
  const controller = createMetadataController(spec);

  router.post('/', authenticate, adminOnly, validatePayload, controller.create);
  router.get(`/:${spec.idField}`, optionalAuth, validateId, controller.getById);
  router.get('/', optionalAuth, controller.list);
  router.put(`/:${spec.idField}`, authenticate, adminOnly, validateId, validatePayload, controller.update);
  router.post(`/:${spec.idField}/deactivate`, authenticate, adminOnly, validateId, controller.deactivate);
  router.post(`/:${spec.idField}/reactivate`, authenticate, adminOnly, validateId, controller.reactivate);
  router.delete(`/:${spec.idField}`, authenticate, adminOnly, validateId, controller.remove);

  return router;
}
