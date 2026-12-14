import { Router } from 'express';
import { validateBody, validateParams, validateQuery } from '../../common/middleware/validate.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import {
  addPhoneNumberHandler,
  adminDeleteUserHandler,
  adminReactivateUserHandler,
  adminResetPasswordHandler,
  adminSuspendUserHandler,
  adminUpdateUserHandler,
  getCurrentUserHandler,
  getUserByIdHandler,
  listUsersHandler,
  registerCustomerHandler,
  registerHostHandler,
  selfDisableAccountHandler,
  updateCurrentUserHandler
} from './user.controller.js';
import {
  adminResetPasswordSchema,
  adminUpdateUserSchema,
  listUsersQuerySchema,
  registerUserSchema,
  updatePhoneNumberSchema,
  updateUserProfileSchema,
  userIdParamSchema
} from './user.validation.js';

export function createUserRouter({ jwtConfig, authLimiter }) {
  const router = Router();
  const authenticateJwt = createAuthenticateJwt(jwtConfig);

  router.post('/register/customer', authLimiter, validateBody(registerUserSchema), registerCustomerHandler);
  router.post('/register/host', authLimiter, validateBody(registerUserSchema), registerHostHandler);

  router.get('/me', authenticateJwt, requireRoles('CUSTOMER', 'HOST', 'ADMIN'), getCurrentUserHandler);
  router.patch(
    '/me',
    authenticateJwt,
    requireRoles('CUSTOMER', 'HOST', 'ADMIN'),
    validateBody(updateUserProfileSchema),
    updateCurrentUserHandler
  );
  router.patch(
    '/me/phone-number',
    authenticateJwt,
    requireRoles('CUSTOMER', 'HOST', 'ADMIN'),
    validateBody(updatePhoneNumberSchema),
    addPhoneNumberHandler
  );
  router.delete('/me', authenticateJwt, requireRoles('CUSTOMER', 'HOST'), selfDisableAccountHandler);

  router.get('/', authenticateJwt, requireRoles('ADMIN'), validateQuery(listUsersQuerySchema), listUsersHandler);
  router.get('/:userId', authenticateJwt, requireRoles('ADMIN'), validateParams(userIdParamSchema), getUserByIdHandler);
  router.put(
    '/:userId',
    authenticateJwt,
    requireRoles('ADMIN'),
    validateParams(userIdParamSchema),
    validateBody(adminUpdateUserSchema),
    adminUpdateUserHandler
  );
  router.put(
    '/:userId/suspend',
    authenticateJwt,
    requireRoles('ADMIN'),
    validateParams(userIdParamSchema),
    adminSuspendUserHandler
  );
  router.put(
    '/:userId/reactivate',
    authenticateJwt,
    requireRoles('ADMIN'),
    validateParams(userIdParamSchema),
    adminReactivateUserHandler
  );
  router.post(
    '/:userId/reset-password',
    authenticateJwt,
    requireRoles('ADMIN'),
    validateParams(userIdParamSchema),
    validateBody(adminResetPasswordSchema),
    adminResetPasswordHandler
  );
  router.delete(
    '/:userId',
    authenticateJwt,
    requireRoles('ADMIN'),
    validateParams(userIdParamSchema),
    adminDeleteUserHandler
  );

  return router;
}
