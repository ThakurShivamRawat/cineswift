import { describe, expect, it } from 'vitest';
import { theatreWeeklyScheduleQuerySchema } from '../../src/modules/theatres/theatre.validation.js';

describe('Theatre Weekly Schedule Query Validation', () => {
  it('accepts omitted params or valid Friday weekStartDate/date', () => {
    expect(theatreWeeklyScheduleQuerySchema.parse({})).toEqual({
      weekStartDate: undefined
    });

    // 2026-12-18 is a Friday
    expect(
      theatreWeeklyScheduleQuerySchema.parse({ weekStartDate: '2026-12-18' })
    ).toEqual({
      weekStartDate: '2026-12-18'
    });

    expect(
      theatreWeeklyScheduleQuerySchema.parse({ date: '2026-12-18' })
    ).toEqual({
      weekStartDate: '2026-12-18'
    });

    expect(
      theatreWeeklyScheduleQuerySchema.parse({
        weekStartDate: '2026-12-18',
        date: '2026-12-18'
      })
    ).toEqual({
      weekStartDate: '2026-12-18'
    });
  });

  it('rejects non-Friday dates, conflicting weekStartDate/date, and malformed dates', () => {
    // 2026-12-19 is Saturday
    const nonFri = theatreWeeklyScheduleQuerySchema.safeParse({
      weekStartDate: '2026-12-19'
    });
    expect(nonFri.success).toBe(false);

    const diffDates = theatreWeeklyScheduleQuerySchema.safeParse({
      weekStartDate: '2026-12-18',
      date: '2026-12-25'
    });
    expect(diffDates.success).toBe(false);

    expect(
      theatreWeeklyScheduleQuerySchema.safeParse({ date: '2026-02-30' }).success
    ).toBe(false);

    expect(
      theatreWeeklyScheduleQuerySchema.safeParse({ weekStartDate: 'bad-date' }).success
    ).toBe(false);
  });
});
