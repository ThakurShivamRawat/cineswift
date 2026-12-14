import { z } from 'zod';

const WEAK_SECRET_PATTERNS = [
  /^replace-with/i,
  /^changeme/i,
  /^secret$/i,
  /^default/i,
  /9496cb777fc4c8ef3c575437c7bce8047c57e5600228302bfbbcebb1f0a4ed9a/i
];

const envSchema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  PORT: z.coerce.number().int().min(1).max(65535).default(8081),
  MONGO_URI: z
    .string()
    .trim()
    .refine((val) => val.startsWith('mongodb://') || val.startsWith('mongodb+srv://'), {
      message: 'MONGO_URI must start with mongodb:// or mongodb+srv://'
    }),
  REDIS_URL: z
    .string()
    .trim()
    .refine((val) => val.startsWith('redis://') || val.startsWith('rediss://'), {
      message: 'REDIS_URL must start with redis:// or rediss://'
    })
    .default('redis://127.0.0.1:6379/0'),
  JWT_SECRET: z
    .string()
    .min(32, 'JWT_SECRET must be at least 32 characters long'),
  JWT_ISSUER: z.string().trim().min(1).default('cineswift'),
  JWT_EXPIRATION_SECONDS: z.coerce.number().int().positive().default(86400),
  CORS_ALLOWED_ORIGINS: z
    .string()
    .default('http://localhost:3000,http://localhost:5173,http://localhost:5174,http://localhost:5175'),
  JSON_BODY_LIMIT: z.string().trim().min(1).default('100kb'),
  RATE_LIMIT_WINDOW_MS: z.coerce.number().int().positive().default(900000),
  RATE_LIMIT_MAX: z.coerce.number().int().positive().default(300),
  AUTH_RATE_LIMIT_MAX: z.coerce.number().int().positive().default(30),
  LOG_LEVEL: z.enum(['fatal', 'error', 'warn', 'info', 'debug', 'trace', 'silent']).default('info'),
  POSTER_ALLOWED_HOSTS: z.string().default(''),
  CLOUDINARY_ENABLED: z.preprocess(
    (val) => (val === undefined ? false : String(val).trim().toLowerCase() === 'true'),
    z.boolean()
  ),
  CLOUDINARY_CLOUD_NAME: z.string().default(''),
  CLOUDINARY_API_KEY: z.string().default(''),
  CLOUDINARY_API_SECRET: z.string().default(''),
  CLOUDINARY_ADAPTER: z.enum(['auto', 'fake', 'disabled']).default('auto'),
  YOUTUBE_API_KEY: z.string().default(''),
  YOUTUBE_API_URL: z.string().trim().default('https://www.googleapis.com/youtube/v3')
});

export function parseEnv(rawEnv = process.env) {
  const parsed = envSchema.safeParse(rawEnv);
  if (!parsed.success) {
    const messages = parsed.error.issues.map((issue) => `${issue.path.join('.')}: ${issue.message}`);
    throw new Error(`Invalid environment configuration: ${messages.join('; ')}`);
  }

  const data = parsed.data;
  if (data.NODE_ENV === 'production') {
    const isWeak = WEAK_SECRET_PATTERNS.some((pattern) => pattern.test(data.JWT_SECRET));
    if (isWeak || new Set(data.JWT_SECRET).size < 10) {
      throw new Error('Invalid environment configuration: JWT_SECRET must be a strong unique secret in production');
    }
  }

  const corsAllowedOrigins = data.CORS_ALLOWED_ORIGINS.split(',')
    .map((origin) => origin.trim())
    .filter(Boolean);

  const posterAllowedHosts = data.POSTER_ALLOWED_HOSTS.split(',')
    .map((host) => host.trim().toLowerCase())
    .filter(Boolean);

  return {
    nodeEnv: data.NODE_ENV,
    port: data.PORT,
    mongoUri: data.MONGO_URI,
    redisUrl: data.REDIS_URL,
    jwtSecret: data.JWT_SECRET,
    jwtIssuer: data.JWT_ISSUER,
    jwtExpirationSeconds: data.JWT_EXPIRATION_SECONDS,
    corsAllowedOrigins,
    jsonBodyLimit: data.JSON_BODY_LIMIT,
    rateLimitWindowMs: data.RATE_LIMIT_WINDOW_MS,
    rateLimitMax: data.RATE_LIMIT_MAX,
    authRateLimitMax: data.AUTH_RATE_LIMIT_MAX,
    logLevel: data.LOG_LEVEL,
    posterAllowedHosts,
    cloudinaryEnabled: data.CLOUDINARY_ENABLED,
    cloudinaryCloudName: data.CLOUDINARY_CLOUD_NAME.trim(),
    cloudinaryApiKey: data.CLOUDINARY_API_KEY.trim(),
    cloudinaryApiSecret: data.CLOUDINARY_API_SECRET.trim(),
    cloudinaryAdapter: data.CLOUDINARY_ADAPTER,
    youtubeApiKey: data.YOUTUBE_API_KEY.trim(),
    youtubeApiUrl: data.YOUTUBE_API_URL || 'https://www.googleapis.com/youtube/v3'
  };
}
