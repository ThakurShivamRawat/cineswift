import { defineConfig } from '@playwright/test';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const backendDir = path.resolve(__dirname, '../backend');

export const E2E_MONGO_URI = 'mongodb://127.0.0.1:27017/cineswift_mern_admin_e2e';
export const E2E_REDIS_URL = 'redis://127.0.0.1:6379/1';
export const E2E_API_BASE_URL = 'http://localhost:8081';

export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 120_000,
  expect: {
    timeout: 15_000,
  },
  reporter: [['list']],
  use: {
    baseURL: 'http://localhost:5175',
    channel: 'chrome',
    acceptDownloads: true,
    headless: true,
    viewport: { width: 1280, height: 900 },
    trace: 'retain-on-failure',
  },
  webServer: [
    {
      command: 'node src/server.js',
      cwd: backendDir,
      url: `${E2E_API_BASE_URL}/actuator/health`,
      reuseExistingServer: false,
      timeout: 30_000,
      env: {
        ...process.env,
        NODE_ENV: 'test',
        PORT: '8081',
        MONGO_URI: E2E_MONGO_URI,
        REDIS_URL: E2E_REDIS_URL,
        JWT_SECRET: 'e2e_admin_test_only_signing_key_minimum_32_characters_long',
        JWT_ISSUER: 'cineswift',
        JWT_EXPIRATION_SECONDS: '86400',
        CORS_ALLOWED_ORIGINS: 'http://localhost:5175',
        JSON_BODY_LIMIT: '100kb',
        RATE_LIMIT_WINDOW_MS: '60000',
        RATE_LIMIT_MAX: '1000',
        AUTH_RATE_LIMIT_MAX: '1000',
        LOG_LEVEL: 'silent',
        POSTER_ALLOWED_HOSTS: '',
        CLOUDINARY_ENABLED: 'false',
        CLOUDINARY_ADAPTER: 'fake',
        CLOUDINARY_CLOUD_NAME: 'cineswift-local',
        CLOUDINARY_API_KEY: '',
        CLOUDINARY_API_SECRET: '',
        YOUTUBE_API_KEY: '',
      },
    },
    {
      command: 'npm run dev',
      cwd: __dirname,
      url: 'http://localhost:5175',
      reuseExistingServer: false,
      timeout: 30_000,
      env: {
        ...process.env,
        VITE_API_BASE_URL: E2E_API_BASE_URL,
      },
    },
  ],
});
