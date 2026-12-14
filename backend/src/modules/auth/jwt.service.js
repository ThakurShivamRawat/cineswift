import jwt from 'jsonwebtoken';

export function signAccessToken(user, jwtConfig, options = {}) {
  const payload = {
    email: user.userEmail,
    role: user.userRole
  };

  if (!options.omitAuthVersion) {
    payload.authVersion = user.authVersion ?? 0;
  }

  return jwt.sign(payload, jwtConfig.secret, {
    algorithm: 'HS256',
    issuer: jwtConfig.issuer,
    subject: String(user.userId),
    expiresIn: jwtConfig.expirationSeconds
  });
}

export function verifyAccessToken(token, jwtConfig) {
  return jwt.verify(token, jwtConfig.secret, {
    algorithms: ['HS256'],
    issuer: jwtConfig.issuer
  });
}
