import { z } from 'zod';

const positiveIdParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

export const movieProjectionMovieParamSchema = z.object({
  movieId: positiveIdParam('movieId')
});

export const movieProjectionPairParamsSchema = z.object({
  movieId: positiveIdParam('movieId'),
  projectionId: positiveIdParam('projectionId')
});

export const addProjectionToMovieSchema = z.object({
  projectionId: z
    .number({ required_error: 'Projection ID is required', invalid_type_error: 'Projection ID must be a positive integer' })
    .int('Projection ID must be a positive integer')
    .positive('Projection ID must be greater than zero')
});
