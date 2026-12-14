import { test, expect } from '@playwright/test';
import { cleanupAdminE2E, resetAndSeedAdminE2E } from './helpers/seedAdminE2E.mjs';

const TINY_PNG_BYTES = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64'
);

test.describe('CineSwift Super Admin Full Workflow (MERN :8081)', () => {
  let seed;

  test.beforeAll(async () => {
    seed = await resetAndSeedAdminE2E();
  });

  test.afterAll(async () => {
    await cleanupAdminE2E();
  });

  test('authenticates admin, verifies Actuator & reports, manages users, runs movie/poster/metadata lifecycle, updates reservation settings, and retries failed refund', async ({
    page,
  }) => {
    // 1. Admin Sign In
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Sign In' })).toBeVisible();

    await page.locator('#admin-email').fill(seed.adminEmail);
    await page.locator('#admin-password').fill(seed.adminPassword);

    const [loginRes, meRes, healthRes, metricsRes, bookingsRes, paymentsRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes('/api/auth/login') && res.request().method() === 'POST'),
      page.waitForResponse((res) => res.url().includes('/api/auth/me') && res.request().method() === 'GET'),
      page.waitForResponse((res) => res.url().includes('/actuator/health') && res.request().method() === 'GET'),
      page.waitForResponse((res) => res.url().endsWith('/actuator/metrics') && res.request().method() === 'GET'),
      page.waitForResponse((res) => res.url().includes('/api/admin/bookings') && res.request().method() === 'GET'),
      page.waitForResponse((res) => res.url().includes('/api/admin/payments') && res.request().method() === 'GET'),
      page.getByRole('button', { name: /Authenticate & Enter Portal/i }).click(),
    ]);

    expect(loginRes.status()).toBe(200);
    expect(meRes.status()).toBe(200);
    expect(healthRes.status()).toBe(200);
    expect(metricsRes.status()).toBe(200);
    expect(bookingsRes.status()).toBe(200);
    expect(paymentsRes.status()).toBe(200);

    // 2. Verify Platform Dashboard (Actuator health/metrics, theatres KPI, payment volume, admin booking reports)
    await expect(page.getByText(/MongoDB: UP/i)).toBeVisible();
    await expect(page.locator('#actuator-metrics-summary')).toContainText('metrics');
    await expect(page.locator('#kpi-theatres-count')).toHaveText('1');
    await expect(page.locator('#kpi-payment-volume')).toContainText('600');
    await expect(page.locator(`[data-booking-ref="${seed.confirmedBookingRef}"]`)).toBeVisible();

    const [reprobeRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes('/actuator/health') && res.request().method() === 'GET'),
      page.locator('#btn-reprobe-actuator').click(),
    ]);
    expect(reprobeRes.status()).toBe(200);

    // 3. User Access Control: Suspend, Reactivate, Reset Password, Edit, Delete
    await page.locator('[data-tab="users"]').click();
    await expect(page.getByRole('heading', { name: 'User Moderation & Access Control' })).toBeVisible();
    await expect(page.getByText(seed.managedCustomerEmail)).toBeVisible();

    // Suspend customer
    await page.getByRole('button', { name: 'Suspend user E2E Managed Customer' }).click();
    const [suspendRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes(`/api/users/${seed.managedCustomerId}/suspend`)),
      page.getByRole('button', { name: 'Confirm Suspend' }).click(),
    ]);
    expect(suspendRes.status()).toBe(200);

    // Reactivate customer
    const [reactivateRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes(`/api/users/${seed.managedCustomerId}/reactivate`)),
      page.getByRole('button', { name: 'Reactivate user E2E Managed Customer' }).click(),
    ]);
    expect(reactivateRes.status()).toBe(200);

    // Reset customer password
    await page.getByRole('button', { name: 'Reset password for E2E Managed Customer' }).click();
    await page.locator('#new-user-password').fill(`ResetUsr_${seed.suffix}!8`);
    const [resetPwRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes(`/api/users/${seed.managedCustomerId}/reset-password`)),
      page.getByRole('button', { name: 'Confirm Reset Password' }).click(),
    ]);
    expect(resetPwRes.status()).toBe(200);

    // Edit customer profile
    await page.getByRole('button', { name: 'Edit user E2E Managed Customer' }).click();
    await page.locator('#edit-user-fullname').fill('E2E Updated Customer');
    const [editUserRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/users/${seed.managedCustomerId}`) &&
          res.request().method() === 'PUT'
      ),
      page.getByRole('button', { name: 'Save User' }).click(),
    ]);
    expect(editUserRes.status()).toBe(200);
    await expect(page.getByText('E2E Updated Customer')).toBeVisible();

    // Delete customer (transitions to DISABLED)
    await page.getByRole('button', { name: 'Delete user E2E Updated Customer' }).click();
    const [deleteUserRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/users/${seed.managedCustomerId}`) &&
          res.request().method() === 'DELETE'
      ),
      page.getByRole('button', { name: 'Confirm Delete User' }).click(),
    ]);
    expect(deleteUserRes.status()).toBe(200);
    const deletedUserBody = await deleteUserRes.json();
    expect(deletedUserBody.accountStatus).toBe('DISABLED');

    // 4. Metadata & Releases: create Genre, then Movie Release later after creating movie
    await page.locator('[data-tab="metadata"]').click();
    await expect(page.getByRole('heading', { name: 'Metadata & Releases Manager' })).toBeVisible();

    await page.getByRole('button', { name: '+ Add Genre' }).click();
    await page.locator('#meta-name-input').fill(`Thriller_${seed.suffix}`);
    const [createGenreRes] = await Promise.all([
      page.waitForResponse((res) => res.url().endsWith('/api/genres') && res.request().method() === 'POST'),
      page.getByRole('button', { name: 'Save Genre' }).click(),
    ]);
    expect(createGenreRes.status()).toBe(201);

    // 5. Master Movie Catalog: Create Movie, Upload Poster (fake Cloudinary), Edit, Deactivate, Reactivate, Delete
    await page.locator('[data-tab="catalog"]').click();
    await expect(page.getByRole('heading', { name: 'Master Movie Catalog' })).toBeVisible();

    const createdMovieTitle = `Admin Lifecycle ${seed.suffix}`;
    await page.getByRole('button', { name: '+ Add New Movie' }).click();
    await page.locator('#movie-title-input').fill(createdMovieTitle);
    await page.locator('#movie-desc-input').fill('Disposable movie for E2E admin lifecycle verification.');
    await page.getByRole('button', { name: `Thriller_${seed.suffix}`, exact: true }).click();
    await page.getByRole('button', { name: '2D', exact: true }).click();

    const [createMovieRes] = await Promise.all([
      page.waitForResponse((res) => res.url().endsWith('/api/movies') && res.request().method() === 'POST'),
      page.getByRole('button', { name: 'Create Movie' }).click(),
    ]);
    expect(createMovieRes.status()).toBe(201);
    const createdMovie = await createMovieRes.json();
    await expect(page.getByRole('heading', { name: createdMovieTitle })).toBeVisible();

    // Upload Poster via fake Cloudinary adapter
    await page.locator(`[data-testid="btn-upload-poster-${createdMovie.movieId}"]`).click();
    const [uploadPosterRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/movies/${createdMovie.movieId}/posters`) &&
          res.request().method() === 'POST'
      ),
      page.locator('#poster-file-input').setInputFiles({
        name: 'admin-poster.png',
        mimeType: 'image/png',
        buffer: TINY_PNG_BYTES,
      }),
    ]);
    expect(uploadPosterRes.status()).toBe(201);
    const posterJson = await uploadPosterRes.json();
    expect(posterJson.posterUrl).toContain('res.cloudinary.com');
    await page.getByRole('button', { name: 'Close', exact: true }).click();

    // Edit Movie Title
    const updatedMovieTitle = `Admin Lifecycle Edited ${seed.suffix}`;
    await page.locator(`[data-testid="btn-edit-movie-${createdMovie.movieId}"]`).click();
    await page.locator('#edit-movie-title').fill(updatedMovieTitle);
    const [updateMovieRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/movies/${createdMovie.movieId}`) &&
          res.request().method() === 'PUT'
      ),
      page.locator('#btn-save-movie-edit').click(),
    ]);
    expect(updateMovieRes.status()).toBe(200);
    await expect(page.getByRole('heading', { name: updatedMovieTitle })).toBeVisible();

    // Deactivate & Reactivate Movie
    const [deactMovieRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes(`/api/movies/${createdMovie.movieId}/deactivate`)),
      page.locator(`[data-testid="btn-toggle-status-${createdMovie.movieId}"]`).click(),
    ]);
    expect(deactMovieRes.status()).toBe(204);

    const [reactMovieRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes(`/api/movies/${createdMovie.movieId}/reactivate`)),
      page.locator(`[data-testid="btn-toggle-status-${createdMovie.movieId}"]`).click(),
    ]);
    expect(reactMovieRes.status()).toBe(200);

    // Delete disposable movie (no shows attached -> 204)
    const [delMovieRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/movies/${createdMovie.movieId}`) &&
          res.request().method() === 'DELETE'
      ),
      page.locator(`[data-testid="btn-delete-movie-${createdMovie.movieId}"]`).click(),
    ]);
    expect(delMovieRes.status()).toBe(204);

    // 6. System & Financials: Reservation Settings (GET/PUT) + Manual Refund Retry (GET/POST)
    await page.locator('[data-tab="settings"]').click();
    await expect(page.getByRole('heading', { name: 'System Settings & Financials Manager' })).toBeVisible();

    await expect(page.locator('#hold-duration-input')).toHaveValue('600');
    await expect(page.locator('#payment-deadline-input')).toHaveValue('600');

    await page.locator('#hold-duration-input').fill('720');
    await page.locator('#payment-deadline-input').fill('480');
    const [saveSettingsRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().endsWith('/api/admin/reservation-settings') && res.request().method() === 'PUT'
      ),
      page.getByRole('button', { name: 'Save Changes' }).click(),
    ]);
    expect(saveSettingsRes.status()).toBe(200);

    // Retry failed refund on seeded payment
    const failedRow = page.locator(`[data-payment-id="${seed.failedRefundPaymentId}"]`);
    await expect(failedRow).toBeVisible();
    await failedRow.getByRole('button', { name: `Manual Retry for ${seed.failedRefundPaymentId}` }).click();

    const [retryRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/admin/payments/${seed.failedRefundPaymentId}/refund/retry`) &&
          res.request().method() === 'POST'
      ),
      page.getByRole('button', { name: 'Confirm Retry' }).click(),
    ]);
    expect(retryRes.status()).toBe(200);
    const retryBody = await retryRes.json();
    expect(retryBody.refundStatus).toBe('COMPLETED');

    // Switch filter to All Payments and verify payment shows COMPLETED / Reconciled
    const [allPaymentsRes] = await Promise.all([
      page.waitForResponse((res) => res.url().includes('/api/admin/payments') && res.url().includes('failedRefundsOnly=false')),
      page.locator('#btn-toggle-failed-refunds').click(),
    ]);
    expect(allPaymentsRes.status()).toBe(200);
    await expect(page.locator(`[data-payment-id="${seed.failedRefundPaymentId}"]`)).toContainText('COMPLETED');

    // Reload page and confirm persisted Reservation Settings load from GET /api/admin/reservation-settings
    await page.reload();
    await page.locator('[data-tab="settings"]').click();
    await expect(page.locator('#hold-duration-input')).toHaveValue('720');
    await expect(page.locator('#payment-deadline-input')).toHaveValue('480');
  });
});
