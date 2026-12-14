import rateLimit from 'express-rate-limit';
import { RedisStore } from 'rate-limit-redis';
import { ErrorCode } from '../errors/errorCodes.js';
import { formatErrorResponse } from '../errors/errorHandler.js';

function buildStore(redis, prefix) {
  if (!redis || redis.status !== 'ready') {
    return undefined; // MemoryStore fallback when Redis is unavailable
  }
  return new RedisStore({
    prefix,
    sendCommand: (...args) => redis.call(...args)
  });
}

function createLimiter({ windowMs, max, prefix, redis, message }) {
  return rateLimit({
    windowMs,
    max,
    standardHeaders: true,
    legacyHeaders: false,
    store: buildStore(redis, prefix),
    handler: (_req, res) => {
      res.status(429).json(formatErrorResponse(ErrorCode.RATE_LIMIT_EXCEEDED, message));
    }
  });
}

export function createApiRateLimiter({ config, redis }) {
  return createLimiter({
    windowMs: config.rateLimitWindowMs,
    max: config.rateLimitMax,
    prefix: 'cineswift:rl:api:',
    redis,
    message: 'Too many requests, please try again later'
  });
}

export function createAuthRateLimiter({ config, redis }) {
  return createLimiter({
    windowMs: config.rateLimitWindowMs,
    max: config.authRateLimitMax,
    prefix: 'cineswift:rl:auth:',
    redis,
    message: 'Too many authentication attempts, please try again later'
  });
}
