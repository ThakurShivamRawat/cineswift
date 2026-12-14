import express from 'express';
import helmet from 'helmet';
import { createCorsMiddleware } from './config/cors.js';
import { createHttpLogger, createLogger } from './config/logger.js';
import { createErrorHandler, notFoundHandler } from './common/errors/errorHandler.js';
import { createApiRateLimiter, createAuthRateLimiter } from './common/middleware/rateLimiter.js';
import { requestIdMiddleware } from './common/middleware/requestId.js';
import { createActuatorRouter } from './modules/actuator/actuator.routes.js';
import {
  createHttpMetricsMiddleware,
  createMetricsRegistry
} from './modules/actuator/metricsRegistry.js';
import { createAuthRouter } from './modules/auth/auth.routes.js';
import { createMetadataRouter } from './modules/metadata/metadata.routes.js';
import { createCloudinaryStorageClient } from './modules/movies/cloudinary.client.js';
import { createMovieRouter } from './modules/movies/movie.routes.js';
import { createTheatreRouter } from './modules/theatres/theatre.routes.js';
import { createAuditoriumRouter } from './modules/theatres/auditorium.routes.js';
import { createSectionRouter } from './modules/theatres/section.routes.js';
import { createSeatRouter } from './modules/theatres/seat.routes.js';
import { createScheduleRouter } from './modules/schedules/schedule.routes.js';
import { createShowRouter } from './modules/shows/show.routes.js';
import { createBookingRouter } from './modules/bookings/booking.routes.js';
import { createHostBookingRouter } from './modules/bookings/hostBooking.routes.js';
import { createAdminBookingRouter } from './modules/bookings/adminBooking.routes.js';
import { createAdminReservationSettingsRouter } from './modules/bookings/adminReservationSettings.routes.js';
import { createPaymentRouter } from './modules/payments/payment.routes.js';
import { createAdminPaymentRouter } from './modules/payments/adminPayment.routes.js';
import { createTicketRouter } from './modules/tickets/ticket.routes.js';
import { createUserRouter } from './modules/users/user.routes.js';

export function createApp({ config, redis, logger: customLogger, cloudinaryClient: customCloudinaryClient } = {}) {
  const logger = customLogger || createLogger({ level: config.logLevel });
  const app = express();

  const metricsRegistry = createMetricsRegistry();

  app.disable('x-powered-by');
  app.use(requestIdMiddleware);
  app.use(createHttpMetricsMiddleware(metricsRegistry));
  app.use(createHttpLogger(logger));
  app.use(helmet());
  app.use(createCorsMiddleware(config.corsAllowedOrigins));
  app.use(express.json({ limit: config.jsonBodyLimit }));
  app.use(express.urlencoded({ extended: false, limit: config.jsonBodyLimit }));

  const apiLimiter = createApiRateLimiter({ config, redis });
  const authLimiter = createAuthRateLimiter({ config, redis });

  const jwtConfig = {
    secret: config.jwtSecret,
    issuer: config.jwtIssuer,
    expirationSeconds: config.jwtExpirationSeconds
  };

  app.use('/actuator', createActuatorRouter({ redis, jwtConfig, metricsRegistry }));

  const cloudinaryClient = customCloudinaryClient || createCloudinaryStorageClient(config);

  const mediaConfig = {
    poster: {
      allowedHosts: config.posterAllowedHosts,
      cloudinaryCloudName: config.cloudinaryCloudName
    },
    youtube: {
      apiKey: config.youtubeApiKey,
      apiUrl: config.youtubeApiUrl
    },
    cloudinaryClient
  };

  app.use('/api', apiLimiter);
  app.use('/api/auth', createAuthRouter({ jwtConfig, authLimiter }));
  app.use('/api/users', createUserRouter({ jwtConfig, authLimiter }));
  app.use('/api/genres', createMetadataRouter('genre', { jwtConfig }));
  app.use('/api/languages', createMetadataRouter('language', { jwtConfig }));
  app.use('/api/certificates', createMetadataRouter('certificate', { jwtConfig }));
  app.use('/api/projections', createMetadataRouter('projection', { jwtConfig }));
  app.use('/api/movies', createMovieRouter({ jwtConfig, mediaConfig }));
  app.use('/api/theatres', createTheatreRouter({ jwtConfig }));
  app.use('/api/auditoriums', createAuditoriumRouter({ jwtConfig }));
  app.use('/api/sections', createSectionRouter({ jwtConfig }));
  app.use('/api/seats', createSeatRouter({ jwtConfig }));
  app.use('/api/schedules', createScheduleRouter({ jwtConfig }));
  app.use('/api/shows', createShowRouter({ jwtConfig }));
  app.use('/api/bookings', createBookingRouter({ jwtConfig }));
  app.use('/api/host', createHostBookingRouter({ jwtConfig }));
  app.use('/api/admin/bookings', createAdminBookingRouter({ jwtConfig }));
  app.use('/api/admin/reservation-settings', createAdminReservationSettingsRouter({ jwtConfig }));
  app.use(
    '/api/payments',
    createPaymentRouter({
      jwtConfig,
      isProduction: config.nodeEnv === 'production'
    })
  );
  app.use('/api/admin/payments', createAdminPaymentRouter({ jwtConfig }));
  app.use('/api/tickets', createTicketRouter({ jwtConfig }));

  app.use(notFoundHandler);
  app.use(createErrorHandler(logger));

  return app;
}
