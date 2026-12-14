import { describe, expect, it } from 'vitest';
import {
  adminBookingsQuerySchema,
  hostBookingsQuerySchema,
  hostOccupancyShowIdParamSchema
} from '../../src/modules/bookings/bookingReports.validation.js';

describe('Host & Admin Booking Reports Validation', () => {
  it('validates hostBookingsQuerySchema defaults, filters, and params', () => {
    expect(hostBookingsQuerySchema.parse({})).toEqual({
      theatreId: undefined,
      showId: undefined,
      status: undefined,
      fromDate: undefined,
      toDate: undefined,
      page: 0,
      size: 20
    });

    expect(
      hostBookingsQuerySchema.parse({
        theatreId: '4',
        showId: '9',
        status: 'confirmed',
        fromDate: '2026-12-10',
        toDate: '2026-12-20',
        page: '1',
        size: '50'
      })
    ).toEqual({
      theatreId: 4,
      showId: 9,
      status: 'CONFIRMED',
      fromDate: '2026-12-10',
      toDate: '2026-12-20',
      page: 1,
      size: 50
    });

    expect(hostOccupancyShowIdParamSchema.parse({ showId: '12' })).toEqual({ showId: 12 });
  });

  it('validates adminBookingsQuerySchema and rejects invalid date ranges, params, or paging', () => {
    expect(
      adminBookingsQuerySchema.parse({
        bookingReference: '  BKG-1234ABCD  ',
        userId: '3',
        showId: '7',
        theatreId: '2',
        status: 'cancelled',
        fromDate: '2026-12-01',
        toDate: '2026-12-15',
        page: '0',
        size: '25'
      })
    ).toEqual({
      bookingReference: 'BKG-1234ABCD',
      userId: 3,
      showId: 7,
      theatreId: 2,
      status: 'CANCELLED',
      fromDate: '2026-12-01',
      toDate: '2026-12-15',
      page: 0,
      size: 25
    });

    expect(
      hostBookingsQuerySchema.safeParse({
        fromDate: '2026-12-20',
        toDate: '2026-12-10'
      }).success
    ).toBe(false);

    expect(
      adminBookingsQuerySchema.safeParse({
        fromDate: '2026-12-20',
        toDate: '2026-12-10'
      }).success
    ).toBe(false);

    expect(adminBookingsQuerySchema.safeParse({ userId: '0' }).success).toBe(false);
    expect(hostBookingsQuerySchema.safeParse({ status: 'UNKNOWN' }).success).toBe(false);
    expect(hostBookingsQuerySchema.safeParse({ size: '101' }).success).toBe(false);
    expect(hostOccupancyShowIdParamSchema.safeParse({ showId: 'abc' }).success).toBe(false);
  });
});
