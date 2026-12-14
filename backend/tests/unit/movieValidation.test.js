import { describe, expect, it } from 'vitest';
import {
  createMovieSchema,
  extractYouTubeVideoId,
  listMoviesQuerySchema,
  movieIdParamSchema,
  normalizeAndDeduplicateTrailers,
  updateMovieSchema,
  validatePosterUrls
} from '../../src/modules/movies/movie.validation.js';

describe('Movie Catalog Validation', () => {
  it('validates createMovieSchema and trims title and description', () => {
    const parsed = createMovieSchema.parse({
      movieTitle: '  Inception  ',
      movieDescription: '  Mind-bending sci-fi  ',
      genreIds: [1, 2, 1]
    });
    expect(parsed.movieTitle).toBe('Inception');
    expect(parsed.movieDescription).toBe('Mind-bending sci-fi');
    expect(parsed.posterUrls).toEqual([]);
    expect(parsed.trailerUrls).toEqual([]);
    expect(parsed.genreIds).toEqual([1, 2]);

    expect(createMovieSchema.safeParse({ movieTitle: '   ' }).success).toBe(false);
    expect(createMovieSchema.safeParse({ movieTitle: 'Valid', genreIds: [0] }).success).toBe(false);
  });

  it('validates updateMovieSchema allowing partial updates and empty genreIds to clear', () => {
    const partial = updateMovieSchema.parse({ movieTitle: '  Updated Title  ' });
    expect(partial.movieTitle).toBe('Updated Title');
    expect(partial.genreIds).toBeUndefined();

    const cleared = updateMovieSchema.parse({ genreIds: [], trailerUrls: [] });
    expect(cleared.genreIds).toEqual([]);
    expect(cleared.trailerUrls).toEqual([]);

    expect(updateMovieSchema.safeParse({ movieTitle: '   ' }).success).toBe(false);
  });

  it('validates listMoviesQuerySchema pagination, status, sortBy, and sortDir', () => {
    const defaults = listMoviesQuerySchema.parse({});
    expect(defaults).toEqual({
      page: 0,
      size: 20,
      sortBy: 'movieTitle',
      sortDir: 'ASC',
      status: undefined,
      genreId: undefined,
      search: undefined,
      languageId: undefined,
      certificateId: undefined,
      projectionId: undefined
    });

    const filtered = listMoviesQuerySchema.parse({
      page: '1',
      size: '50',
      status: 'inactive',
      genreId: '3',
      search: '  dune ',
      sortBy: 'createdAt',
      sortDir: 'desc'
    });
    expect(filtered.page).toBe(1);
    expect(filtered.size).toBe(50);
    expect(filtered.status).toBe('INACTIVE');
    expect(filtered.genreId).toBe(3);
    expect(filtered.search).toBe('dune');
    expect(filtered.sortBy).toBe('createdAt');
    expect(filtered.sortDir).toBe('DESC');

    expect(listMoviesQuerySchema.safeParse({ page: '-1' }).success).toBe(false);
    expect(listMoviesQuerySchema.safeParse({ size: '101' }).success).toBe(false);
    expect(listMoviesQuerySchema.safeParse({ status: 'UNKNOWN' }).success).toBe(false);
    expect(listMoviesQuerySchema.safeParse({ sortBy: 'movieStatus' }).success).toBe(false);
    expect(listMoviesQuerySchema.safeParse({ sortDir: 'SIDEWAYS' }).success).toBe(false);
  });

  it('validates positive integer movieIdParamSchema', () => {
    expect(movieIdParamSchema.parse({ movieId: '42' }).movieId).toBe(42);
    expect(movieIdParamSchema.safeParse({ movieId: '0' }).success).toBe(false);
    expect(movieIdParamSchema.safeParse({ movieId: 'abc' }).success).toBe(false);
  });

  it('validates poster URLs against HTTPS, allowed hosts, and Cloudinary cloud name', () => {
    expect(() => validatePosterUrls([], {})).not.toThrow();
    expect(() =>
      validatePosterUrls(['https://images.cineswift.com/p1.jpg'], {})
    ).toThrow(/Poster storage is not configured/);

    const posterConfig = {
      allowedHosts: ['images.cineswift.com', 'cineswift-posters.s3.amazonaws.com'],
      cloudinaryCloudName: 'cineswift-media'
    };

    expect(() =>
      validatePosterUrls(
        [
          'https://images.cineswift.com/posters/movie1.jpg',
          'https://res.cloudinary.com/cineswift-media/image/upload/v123/sample'
        ],
        posterConfig
      )
    ).not.toThrow();

    expect(() =>
      validatePosterUrls(['http://images.cineswift.com/posters/movie1.jpg'], posterConfig)
    ).toThrow(/HTTPS/);
    expect(() =>
      validatePosterUrls(['https://evil.example.com/p.jpg'], posterConfig)
    ).toThrow(/not approved/);
    expect(() =>
      validatePosterUrls(
        ['https://res.cloudinary.com/wrong-cloud/image/upload/v123/p.jpg'],
        posterConfig
      )
    ).toThrow(/does not match configured cloud name/);
  });

  it('extracts and normalizes YouTube trailer URLs across watch, short, shorts, and embed formats', () => {
    expect(extractYouTubeVideoId('https://www.youtube.com/watch?v=dQw4w9WgXcQ')).toBe('dQw4w9WgXcQ');
    expect(extractYouTubeVideoId('https://youtu.be/dQw4w9WgXcQ?si=test')).toBe('dQw4w9WgXcQ');
    expect(extractYouTubeVideoId('https://www.youtube.com/shorts/dQw4w9WgXcQ')).toBe('dQw4w9WgXcQ');
    expect(extractYouTubeVideoId('https://www.youtube.com/embed/dQw4w9WgXcQ')).toBe('dQw4w9WgXcQ');

    const normalized = normalizeAndDeduplicateTrailers([
      'https://youtu.be/dQw4w9WgXcQ',
      'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
      'https://www.youtube.com/embed/abc123DEF45'
    ]);
    expect(normalized).toEqual([
      'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
      'https://www.youtube.com/watch?v=abc123DEF45'
    ]);

    expect(() => extractYouTubeVideoId('http://www.youtube.com/watch?v=dQw4w9WgXcQ')).toThrow(/HTTPS/);
    expect(() => extractYouTubeVideoId('https://vimeo.com/123456789')).toThrow(/supported YouTube domain/);
  });
});
