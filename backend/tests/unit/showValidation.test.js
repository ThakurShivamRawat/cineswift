import { describe, expect, it } from 'vitest';
import {
  cancelShowSchema,
  createShowSchema,
  listShowsQuerySchema,
  showIdParamSchema,
  updateShowSchema
} from '../../src/modules/shows/show.validation.js';

describe('Show DTO, Query & Param Validation', () => {
  it('validates and normalizes createShowSchema and updateShowSchema time/date formats', () => {
    const created = createShowSchema.parse({
      scheduleId: 10,
      movieId: 2,
      movieReleaseId: 1,
      auditoriumId: 4,
      projectionId: 3,
      showDate: '2026-12-18',
      showStartTime: '18:30'
    });
    expect(created).toEqual({
      scheduleId: 10,
      movieId: 2,
      movieReleaseId: 1,
      auditoriumId: 4,
      projectionId: 3,
      showDate: '2026-12-18',
      showStartTime: '18:30:00'
    });

    const createdNoSchedule = createShowSchema.parse({
      movieId: 2,
      movieReleaseId: 1,
      auditoriumId: 4,
      projectionId: 3,
      showDate: '2026-12-18',
      showStartTime: '21:15:30'
    });
    expect(createdNoSchedule.scheduleId).toBeUndefined();
    expect(createdNoSchedule.showStartTime).toBe('21:15:30');

    expect(
      createShowSchema.safeParse({
        movieId: 2,
        movieReleaseId: 1,
        auditoriumId: 4,
        projectionId: 3,
        showDate: '2026-12-18',
        showStartTime: '25:00'
      }).success
    ).toBe(false);

    const updated = updateShowSchema.parse({
      scheduleId: 10,
      movieId: 2,
      movieReleaseId: 1,
      auditoriumId: 4,
      projectionId: 3,
      showDate: '2026-12-19',
      showStartTime: '09:05',
      showStatus: 'scheduled'
    });
    expect(updated.showStatus).toBe('SCHEDULED');
    expect(updated.showStartTime).toBe('09:05:00');
  });

  it('validates cancelShowSchema, listShowsQuerySchema, and showIdParamSchema', () => {
    expect(cancelShowSchema.parse({ cancellationReason: '  Power outage  ' })).toEqual({
      cancellationReason: 'Power outage'
    });
    expect(cancelShowSchema.safeParse({ cancellationReason: '   ' }).success).toBe(false);
    expect(cancelShowSchema.safeParse({ cancellationReason: 'x'.repeat(501) }).success).toBe(false);

    expect(listShowsQuerySchema.parse({ scheduleId: '12' }).scheduleId).toBe(12);
    expect(listShowsQuerySchema.safeParse({}).success).toBe(false);
    expect(listShowsQuerySchema.safeParse({ scheduleId: '0' }).success).toBe(false);

    expect(showIdParamSchema.parse({ showId: '7' }).showId).toBe(7);
    expect(showIdParamSchema.safeParse({ showId: '-1' }).success).toBe(false);
  });
});
