import { describe, expect, it } from 'vitest';
import {
  addProjectionToMovieSchema,
  movieProjectionMovieParamSchema,
  movieProjectionPairParamsSchema
} from '../../src/modules/movies/movieProjection.validation.js';

describe('Movie Projection DTO & Param Validation', () => {
  it('validates addProjectionToMovieSchema', () => {
    expect(addProjectionToMovieSchema.parse({ projectionId: 5 })).toEqual({ projectionId: 5 });
    expect(addProjectionToMovieSchema.safeParse({}).success).toBe(false);
    expect(addProjectionToMovieSchema.safeParse({ projectionId: 0 }).success).toBe(false);
    expect(addProjectionToMovieSchema.safeParse({ projectionId: '5' }).success).toBe(false);
  });

  it('validates path params for movieId and projectionId', () => {
    expect(movieProjectionMovieParamSchema.parse({ movieId: '9' })).toEqual({ movieId: 9 });
    expect(movieProjectionMovieParamSchema.safeParse({ movieId: '0' }).success).toBe(false);

    expect(movieProjectionPairParamsSchema.parse({ movieId: '9', projectionId: '3' })).toEqual({
      movieId: 9,
      projectionId: 3
    });
    expect(movieProjectionPairParamsSchema.safeParse({ movieId: '9', projectionId: 'abc' }).success).toBe(false);
  });
});
