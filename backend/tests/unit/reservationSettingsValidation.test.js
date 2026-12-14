import { describe, expect, it } from 'vitest';
import { updateReservationSettingsSchema } from '../../src/modules/bookings/reservationSettings.validation.js';

describe('Reservation Settings Validation', () => {
  it('accepts valid positive integer holdDurationSeconds and paymentDeadlineSeconds', () => {
    expect(
      updateReservationSettingsSchema.parse({
        holdDurationSeconds: 300,
        paymentDeadlineSeconds: 450
      })
    ).toEqual({
      holdDurationSeconds: 300,
      paymentDeadlineSeconds: 450
    });

    expect(
      updateReservationSettingsSchema.parse({
        holdDurationSeconds: 1,
        paymentDeadlineSeconds: 1
      })
    ).toEqual({
      holdDurationSeconds: 1,
      paymentDeadlineSeconds: 1
    });
  });

  it('rejects null, missing, zero, negative, non-integer, and non-numeric values', () => {
    expect(
      updateReservationSettingsSchema.safeParse({
        holdDurationSeconds: null,
        paymentDeadlineSeconds: 600
      }).success
    ).toBe(false);

    expect(
      updateReservationSettingsSchema.safeParse({
        holdDurationSeconds: 600
      }).success
    ).toBe(false);

    expect(
      updateReservationSettingsSchema.safeParse({
        holdDurationSeconds: 0,
        paymentDeadlineSeconds: 600
      }).success
    ).toBe(false);

    expect(
      updateReservationSettingsSchema.safeParse({
        holdDurationSeconds: 600,
        paymentDeadlineSeconds: -10
      }).success
    ).toBe(false);

    expect(
      updateReservationSettingsSchema.safeParse({
        holdDurationSeconds: 12.5,
        paymentDeadlineSeconds: 600
      }).success
    ).toBe(false);

    expect(
      updateReservationSettingsSchema.safeParse({
        holdDurationSeconds: '600',
        paymentDeadlineSeconds: 600
      }).success
    ).toBe(false);
  });
});
