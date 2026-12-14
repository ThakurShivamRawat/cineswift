import { describe, expect, it } from 'vitest';
import {
  createMovieReleaseSchema,
  movieReleaseMovieParamSchema,
  movieReleasePairParamsSchema,
  updateMovieReleaseSchema
} from '../../src/modules/movies/movieRelease.validation.js';

describe('Movie Release DTO & Param Validation', () => {
  it('validates movieReleaseMovieParamSchema and movieReleasePairParamsSchema', () => {
    expect(movieReleaseMovieParamSchema.parse({ movieId: '7' }).movieId).toBe(7);
    expect(movieReleaseMovieParamSchema.safeParse({ movieId: '0' }).success).toBe(false);
    expect(movieReleaseMovieParamSchema.safeParse({ movieId: 'abc' }).success).toBe(false);

    expect(movieReleasePairParamsSchema.parse({ movieId: '7', releaseId: '2' })).toEqual({
      movieId: 7,
      releaseId: 2
    });
    expect(movieReleasePairParamsSchema.safeParse({ movieId: '7', releaseId: '0' }).success).toBe(false);
  });

  it('validates createMovieReleaseSchema required fields and calendar date', () => {
    const parsed = createMovieReleaseSchema.parse({
      languageId: 1,
      certificateId: 2,
      movieDuration: 148,
      releaseDate: '2026-07-10'
    });
    expect(parsed).toEqual({
      languageId: 1,
      certificateId: 2,
      movieDuration: 148,
      releaseDate: '2026-07-10'
    });

    expect(
      createMovieReleaseSchema.safeParse({
        languageId: 1,
        certificateId: 2,
        movieDuration: 0,
        releaseDate: '2026-07-10'
      }).success
    ).toBe(false);

    expect(
      createMovieReleaseSchema.safeParse({
        languageId: 1,
        certificateId: 2,
        movieDuration: 120,
        releaseDate: '2026-02-30'
      }).success
    ).toBe(false);

    expect(
      createMovieReleaseSchema.safeParse({
        certificateId: 2,
        movieDuration: 120,
        releaseDate: '2026-07-10'
      }).success
    ).toBe(false);
  });

  it('validates updateMovieReleaseSchema optional fields', () => {
    expect(updateMovieReleaseSchema.parse({})).toEqual({});
    expect(
      updateMovieReleaseSchema.parse({
        releaseDate: '2026-08-01',
        movieDuration: 148
      })
    ).toEqual({
      releaseDate: '2026-08-01',
      movieDuration: 148
    });

    expect(updateMovieReleaseSchema.safeParse({ movieDuration: -5 }).success).toBe(false);
    expect(updateMovieReleaseSchema.safeParse({ releaseDate: 'bad-date' }).success).toBe(false);
  });
});
