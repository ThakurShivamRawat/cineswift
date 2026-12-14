import { describe, expect, it } from 'vitest';
import {
  bookingIdParamSchema,
  cancelBookingSchema,
  createBookingSchema,
  myBookingsQuerySchema
} from '../../src/modules/bookings/booking.validation.js';

describe('Booking DTO, Param & Query Validation', () => {
  it('validates createBookingSchema, cancelBookingSchema, bookingIdParamSchema, and myBookingsQuerySchema', () => {
    expect(createBookingSchema.parse({ holdId: '  hold-123  ' })).toEqual({
      holdId: 'hold-123'
    });

    expect(
      cancelBookingSchema.parse({ cancellationReason: '  Change of plans  ' })
    ).toEqual({
      cancellationReason: 'Change of plans'
    });

    expect(bookingIdParamSchema.parse({ bookingId: '42' })).toEqual({
      bookingId: 42
    });

    expect(
      myBookingsQuerySchema.parse({
        page: '1',
        size: '10',
        status: 'pending_payment',
        timeline: 'upcoming'
      })
    ).toEqual({
      page: 1,
      size: 10,
      status: 'PENDING_PAYMENT',
      timeline: 'UPCOMING'
    });
  });

  it('rejects invalid holdId, blank or >100 char cancellationReason, invalid bookingId, and out-of-range paging', () => {
    expect(createBookingSchema.safeParse({ holdId: '   ' }).success).toBe(false);
    expect(createBookingSchema.safeParse({}).success).toBe(false);
    expect(cancelBookingSchema.safeParse({ cancellationReason: '  ' }).success).toBe(false);
    expect(
      cancelBookingSchema.safeParse({ cancellationReason: 'a'.repeat(101) }).success
    ).toBe(false);
    expect(bookingIdParamSchema.safeParse({ bookingId: '0' }).success).toBe(false);
    expect(bookingIdParamSchema.safeParse({ bookingId: 'abc' }).success).toBe(false);
    expect(myBookingsQuerySchema.safeParse({ page: '-1' }).success).toBe(false);
    expect(myBookingsQuerySchema.safeParse({ size: '101' }).success).toBe(false);
    expect(myBookingsQuerySchema.safeParse({ status: 'UNKNOWN' }).success).toBe(false);
    expect(myBookingsQuerySchema.safeParse({ timeline: 'LATER' }).success).toBe(false);
  });
});
