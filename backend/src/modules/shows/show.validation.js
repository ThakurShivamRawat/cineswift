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

const timeString = z
  .string({
    required_error: 'Show start time is required',
    invalid_type_error: 'Show start time must be HH:mm or HH:mm:ss'
  })
  .trim()
  .regex(/^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$/, 'Show start time must be a valid time (HH:mm or HH:mm:ss)')
  .transform((val) => (val.length === 5 ? `${val}:00` : val));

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

const baseShowFields = {
  movieId: positiveInt('Movie ID'),
  movieReleaseId: positiveInt('Movie release ID'),
  auditoriumId: positiveInt('Auditorium ID'),
  projectionId: positiveInt('Projection ID'),
  showDate: isoDateString('Show date'),
  showStartTime: timeString
};

export const createShowSchema = z.object({
  scheduleId: z.preprocess(
    (val) => (val === null ? undefined : val),
    positiveInt('Schedule ID').optional()
  ),
  ...baseShowFields
});

export const updateShowSchema = z.object({
  scheduleId: positiveInt('Schedule ID'),
  ...baseShowFields,
  showStatus: z.preprocess(
    (val) => (typeof val === 'string' ? val.trim().toUpperCase() : val),
    z.enum(['SCHEDULED', 'CANCELLED', 'COMPLETED'], {
      required_error: 'Show status is required',
      invalid_type_error: 'Invalid show status'
    })
  )
});

export const cancelShowSchema = z.object({
  cancellationReason: z
    .string({
      required_error: 'cancellationReason is required',
      invalid_type_error: 'cancellationReason is required'
    })
    .trim()
    .min(1, 'cancellationReason is required')
    .max(500, 'cancellationReason must not exceed 500 characters')
});

export const listShowsQuerySchema = z.object({
  scheduleId: z
    .string({ required_error: 'scheduleId query parameter is required' })
    .trim()
    .regex(/^[1-9]\d*$/, 'scheduleId must be a positive integer')
    .transform(Number)
});

export const showIdParamSchema = z.object({
  showId: positiveIntParam('showId')
});

const priceSchema = z
  .number({
    required_error: 'Price is required',
    invalid_type_error: 'Price must be a number'
  })
  .finite('Price must be a valid finite number')
  .min(0.01, 'Price must be greater than zero')
  .max(99999999.99, 'Price must not exceed 8 integer digits')
  .refine(
    (val) => Math.abs(val * 100 - Math.round(val * 100)) < 1e-6,
    'Price format must have up to 2 decimal places'
  )
  .transform((val) => Number(val.toFixed(2)));

const sectionPriceItemSchema = z.object({
  sectionId: positiveInt('Section ID'),
  price: priceSchema
});

export const replaceShowPricingSchema = z.preprocess(
  (input) => {
    if (!input || typeof input !== 'object' || Array.isArray(input)) {
      return input;
    }
    return {
      sections: input.sections !== undefined ? input.sections : input.prices
    };
  },
  z.object({
    sections: z
      .array(sectionPriceItemSchema, {
        required_error: 'Pricing sections list must not be empty',
        invalid_type_error: 'Pricing sections must be an array'
      })
      .min(1, 'Pricing sections list must not be empty')
  })
);

export const createHoldSchema = z.object({
  seatIds: z
    .array(positiveInt('Seat ID'), {
      required_error: 'Seat IDs must not be empty',
      invalid_type_error: 'Seat IDs must be an array'
    })
    .min(1, 'Seat IDs must not be empty')
    .max(10, 'Maximum of 10 seats allowed per hold')
    .refine((ids) => new Set(ids).size === ids.length, 'Duplicate seat IDs provided')
});

export const holdParamsSchema = z.object({
  showId: positiveIntParam('showId'),
  holdId: z
    .string({
      required_error: 'Hold ID is required',
      invalid_type_error: 'Hold ID is required'
    })
    .trim()
    .min(1, 'Hold ID is required')
    .max(64, 'Hold ID must not exceed 64 characters')
});
