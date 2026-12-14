import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import { test, expect } from '@playwright/test';
import { cleanupCustomerE2E, resetAndSeedCustomerE2E } from './helpers/seedE2E.mjs';

test.describe('CineSwift Customer Full Booking Journey (MERN :8081)', () => {
  let seedData;

  test.beforeAll(async () => {
    seedData = await resetAndSeedCustomerE2E();
  });

  test.afterAll(async () => {
    await cleanupCustomerE2E();
  });

  test('registers customer, browses showtimes & pricing, holds seats, books, pays, downloads ticket PDF, cancels with refund & inventory release', async ({
    page,
  }) => {
    const uniqueEmail = `e2e_customer_${Date.now()}_${crypto.randomBytes(2).toString('hex')}@example.com`;
    const syntheticPassword = `E2eCust_${crypto.randomBytes(6).toString('hex')}!7`;

    // 1. Open Customer App & verify movie from MERN backend is displayed
    await page.goto('/');
    await expect(page.getByText(seedData.movieTitle).first()).toBeVisible();

    // 2. Register a synthetic customer through the UI
    await page.getByRole('button', { name: 'Register' }).click();
    const authDialog = page.getByRole('dialog');
    await expect(authDialog.getByRole('heading', { name: 'Create Account' })).toBeVisible();

    await page.locator('#fullName').fill('Playwright Customer');
    await page.locator('#dob').fill('1998-06-15');
    await page.locator('#email').fill(uniqueEmail);
    await page.locator('#phoneNumber').fill('+919876543210');
    await page.locator('#password').fill(syntheticPassword);

    const [registerRes, loginRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes('/api/users/register/customer') &&
          res.request().method() === 'POST'
      ),
      page.waitForResponse(
        (res) =>
          res.url().includes('/api/auth/login') &&
          res.request().method() === 'POST'
      ),
      authDialog.getByRole('button', { name: 'Create Account' }).last().click(),
    ]);
    expect(registerRes.status()).toBe(201);
    expect(loginRes.status()).toBe(200);
    await expect(page.getByText('Playwright Customer').first()).toBeVisible();

    // 3. Browse Movie Details -> Select Language & Format -> View Showtimes & Pricing
    await page.getByRole('button', { name: `View details for ${seedData.movieTitle}` }).click();
    await expect(page.getByRole('heading', { name: seedData.movieTitle })).toBeVisible();

    await page.getByRole('button', { name: 'Book Tickets' }).first().click();
    const formatDialog = page.getByRole('dialog', { name: 'Select Language and Format' });
    await expect(formatDialog).toBeVisible();

    const [pricingRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/shows/${seedData.showId}/pricing`) &&
          res.request().method() === 'GET'
      ),
      formatDialog.getByRole('button', { name: 'Select Hindi 2D' }).click(),
    ]);
    expect(pricingRes.status()).toBe(200);
    const pricingBody = await pricingRes.json();
    expect(Array.isArray(pricingBody)).toBe(true);
    expect(pricingBody.length).toBeGreaterThanOrEqual(2);

    // Click the seeded 06:30 PM showtime slot showing starting tier price ₹220
    await expect(page.getByText(seedData.theatreName).first()).toBeVisible();
    await page.getByRole('button', { name: /06:30 PM/i }).click();

    const seatCountDialog = page.getByRole('dialog', { name: 'How Many Seats?' });
    await expect(seatCountDialog).toBeVisible();
    await expect(seatCountDialog.getByText('₹220')).toBeVisible();
    await expect(seatCountDialog.getByText('₹350')).toBeVisible();
    await seatCountDialog.getByRole('button', { name: 'Select 2 seats' }).click();

    // 4. Open Seat Layout & verify live inventory
    const [inventoryRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/shows/${seedData.showId}/inventory`) &&
          res.request().method() === 'GET'
      ),
      seatCountDialog.getByRole('button', { name: 'Select Seats' }).click(),
    ]);
    expect(inventoryRes.status()).toBe(200);

    const seatDialog = page.getByRole('dialog', {
      name: `Select seats for ${seedData.movieTitle}`,
    });
    await expect(seatDialog).toBeVisible();

    const seatA1 = seatDialog.locator('[data-seat-id="A1"]');
    const seatA2 = seatDialog.locator('[data-seat-id="A2"]');
    await expect(seatA1).toHaveAttribute('data-seat-status', 'available');
    await expect(seatA2).toHaveAttribute('data-seat-status', 'available');

    await seatA1.click();
    await seatA2.click();
    await expect(seatDialog.getByText('Selected (2/2):')).toBeVisible();

    // 5. Acquire seat hold (POST /api/shows/:showId/holds) and proceed to Checkout
    const [holdRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/shows/${seedData.showId}/holds`) &&
          res.request().method() === 'POST'
      ),
      seatDialog.getByRole('button', { name: /Proceed to Pay ₹440/i }).click(),
    ]);
    expect(holdRes.status()).toBe(201);
    const holdBody = await holdRes.json();
    expect(holdBody.holdId).toBeTruthy();

    // 6. Checkout -> Create Booking -> Payment Initiate -> Simulate SUCCESS -> Retrieve Ticket
    const checkoutDialog = page.getByRole('dialog', {
      name: `Checkout for ${seedData.movieTitle}`,
    });
    await expect(checkoutDialog).toBeVisible();
    await expect(checkoutDialog.getByText('PENDING_PAYMENT')).toBeVisible();

    const [bookingRes, payInitRes, paySimRes, ticketRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/shows/${seedData.showId}/bookings`) &&
          res.request().method() === 'POST'
      ),
      page.waitForResponse(
        (res) =>
          res.url().endsWith('/api/payments') &&
          res.request().method() === 'POST'
      ),
      page.waitForResponse(
        (res) =>
          res.url().includes('/api/payments/') &&
          res.url().endsWith('/simulate') &&
          res.request().method() === 'POST'
      ),
      page.waitForResponse(
        (res) =>
          res.url().includes('/api/tickets/booking/') &&
          !res.url().endsWith('/download') &&
          res.request().method() === 'GET'
      ),
      checkoutDialog.getByRole('button', { name: /Pay ₹440 & Confirm Tickets/i }).click(),
    ]);

    expect(bookingRes.status()).toBe(201);
    expect(payInitRes.status()).toBe(201);
    expect(paySimRes.status()).toBe(200);
    expect(ticketRes.status()).toBe(200);

    const createdBooking = await bookingRes.json();
    const simPaymentBody = await paySimRes.json();
    const issuedTicket = await ticketRes.json();
    expect(createdBooking.bookingId).toBeGreaterThan(0);
    expect(simPaymentBody.status).toBe('SUCCEEDED');
    expect(issuedTicket.ticketNumber).toBeTruthy();

    // Verify Digital Ticket Modal displays real ticket details
    const ticketDialog = page.getByRole('dialog', {
      name: `Digital M-Ticket ${createdBooking.bookingReference}`,
    });
    await expect(ticketDialog).toBeVisible();
    await expect(ticketDialog.getByText('BOOKING CONFIRMED')).toBeVisible();
    await expect(ticketDialog.getByText(issuedTicket.ticketNumber)).toBeVisible();

    // 7. Download real Ticket PDF from backend
    const [download, pdfApiRes] = await Promise.all([
      page.waitForEvent('download'),
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/tickets/booking/${createdBooking.bookingId}/download`) &&
          res.request().method() === 'GET'
      ),
      ticketDialog.locator('#btn-download-ticket-pdf').click(),
    ]);
    expect(pdfApiRes.status()).toBe(200);
    expect(pdfApiRes.headers()['content-type']).toContain('application/pdf');
    expect(download.suggestedFilename()).toContain(createdBooking.bookingReference);

    const downloadedPath = await download.path();
    const pdfBytes = await fs.readFile(downloadedPath);
    expect(pdfBytes.subarray(0, 5).toString('ascii')).toBe('%PDF-');

    // 8. Cancel the booking and verify refund status + restored inventory
    await ticketDialog.locator('[data-action="cancel-booking"]').click();
    const cancelDialog = page.getByRole('dialog', {
      name: 'Cancel Booking & Request Refund',
    });
    await expect(cancelDialog).toBeVisible();

    const [cancelRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/bookings/${createdBooking.bookingId}/cancel`) &&
          (res.request().method() === 'PUT' || res.request().method() === 'POST')
      ),
      cancelDialog.getByRole('button', { name: /Confirm & Refund ₹440/i }).click(),
    ]);
    expect(cancelRes.status()).toBe(200);
    const cancelledBody = await cancelRes.json();
    expect(cancelledBody.bookingStatus).toBe('CANCELLED');
    expect(cancelledBody.refundStatus).toBe('COMPLETED');

    await expect(ticketDialog.getByText('BOOKING CANCELLED')).toBeVisible();
    await ticketDialog.getByRole('button', { name: 'View All Tickets' }).click();
    await expect(page.getByText('Refund Status: COMPLETED').first()).toBeVisible();

    // Reload page and confirm seats A1 and A2 are restored to AVAILABLE in backend inventory
    await page.reload();
    await expect(page.getByText(seedData.movieTitle).first()).toBeVisible();
    await page.getByRole('button', { name: `View details for ${seedData.movieTitle}` }).click();
    await page.getByRole('button', { name: 'Book Tickets' }).first().click();
    await page.getByRole('dialog', { name: 'Select Language and Format' })
      .getByRole('button', { name: 'Select Hindi 2D' })
      .click();
    await page.getByRole('button', { name: /06:30 PM/i }).click();
    const seatCountAfterCancel = page.getByRole('dialog', { name: 'How Many Seats?' });

    const [inventoryAfterCancelRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/shows/${seedData.showId}/inventory`) &&
          res.request().method() === 'GET'
      ),
      seatCountAfterCancel.getByRole('button', { name: 'Select Seats' }).click(),
    ]);
    expect(inventoryAfterCancelRes.status()).toBe(200);

    const seatDialogAfterCancel = page.getByRole('dialog', {
      name: `Select seats for ${seedData.movieTitle}`,
    });
    await expect(seatDialogAfterCancel.locator('[data-seat-id="A1"]')).toHaveAttribute(
      'data-seat-status',
      'available'
    );
    await expect(seatDialogAfterCancel.locator('[data-seat-id="A2"]')).toHaveAttribute(
      'data-seat-status',
      'available'
    );
  });
});
