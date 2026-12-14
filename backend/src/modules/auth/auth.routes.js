import { Router } from 'express';
import { validateBody } from '../../common/middleware/validate.js';
import { createAuthController } from './auth.controller.js';
import { createAuthenticateJwt } from './auth.middleware.js';
import { changePasswordSchema, loginSchema } from './auth.validation.js';

export function createAuthRouter({ jwtConfig, authLimiter }) {
  const router = Router();
  const controller = createAuthController(jwtConfig);
  const authenticateJwt = createAuthenticateJwt(jwtConfig);

  router.post('/login', authLimiter, validateBody(loginSchema), controller.loginHandler);
  router.get('/me', authenticateJwt, controller.meHandler);
  router.put('/password', authenticateJwt, authLimiter, validateBody(changePasswordSchema), controller.changePasswordHandler);

  return router;
}
