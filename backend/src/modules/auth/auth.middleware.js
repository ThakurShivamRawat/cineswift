import { ForbiddenError, UnauthorizedError } from '../../common/errors/appError.js';
import { User } from '../users/user.model.js';
import { verifyAccessToken } from './jwt.service.js';

export function createAuthenticateJwt(jwtConfig) {
  return async (req, _res, next) => {
    try {
      const authHeader = req.get('Authorization');
      if (!authHeader || !authHeader.startsWith('Bearer ')) {
        return next(new UnauthorizedError());
      }

      const token = authHeader.slice('Bearer '.length).trim();
      if (!token) {
        return next(new UnauthorizedError());
      }

      let claims;
      try {
        claims = verifyAccessToken(token, jwtConfig);
      } catch {
        return next(new UnauthorizedError());
      }

      if (!claims?.sub || !/^\d+$/.test(String(claims.sub))) {
        return next(new UnauthorizedError());
      }

      const rawAuthVersion = claims.authVersion ?? claims.auth_version;
      if (rawAuthVersion === undefined || rawAuthVersion === null) {
        return next(new UnauthorizedError());
      }
      const tokenAuthVersion = Number(rawAuthVersion);
      if (!Number.isInteger(tokenAuthVersion)) {
        return next(new UnauthorizedError());
      }

      const userId = Number(claims.sub);
      const user = await User.findOne({ userId }).lean();
      if (!user || user.userAccountStatus !== 'ACTIVE') {
        return next(new UnauthorizedError());
      }

      const dbAuthVersion = user.authVersion ?? 0;
      if (tokenAuthVersion !== dbAuthVersion) {
        return next(new UnauthorizedError());
      }

      req.user = {
        userId: user.userId,
        email: user.userEmail,
        role: user.userRole,
        authVersion: dbAuthVersion
      };
      return next();
    } catch (err) {
      return next(err);
    }
  };
}

export function createOptionalAuthenticateJwt(jwtConfig) {
  const authenticate = createAuthenticateJwt(jwtConfig);
  return (req, res, next) => {
    const authHeader = req.get('Authorization');
    if (!authHeader || authHeader.trim() === '') {
      req.user = null;
      return next();
    }
    return authenticate(req, res, next);
  };
}

export function requireRoles(...allowedRoles) {
  const roleSet = new Set(allowedRoles);
  return (req, _res, next) => {
    if (!req.user) {
      return next(new UnauthorizedError());
    }
    if (!roleSet.has(req.user.role)) {
      return next(new ForbiddenError());
    }
    return next();
  };
}
