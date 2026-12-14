import { test, expect } from '@playwright/test';
import {
  bookTwoSeatsAsCustomer,
  cleanupHostE2E,
  resetAndSeedHostE2E,
} from './helpers/seedHostE2E.mjs';

test.describe('CineSwift Host Partner Full Workflow (MERN :8081)', () => {
  let seed;

  test.beforeAll(async () => {
    seed = await resetAndSeedHostE2E();
  });

  test.afterAll(async () => {
    await cleanupHostE2E();
  });

  test('signs in, runs backend profile actions, manages theatre/auditorium/sections/seats, creates schedule/release/show/pricing, checks occupancy, verifies ticket, and self-deactivates', async ({
    page,
  }) => {
    const updatedPassword = `${seed.hostPassword}_New1`;

    // 1. Sign in via HostAuthGateway
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Theater Partner Sign In' })).toBeVisible();

    await page.locator('#email').fill(seed.hostEmail);
    await page.locator('#password').fill(seed.hostPassword);

    const [loginRes, profileRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().includes('/api/auth/login') && res.request().method() === 'POST'
      ),
      page.waitForResponse(
        (res) => res.url().includes('/api/users/me') && res.request().method() === 'GET'
      ),
      page.locator('#btn-auth-submit').click(),
    ]);
    expect(loginRes.status()).toBe(200);
    expect(profileRes.status()).toBe(200);
    await expect(page.getByText(seed.hostFullName).first()).toBeVisible();

    // 2. Host Profile: add phone (PATCH /api/users/me/phone-number), update phone (PATCH /api/users/me), change password (PUT /api/auth/password)
    await page.locator('#btn-open-host-profile').click();
    await expect(page.getByRole('heading', { name: 'Host Partner Profile' })).toBeVisible();

    await page.locator('#input-profile-phone').fill('+919876500111');
    const [addPhoneRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().includes('/api/users/me/phone-number') && res.request().method() === 'PATCH'
      ),
      page.locator('#btn-update-phone').click(),
    ]);
    expect(addPhoneRes.status()).toBe(200);
    const addedPhoneUser = await addPhoneRes.json();
    expect(addedPhoneUser.phoneNumber).toBe('+919876500111');

    // Reload and confirm phone persisted in backend & re-rendered
    await page.reload();
    await page.locator('#btn-open-host-profile').click();
    await expect(page.locator('#input-profile-phone')).toHaveValue('+919876500111');

    // Update phone number through PATCH /api/users/me
    await page.locator('#input-profile-phone').fill('+919876500222');
    const [patchProfileRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().endsWith('/api/users/me') && res.request().method() === 'PATCH'
      ),
      page.locator('#btn-update-phone').click(),
    ]);
    expect(patchProfileRes.status()).toBe(200);
    const patchedUser = await patchProfileRes.json();
    expect(patchedUser.phoneNumber).toBe('+919876500222');

    // Change password through PUT /api/auth/password (revokes session -> back to Sign In)
    await page.locator('#input-current-password').fill(seed.hostPassword);
    await page.locator('#input-new-password').fill(updatedPassword);
    const [changePwRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().includes('/api/auth/password') && res.request().method() === 'PUT'
      ),
      page.locator('#btn-change-password').click(),
    ]);
    expect(changePwRes.status()).toBe(200);
    await expect(page.getByRole('heading', { name: 'Theater Partner Sign In' })).toBeVisible();

    // Sign back in with the new password
    await page.locator('#email').fill(seed.hostEmail);
    await page.locator('#password').fill(updatedPassword);
    const [reLoginRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().includes('/api/auth/login') && res.request().method() === 'POST'
      ),
      page.locator('#btn-auth-submit').click(),
    ]);
    expect(reLoginRes.status()).toBe(200);
    await expect(page.getByText('No Theatre Facilities Registered')).toBeVisible();

    // 3. Create & manage owned theatre
    await page.getByRole('button', { name: '+ Register Multiplex Property' }).click();
    await page.locator('#input-theatre-name').fill('Host Test Multiplex');
    await page.locator('#input-address-line').fill('4th Floor, DB Mall');
    await page.locator('#input-locality').fill('City Centre');
    await page.locator('#input-city').fill('Gwalior');
    await page.locator('#input-state').fill('Madhya Pradesh');
    await page.locator('#input-pincode').fill('474001');

    const [createTheatreRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().endsWith('/api/theatres') && res.request().method() === 'POST'
      ),
      page.locator('#btn-confirm-theatre-submit').click(),
    ]);
    expect(createTheatreRes.status()).toBe(201);
    const createdTheatre = await createTheatreRes.json();
    expect(createdTheatre.theatreId).toBeGreaterThan(0);
    await expect(page.getByRole('heading', { name: 'Host Test Multiplex' })).toBeVisible();

    // Edit theatre name
    await page.locator('#btn-edit-theatre').click();
    await page.locator('#input-theatre-name').fill('Host Test Multiplex Updated');
    const [editTheatreRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/theatres/${createdTheatre.theatreId}`) &&
          res.request().method() === 'PUT'
      ),
      page.locator('#btn-confirm-theatre-submit').click(),
    ]);
    expect(editTheatreRes.status()).toBe(200);
    await expect(page.getByRole('heading', { name: 'Host Test Multiplex Updated' })).toBeVisible();

    // 4. Auditorium, Sections, and Seat Layout
    await page.locator('#sidebar-nav-screens').click();
    await expect(page.getByRole('heading', { name: 'Auditorium & Seat Map Designer' })).toBeVisible();

    await page.locator('#btn-add-first-screen').click();
    await page.locator('#modal-new-screen-name').fill('Audi 1');
    await page.locator('#modal-new-screen-rows').fill('3');
    await page.locator('#modal-new-screen-columns').fill('4');

    const [createAudiRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/theatres/${createdTheatre.theatreId}/auditoriums`) &&
          res.request().method() === 'POST'
      ),
      page.locator('#modal-btn-confirm-add').click(),
    ]);
    expect(createAudiRes.status()).toBe(201);
    const createdAudi = await createAudiRes.json();

    // Add SILVER section covering Row A to Row B (8 seats)
    await page.locator('#btn-empty-add-section').click();
    await page.locator('#input-new-section-name').fill('SILVER');
    await page.locator('#select-section-start-row').selectOption('0');
    await page.locator('#select-section-end-row').selectOption('1');

    const [createSilverRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/auditoriums/${createdAudi.auditoriumId}/sections`) &&
          res.request().method() === 'POST'
      ),
      page.locator('#btn-confirm-add-section').click(),
    ]);
    expect(createSilverRes.status()).toBe(201);
    await expect(page.getByText('Section: SILVER').first()).toBeVisible();

    // Add GOLD section covering Row C (4 seats)
    await page.locator('#btn-add-section').click();
    await page.locator('#input-new-section-name').fill('GOLD');
    await page.locator('#select-section-start-row').selectOption('2');
    await page.locator('#select-section-end-row').selectOption('2');

    const [createGoldRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/auditoriums/${createdAudi.auditoriumId}/sections`) &&
          res.request().method() === 'POST'
      ),
      page.locator('#btn-confirm-add-section').click(),
    ]);
    expect(createGoldRes.status()).toBe(201);
    await expect(page.getByText('Section: GOLD').first()).toBeVisible();
    await expect(page.locator('#seat-status-counter')).toContainText('Active Bookable Seats: 12');

    // Toggle last seat in layout to INACTIVE (maintenance blocker) using real backend seatId
    const lastSeatBtn = page.locator('[data-seat-status="ACTIVE"]').last();
    const [deactivateSeatRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().includes('/api/seats/') && res.url().endsWith('/deactivate') && res.request().method() === 'POST'
      ),
      lastSeatBtn.click(),
    ]);
    expect(deactivateSeatRes.status()).toBe(204);
    await expect(page.locator('#seat-status-counter')).toContainText('Active Bookable Seats: 11 | Inactive (Maintenance): 1');

    // 5. Weekly Schedule -> Link Movie Release -> Publish -> Create Show -> Section Pricing
    await page.locator('#sidebar-nav-showtimes').click();
    await expect(page.getByRole('heading', { name: 'Showtimes & Weekly Schedules' })).toBeVisible();

    await page.locator('#btn-create-schedule').click();
    // Set bookingStartDate to istToday so disposable customer can book immediately for occupancy check
    await page.locator('#input-schedule-booking-start').fill(seed.istToday);

    const [createSchedRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().endsWith('/api/schedules') && res.request().method() === 'POST'
      ),
      page.locator('#btn-confirm-create-schedule').click(),
    ]);
    expect(createSchedRes.status()).toBe(201);
    const createdSchedule = await createSchedRes.json();

    // Attach Movie Release to Schedule
    await page.locator('#btn-link-releases').click();
    const [linkRelRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/schedules/${createdSchedule.scheduleId}/movie-releases`) &&
          res.request().method() === 'POST'
      ),
      page.getByRole('button', { name: 'Link to Schedule' }).first().click(),
    ]);
    expect(linkRelRes.status()).toBe(201);
    await page.getByRole('button', { name: 'Done' }).click();

    // Publish Schedule
    const [pubSchedRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/schedules/${createdSchedule.scheduleId}/publish`) &&
          res.request().method() === 'POST'
      ),
      page.locator('#btn-publish-schedule').click(),
    ]);
    expect(pubSchedRes.status()).toBe(200);

    // Create Show (and configure section prices)
    await page.locator('#btn-add-showtime').click();
    await page.locator('#input-show-start-time').fill('19:30');

    const [createShowRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/schedules/${createdSchedule.scheduleId}/shows`) &&
          res.request().method() === 'POST'
      ),
      page.locator('#btn-confirm-schedule-show').click(),
    ]);
    expect(createShowRes.status()).toBe(201);
    const createdShow = await createShowRes.json();
    await expect(page.locator(`#show-card-${createdShow.showId}`)).toBeVisible();

    // Explicitly set & verify section pricing via Section Prices modal (PUT /api/shows/:showId/pricing)
    await page.locator(`#btn-pricing-show-${createdShow.showId}`).click();
    const priceInputs = page.locator('input[id^="input-section-price-"]');
    await expect(priceInputs).toHaveCount(2);
    await priceInputs.nth(0).fill('220');
    await priceInputs.nth(1).fill('350');

    const [savePricingRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/shows/${createdShow.showId}/pricing`) &&
          res.request().method() === 'PUT'
      ),
      page.locator('#btn-save-section-prices').click(),
    ]);
    expect(savePricingRes.status()).toBe(200);

    // 6. Have disposable customer purchase 2 seats, then verify Show Occupancy + Gate Ticket Verification
    const customerPurchase = await bookTwoSeatsAsCustomer(createdShow.showId);

    const [occRes] = await Promise.all([
      page.waitForResponse(
        (res) =>
          res.url().includes(`/api/host/shows/${createdShow.showId}/occupancy`) &&
          res.request().method() === 'GET'
      ),
      page.locator('#sidebar-nav-occupancy').click(),
    ]);
    expect(occRes.status()).toBe(200);
    const occBody = await occRes.json();
    expect(occBody.bookedSeats).toBe(2);
    expect(occBody.availableSeats).toBe(9);
    expect(occBody.inactiveSeats).toBe(1);
    expect(occBody.eligibleCapacity).toBe(11);

    const showOccCard = page.locator(`[data-show-id="${createdShow.showId}"]`);
    await expect(showOccCard).toContainText('18.18% Occupancy');
    await expect(showOccCard).toContainText('BOOKED: 2');
    await expect(showOccCard).toContainText('AVAILABLE: 9');
    await expect(showOccCard).toContainText('MAINTENANCE: 1');

    // Inspect Live Seat Grid modal & verify priced sections appear
    await page.locator(`#btn-inspect-grid-${createdShow.showId}`).click();
    await expect(page.getByText('Section: SILVER')).toBeVisible();
    await expect(page.getByText('Price: ₹220')).toBeVisible();
    await expect(page.getByText('Price: ₹350')).toBeVisible();
    await page.getByRole('button', { name: 'Close', exact: true }).click();

    // Verify customer's ticket on Gate Turnstile QR Scanner
    await page.locator('#input-ticket-code').fill(customerPurchase.ticketNumber);
    const [verifyRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().includes(`/api/tickets/${customerPurchase.ticketNumber}/verify`)
      ),
      page.locator('#btn-verify-ticket').click(),
    ]);
    expect(verifyRes.status()).toBe(200);
    await expect(page.locator('#scan-result-card')).toContainText('VALID TICKET - ADMIT ONE');

    // 7. Self-deactivate Host account via Profile Modal (DELETE /api/users/me)
    await page.locator('#btn-open-host-profile').click();
    await page.locator('#btn-deactivate-account').click();
    const [deactivateRes] = await Promise.all([
      page.waitForResponse(
        (res) => res.url().endsWith('/api/users/me') && res.request().method() === 'DELETE'
      ),
      page.locator('#btn-confirm-deactivate-account').click(),
    ]);
    expect(deactivateRes.status()).toBe(200);
    await expect(page.getByRole('heading', { name: 'Theater Partner Sign In' })).toBeVisible();
  });
});
