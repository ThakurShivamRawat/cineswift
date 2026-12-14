import { z } from 'zod';

function requiredTrimmedString(label, maxLength) {
  return z
    .string({ required_error: `${label} is required` })
    .trim()
    .min(1, `${label} is required`)
    .max(maxLength, `${label} must not exceed ${maxLength} characters`);
}

export const genreBodySchema = z.object({
  genreName: requiredTrimmedString('Genre name', 50)
});

export const languageBodySchema = z.object({
  languageName: requiredTrimmedString('Language name', 50)
});

export const certificateBodySchema = z.object({
  certificateSymbol: requiredTrimmedString('Certificate symbol', 50),
  certificateDescription: z
    .string()
    .trim()
    .max(255, 'Certificate description must not exceed 255 characters')
    .optional()
    .nullable()
    .transform((value) => {
      if (value === undefined || value === null || value === '') {
        return null;
      }
      return value;
    })
});

export const projectionBodySchema = z.object({
  projectionName: requiredTrimmedString('Projection name', 100).transform((value) => value.toUpperCase())
});

export function createIdParamSchema(paramName) {
  return z.object({
    [paramName]: z
      .string()
      .trim()
      .regex(/^[1-9]\d*$/, `${paramName} must be a positive integer`)
      .transform(Number)
  });
}
