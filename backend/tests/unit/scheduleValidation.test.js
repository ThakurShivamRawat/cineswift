import { describe, expect, it } from 'vitest';
import {
  addMovieReleaseSchema,
  createScheduleSchema,
  deactivateScheduleSchema,
  scheduleIdParamSchema,
  scheduleMovieReleaseParamsSchema,
  updateScheduleSchema
} from '../../src/modules/schedules/schedule.validation.js';

describe('Schedule DTO & Param Validation', () => {
  it('validates createScheduleSchema and updateScheduleSchema YYYY-MM-DD fields', () => {
    const valid = createScheduleSchema.parse({
      theatreId: 1,
      fromDate: '2026-12-18',
      toDate: '2026-12-24',
      bookingStartDate: '2026-12-15'
    });
    expect(valid).toEqual({
      theatreId: 1,
      fromDate: '2026-12-18',
      toDate: '2026-12-24',
      bookingStartDate: '2026-12-15'
    });

    expect(
      createScheduleSchema.safeParse({
        theatreId: 1,
        fromDate: '2026-02-30',
        toDate: '2026-03-06',
        bookingStartDate: '2026-02-28'
      }).success
    ).toBe(false);
    expect(
      createScheduleSchema.safeParse({
        theatreId: 0,
        fromDate: '2026-12-18',
        toDate: '2026-12-24',
        bookingStartDate: '2026-12-15'
      }).success
    ).toBe(false);

    const upd = updateScheduleSchema.parse({
      bookingStartDate: '2026-12-16',
      scheduleStatus: 'draft'
    });
    expect(upd.bookingStartDate).toBe('2026-12-16');
    expect(upd.scheduleStatus).toBe('DRAFT');
  });

  it('validates deactivateScheduleSchema modes and cancellationReason rules', () => {
    const maint = deactivateScheduleSchema.parse({ mode: 'MAINTENANCE', cancellationReason: null });
    expect(maint.mode).toBe('MAINTENANCE');

    const cancelOk = deactivateScheduleSchema.parse({
      mode: 'CANCEL_ALL_SHOWS',
      cancellationReason: '  Technical upgrade  '
    });
    expect(cancelOk).toEqual({
      mode: 'CANCEL_ALL_SHOWS',
      cancellationReason: 'Technical upgrade'
    });

    expect(
      deactivateScheduleSchema.safeParse({
        mode: 'CANCEL_ALL_SHOWS',
        cancellationReason: '   '
      }).success
    ).toBe(false);
    expect(
      deactivateScheduleSchema.safeParse({
        mode: 'CANCEL_ALL_SHOWS',
        cancellationReason: 'x'.repeat(501)
      }).success
    ).toBe(false);
    expect(deactivateScheduleSchema.safeParse({ mode: 'INVALID' }).success).toBe(false);
  });

  it('validates addMovieReleaseSchema and route param schemas', () => {
    expect(addMovieReleaseSchema.parse({ movieId: 2, movieReleaseId: 3 })).toEqual({
      movieId: 2,
      movieReleaseId: 3
    });
    expect(addMovieReleaseSchema.safeParse({ movieId: 0, movieReleaseId: 3 }).success).toBe(false);

    expect(scheduleIdParamSchema.parse({ scheduleId: '10' }).scheduleId).toBe(10);
    expect(scheduleIdParamSchema.safeParse({ scheduleId: '0' }).success).toBe(false);
    expect(
      scheduleMovieReleaseParamsSchema.parse({
        scheduleId: '10',
        movieId: '2',
        movieReleaseId: '4'
      })
    ).toEqual({ scheduleId: 10, movieId: 2, movieReleaseId: 4 });
  });
});
