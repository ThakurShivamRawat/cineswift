import pino from 'pino';
import pinoHttp from 'pino-http';

const REDACT_PATHS = [
  'req.headers.authorization',
  'req.headers.cookie',
  'res.headers["set-cookie"]',
  'password',
  'currentPassword',
  'newPassword',
  'accessToken',
  'token',
  'secret',
  'jwtSecret',
  '*.password',
  '*.currentPassword',
  '*.newPassword',
  '*.accessToken',
  '*.token',
  '*.secret'
];

export function createLogger({ level = 'info', stream } = {}) {
  const options = {
    level,
    redact: {
      paths: REDACT_PATHS,
      censor: '[REDACTED]'
    },
    base: { service: 'cineswift-backend' }
  };

  return stream ? pino(options, stream) : pino(options);
}

export function createHttpLogger(logger) {
  return pinoHttp({
    logger,
    genReqId: (req) => req.id,
    customProps: (req) => ({ requestId: req.id }),
    serializers: {
      req: (req) => ({
        id: req.id,
        method: req.method,
        url: req.url,
        headers: {
          authorization: req.headers?.authorization,
          cookie: req.headers?.cookie
        }
      }),
      res: (res) => ({
        statusCode: res.statusCode
      })
    }
  });
}
