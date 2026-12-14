import { changePassword, login } from './auth.service.js';

export function createAuthController(jwtConfig) {
  return {
    loginHandler: async (req, res, next) => {
      try {
        const result = await login(req.body, jwtConfig);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    meHandler: (req, res) => {
      return res.status(200).json({
        userId: req.user.userId,
        email: req.user.email,
        role: req.user.role
      });
    },

    changePasswordHandler: async (req, res, next) => {
      try {
        const result = await changePassword(req.user.userId, req.body);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
