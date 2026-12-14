import { z } from 'zod';

const positiveIntQuery = (name) =>
  z.preprocess(
    (val) => {
      if (val === undefined || val === null || val === '') return undefined;
      const trimmed = String(val).trim();
      return /^[1-9]\d*$/.test(trimmed) ? Number(trimmed) : NaN;
    },
    z.number({ invalid_type_error: `${name} must be a positive integer` }).int().positive().optional()
  );

function isValidIsoDate(val) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(val)) return false;
  const [y, m, d] = val.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() + 1 === m && dt.getUTCDate() === d;
}

const optionalIsoDate = (field) =>
  z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      if (val === undefined || val.trim() === '') return undefined;
      const trimmed = val.trim();
      if (!isValidIsoDate(trimmed)) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: `Invalid ${field} format: ${val}. Expected YYYY-MM-DD`
        });
        return z.NEVER;
      }
      return trimmed;
    });

const optionalStatus = z
  .union([z.string(), z.undefined()])
  .transform((val, ctx) => {
    if (val === undefined || val.trim() === '') return undefined;
    const upper = val.trim().toUpperCase();
    if (!['PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED'].includes(upper)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'Invalid booking status filter'
      });
      return z.NEVER;
    }
    return upper;
  });

function parseOptionalInt(val) {
  if (val === undefined || val === null || val === '') return undefined;
  const trimmed = String(val).trim();
  return /^-?\d+$/.test(trimmed) ? Number(trimmed) : NaN;
}

const pagingFields = {
  page: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? 0 : parseOptionalInt(val)),
    z
      .number({ invalid_type_error: 'Page index must not be negative' })
      .int('Page index must not be negative')
      .min(0, 'Page index must not be negative')
  ),
  size: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? 20 : parseOptionalInt(val)),
    z
      .number({ invalid_type_error: 'Page size must be between 1 and 100' })
      .int('Page size must be between 1 and 100')
      .min(1, 'Page size must be between 1 and 100')
      .max(100, 'Page size must be between 1 and 100')
  )
};

function validateDateRange(data, ctx) {
  if (data.fromDate && data.toDate && data.fromDate > data.toDate) {
    ctx.addIssue({
      code: z.ZodIssueCode.custom,
      message: 'fromDate cannot be after toDate'
    });
  }
}

export const hostBookingsQuerySchema = z
  .object({
    theatreId: positiveIntQuery('theatreId'),
    showId: positiveIntQuery('showId'),
    status: optionalStatus,
    fromDate: optionalIsoDate('fromDate'),
    toDate: optionalIsoDate('toDate'),
    ...pagingFields
  })
  .superRefine(validateDateRange);

export const adminBookingsQuerySchema = z
  .object({
    bookingReference: z
      .union([z.string(), z.undefined()])
      .transform((val) => {
        if (val === undefined) return undefined;
        const trimmed = val.trim();
        return trimmed.length > 0 ? trimmed : undefined;
      }),
    userId: positiveIntQuery('userId'),
    showId: positiveIntQuery('showId'),
    theatreId: positiveIntQuery('theatreId'),
    status: optionalStatus,
    fromDate: optionalIsoDate('fromDate'),
    toDate: optionalIsoDate('toDate'),
    ...pagingFields
  })
  .superRefine(validateDateRange);

export const hostOccupancyShowIdParamSchema = z.object({
  showId: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'showId must be a positive integer')
    .transform(Number)
});
