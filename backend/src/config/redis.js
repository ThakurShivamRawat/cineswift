import Redis from 'ioredis';

export function createRedisClient(redisUrl, logger) {
  const client = new Redis(redisUrl, {
    lazyConnect: true,
    maxRetriesPerRequest: 1,
    enableReadyCheck: true,
    retryStrategy: () => null
  });

  client.on('error', (err) => {
    if (logger) {
      logger.warn({ err: err.message }, 'Redis client warning (operating with fallback)');
    }
  });

  return client;
}

export async function connectRedisBestEffort(redis, logger) {
  if (!redis) return false;
  try {
    await redis.connect();
    return true;
  } catch (err) {
    if (logger) {
      logger.warn({ err: err.message }, 'Redis unavailable at startup; continuing with MongoDB fallback');
    }
    return false;
  }
}

export async function getRedisHealth(redis) {
  if (!redis) {
    return {
      status: 'UP',
      details: {
        mode: 'DEGRADED_MONGODB_FALLBACK',
        fallback: 'MongoDB authoritative checks active'
      }
    };
  }

  const start = Date.now();
  try {
    if (redis.status !== 'ready') {
      await redis.connect().catch(() => {});
    }
    const pong = await Promise.race([
      redis.ping(),
      new Promise((_, reject) => setTimeout(() => reject(new Error('Redis ping timeout')), 500))
    ]);

    if (String(pong).toUpperCase() === 'PONG') {
      return {
        status: 'UP',
        details: {
          mode: 'ONLINE',
          latencyMs: Date.now() - start
        }
      };
    }

    return {
      status: 'UP',
      details: {
        mode: 'DEGRADED_MONGODB_FALLBACK',
        warning: `Unexpected Redis ping response: ${pong}`
      }
    };
  } catch (err) {
    return {
      status: 'UP',
      details: {
        mode: 'DEGRADED_MONGODB_FALLBACK',
        error: err.message,
        fallback: 'MongoDB authoritative checks active'
      }
    };
  }
}
