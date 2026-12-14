import crypto from 'node:crypto';

export function requestIdMiddleware(req, res, next) {
  const incoming = req.get('X-Request-ID');
  const requestId = incoming && incoming.trim().length > 0 ? incoming.trim() : crypto.randomUUID();
  req.id = requestId;
  res.setHeader('X-Request-ID', requestId);
  next();
}
