import cors from 'cors';

export function createCorsMiddleware(allowedOrigins = []) {
  const allowSet = new Set(allowedOrigins);

  return cors({
    origin(origin, callback) {
      // Allow non-browser clients (Bruno, curl, Supertest) with no Origin header
      if (!origin || allowSet.has(origin)) {
        return callback(null, true);
      }
      return callback(null, false);
    },
    methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
    allowedHeaders: [
      'Authorization',
      'Content-Type',
      'Accept',
      'X-Requested-With',
      'Idempotency-Key',
      'X-Request-ID'
    ],
    exposedHeaders: ['X-Request-ID']
  });
}
