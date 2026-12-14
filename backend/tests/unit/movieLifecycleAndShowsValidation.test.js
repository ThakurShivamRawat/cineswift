import { describe, expect, it } from 'vitest';
import { listMovieShowsQuerySchema } from '../../src/modules/movies/movie.validation.js';

describe('Movie Shows Query Validation', () => {
  it('validates listMovieShowsQuerySchema defaults, trimming, and ISO dates', () => {
    expect(listMovieShowsQuerySchema.parse({})).toEqual({
      city: undefined,
      date: undefined,
      showDate: undefined,
      page: 0,
      size: 10
    });

    expect(
      listMovieShowsQuerySchema.parse({
        city: '  Mumbai  ',
        date: '2026-12-20',
        showDate: '2026-12-21',
        page: '2',
        size: '25'
      })
    ).toEqual({
      city: 'Mumbai',
      date: '2026-12-20',
      showDate: '2026-12-21',
      page: 2,
      size: 25
    });

    expect(listMovieShowsQuerySchema.parse({ city: '   ' }).city).toBeUndefined();
  });

  it('rejects invalid page, size, and calendar date inputs', () => {
    expect(listMovieShowsQuerySchema.safeParse({ page: '-1' }).success).toBe(false);
    expect(listMovieShowsQuerySchema.safeParse({ size: '0' }).success).toBe(false);
    expect(listMovieShowsQuerySchema.safeParse({ size: '101' }).success).toBe(false);
    expect(listMovieShowsQuerySchema.safeParse({ date: '20-12-2026' }).success).toBe(false);
    expect(listMovieShowsQuerySchema.safeParse({ date: '2026-02-30' }).success).toBe(false);
    expect(listMovieShowsQuerySchema.safeParse({ showDate: 'not-a-date' }).success).toBe(false);
  });
});
