import { z } from 'zod';

const isoDateString = (label) =>
  z
    .string({
      required_error: `${label} is required`,
      invalid_type_error: `${label} must be a YYYY-MM-DD date string`
    })
    .trim()
    .regex(/^\d{4}-\d{2}-\d{2}$/, `${label} must be formatted as YYYY-MM-DD`)
    .refine((value) => {
      const [y, m, d] = value.split('-').map(Number);
      const dt = new Date(Date.UTC(y, m - 1, d));
      return (
        dt.getUTCFullYear() === y &&
        dt.getUTCMonth() + 1 === m &&
        dt.getUTCDate() === d
      );
    }, `${label} is not a valid calendar date`);

const positiveInt = (label) =>
  z
    .number({
      required_error: `${label} is required`,
      invalid_type_error: `${label} must be a positive integer`
    })
    .int(`${label} must be an integer`)
    .positive(`${label} must be positive`);

const positiveIntParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

export const createScheduleSchema = z.object({
  theatreId: positiveInt('theatreId'),
  fromDate: isoDateString('fromDate'),
  toDate: isoDateString('toDate'),
  bookingStartDate: isoDateString('bookingStartDate')
});

export const updateScheduleSchema = z.object({
  fromDate: z.preprocess(
    (val) => (val === null || val === '' ? undefined : val),
    isoDateString('fromDate').optional()
  ),
  toDate: z.preprocess(
    (val) => (val === null || val === '' ? undefined : val),
    isoDateString('toDate').optional()
  ),
  bookingStartDate: z.preprocess(
    (val) => (val === null || val === '' ? undefined : val),
    isoDateString('bookingStartDate').optional()
  ),
  scheduleStatus: z.preprocess(
    (val) =>
      val === null || val === ''
        ? undefined
        : typeof val === 'string'
          ? val.trim().toUpperCase()
          : val,
    z.enum(['DRAFT', 'ACTIVE', 'INACTIVE', 'EXPIRED']).optional()
  )
});

export const deactivateScheduleSchema = z
  .object({
    mode: z.preprocess(
      (val) => (typeof val === 'string' ? val.trim().toUpperCase() : val),
      z.enum(['MAINTENANCE', 'CANCEL_ALL_SHOWS'], {
        required_error: 'Deactivation mode is required',
        invalid_type_error: 'Invalid deactivation mode'
      })
    ),
    cancellationReason: z
      .union([z.string(), z.null(), z.undefined()])
      .transform((val) => {
        if (val === undefined || val === null) return null;
        return val.trim();
      })
  })
  .superRefine((data, ctx) => {
    if (data.cancellationReason && data.cancellationReason.length > 500) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['cancellationReason'],
        message: 'cancellationReason must not exceed 500 characters'
      });
    }
    if (data.mode === 'CANCEL_ALL_SHOWS' && !data.cancellationReason) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['cancellationReason'],
        message: 'cancellationReason is required for CANCEL_ALL_SHOWS'
      });
    }
  });

export const addMovieReleaseSchema = z.object({
  movieId: positiveInt('movieId'),
  movieReleaseId: positiveInt('movieReleaseId')
});

export const listSchedulesQuerySchema = z.object({
  theatreId: z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      if (val === undefined || val === null || val.trim() === '') return undefined;
      if (!/^[1-9]\d*$/.test(val.trim())) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: 'theatreId must be a positive integer'
        });
        return z.NEVER;
      }
      return Number(val.trim());
    })
});

export const scheduleIdParamSchema = z.object({
  scheduleId: positiveIntParam('scheduleId')
});

export const theatreScheduleParamSchema = z.object({
  theatreId: positiveIntParam('theatreId')
});

export const scheduleMovieReleaseParamsSchema = z.object({
  scheduleId: positiveIntParam('scheduleId'),
  movieId: positiveIntParam('movieId'),
  movieReleaseId: positiveIntParam('movieReleaseId')
});
