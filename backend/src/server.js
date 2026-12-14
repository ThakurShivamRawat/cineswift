import 'dotenv/config';
import { createApp } from './app.js';
import { connectMongo, disconnectMongo } from './config/db.js';
import { parseEnv } from './config/env.js';
import { createLogger } from './config/logger.js';
import { connectRedisBestEffort, createRedisClient } from './config/redis.js';
import { reclaimExpiredHoldsBatch } from './modules/shows/showHold.service.js';
import { reclaimExpiredPendingBookingsBatch } from './modules/bookings/booking.service.js';

async function startServer() {
  const config = parseEnv(process.env);
  const logger = createLogger({ level: config.logLevel });

  await connectMongo(config.mongoUri);
  logger.info('Connected to MongoDB');

  const redis = createRedisClient(config.redisUrl, logger);
  await connectRedisBestEffort(redis, logger);

  const app = createApp({ config, redis, logger });
  const server = app.listen(config.port, () => {
    logger.info({ port: config.port, env: config.nodeEnv }, 'CineSwift MERN backend listening');
  });

  const holdReaperInterval = setInterval(() => {
    reclaimExpiredHoldsBatch(50).catch((err) => {
      logger.warn({ err: err.message }, 'Expired hold sweep failed');
    });
    reclaimExpiredPendingBookingsBatch(50).catch((err) => {
      logger.warn({ err: err.message }, 'Expired pending booking sweep failed');
    });
  }, 60_000);
  holdReaperInterval.unref();

  const shutdown = async (signal) => {
    logger.info({ signal }, 'Shutting down server');
    clearInterval(holdReaperInterval);
    server.close(async () => {
      if (redis) {
        redis.disconnect();
      }
      await disconnectMongo();
      process.exit(0);
    });
  };

  process.on('SIGINT', () => shutdown('SIGINT'));
  process.on('SIGTERM', () => shutdown('SIGTERM'));
}

startServer().catch((err) => {
  console.error('Failed to start CineSwift MERN backend:', err.message);
  process.exit(1);
});
