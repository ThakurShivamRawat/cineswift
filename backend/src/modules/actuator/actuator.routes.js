import { Router } from 'express';
import { NotFoundError } from '../../common/errors/appError.js';
import { getMongoHealth } from '../../config/db.js';
import { getRedisHealth } from '../../config/redis.js';
import { createAuthenticateJwt, requireRoles } from '../auth/auth.middleware.js';
import { createMetricsRegistry, parseMetricTagFilters } from './metricsRegistry.js';

export function createActuatorRouter({ redis, jwtConfig, metricsRegistry } = {}) {
  const router = Router();
  const registry = metricsRegistry || createMetricsRegistry();
  const authenticate = createAuthenticateJwt(jwtConfig);
  const adminOnly = requireRoles('ADMIN');

  router.get('/health', async (_req, res) => {
    const [mongo, redisHealth] = await Promise.all([
      getMongoHealth(),
      getRedisHealth(redis)
    ]);

    const overallStatus = mongo.status === 'UP' ? 'UP' : 'DOWN';
    const httpStatus = overallStatus === 'UP' ? 200 : 503;

    return res.status(httpStatus).json({
      status: overallStatus,
      groups: ['liveness', 'readiness'],
      components: {
        mongo,
        redis: redisHealth
      }
    });
  });

  router.get('/metrics', authenticate, adminOnly, (_req, res) => {
    return res.status(200).json({
      names: registry.getMetricNames()
    });
  });

  router.get('/metrics/:metricName', authenticate, adminOnly, (req, res, next) => {
    const tagFilters = parseMetricTagFilters(req.query.tag);
    const metric = registry.getMetric(req.params.metricName, tagFilters);
    if (!metric) {
      return next(new NotFoundError(`Metric not found: ${req.params.metricName}`));
    }
    return res.status(200).json(metric);
  });

  router.get('/info', authenticate, adminOnly, (_req, res) => {
    // Mirrors management.info.env.enabled=false and no exposed build/git info contributors
    return res.status(200).json({});
  });

  router.use(authenticate, adminOnly, (_req, _res, next) =>
    next(new NotFoundError('Resource not found'))
  );

  return router;
}
