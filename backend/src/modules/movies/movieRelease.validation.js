import { z } from 'zod';

const ISO_DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

function isValidIsoCalendarDate(dateStr) {
  if (!ISO_DATE_RE.test(dateStr)) {
    return false;
  }
  const parsed = new Date(`${dateStr}T00:00:00.000Z`);
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().slice(0, 10) === dateStr;
}

const positiveIdParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

export const movieReleaseMovieParamSchema = z.object({
  movieId: positiveIdParam('movieId')
});

export const movieReleasePairParamsSchema = z.object({
  movieId: positiveIdParam('movieId'),
  releaseId: positiveIdParam('releaseId')
});

const positiveIntField = (label) =>
  z
    .number({ required_error: `${label} is required`, invalid_type_error: `${label} must be a positive integer` })
    .int(`${label} must be a positive integer`)
    .positive(`${label} must be greater than zero`);

const isoDateField = z
  .string({ required_error: 'Release date is required', invalid_type_error: 'Release date must be YYYY-MM-DD' })
  .trim()
  .refine(isValidIsoCalendarDate, { message: 'Release date must be a valid YYYY-MM-DD date' });

export const createMovieReleaseSchema = z.object({
  languageId: positiveIntField('Language ID'),
  certificateId: positiveIntField('Certificate ID'),
  movieDuration: positiveIntField('Movie duration'),
  releaseDate: isoDateField
});

export const updateMovieReleaseSchema = z.object({
  languageId: z.preprocess(
    (val) => (val === null ? undefined : val),
    positiveIntField('Language ID').optional()
  ),
  certificateId: z.preprocess(
    (val) => (val === null ? undefined : val),
    positiveIntField('Certificate ID').optional()
  ),
  movieDuration: z.preprocess(
    (val) => (val === null ? undefined : val),
    positiveIntField('Movie duration').optional()
  ),
  releaseDate: z.preprocess(
    (val) => (val === null ? undefined : typeof val === 'string' ? val.trim() : val),
    isoDateField.optional()
  )
});
