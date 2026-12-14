import { z } from 'zod';

function requiredTrimmedString(label) {
  return z
    .string({ required_error: `${label} is required`, invalid_type_error: `${label} is required` })
    .trim()
    .min(1, `${label} is required`);
}

const latitudeField = z
  .number({ required_error: 'Theatre latitude is required', invalid_type_error: 'Theatre latitude must be a number' })
  .min(-90, 'Latitude must be between -90 and 90')
  .max(90, 'Latitude must be between -90 and 90');

const longitudeField = z
  .number({ required_error: 'Theatre longitude is required', invalid_type_error: 'Theatre longitude must be a number' })
  .min(-180, 'Longitude must be between -180 and 180')
  .max(180, 'Longitude must be between -180 and 180');

const optionalPositiveOwnerId = z.preprocess(
  (val) => (val === null ? undefined : val),
  z.number().int().positive('Owner user ID must be a positive integer').optional()
);

const theatreBaseFields = {
  theatreName: requiredTrimmedString('Theatre name'),
  theatreLatitude: latitudeField,
  theatreLongitude: longitudeField,
  state: requiredTrimmedString('State'),
  addressLine: requiredTrimmedString('Address line'),
  locality: requiredTrimmedString('Locality'),
  pincode: requiredTrimmedString('Pincode'),
  city: requiredTrimmedString('City')
};

export const createTheatreSchema = z.object({
  ...theatreBaseFields,
  ownerUserId: optionalPositiveOwnerId
});

export const updateTheatreSchema = z.object({
  ...theatreBaseFields,
  theatreStatus: z.preprocess(
    (val) => (val === null || val === '' ? undefined : typeof val === 'string' ? val.trim().toUpperCase() : val),
    z.enum(['ACTIVE', 'INACTIVE', 'DELETED'], { message: 'Invalid theatre status' }).optional()
  ),
  ownerUserId: optionalPositiveOwnerId
});

function optionalTrimmedFilter(val) {
  if (val === undefined || val === null) return undefined;
  const trimmed = String(val).trim();
  return trimmed.length > 0 ? trimmed : undefined;
}

export const listTheatresQuerySchema = z.object({
  search: z.union([z.string(), z.undefined()]).transform(optionalTrimmedFilter),
  city: z.union([z.string(), z.undefined()]).transform(optionalTrimmedFilter),
  state: z.union([z.string(), z.undefined()]).transform(optionalTrimmedFilter),
  locality: z.union([z.string(), z.undefined()]).transform(optionalTrimmedFilter),
  pincode: z.union([z.string(), z.undefined()]).transform(optionalTrimmedFilter),
  status: z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      const cleaned = optionalTrimmedFilter(val);
      if (!cleaned) return undefined;
      const upper = cleaned.toUpperCase();
      if (!['ACTIVE', 'INACTIVE', 'DELETED'].includes(upper)) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: `Invalid theatre status: ${val}. Allowed: ACTIVE, INACTIVE, DELETED`
        });
        return z.NEVER;
      }
      return upper;
    })
});

function parseNumberParam(val) {
  if (val === undefined || val === null || val === '') return undefined;
  const num = Number(val);
  return Number.isFinite(num) ? num : NaN;
}

function parseIntParam(val) {
  if (val === undefined || val === null || val === '') return undefined;
  const trimmed = String(val).trim();
  if (!/^-?\d+$/.test(trimmed)) return NaN;
  return Number(trimmed);
}

export const nearbyTheatresQuerySchema = z
  .object({
    latitude: z.preprocess(
      parseNumberParam,
      z
        .number({ required_error: 'Latitude is required', invalid_type_error: 'Latitude must be between -90.0 and 90.0' })
        .min(-90, 'Latitude must be between -90.0 and 90.0')
        .max(90, 'Latitude must be between -90.0 and 90.0')
    ),
    longitude: z.preprocess(
      parseNumberParam,
      z
        .number({ required_error: 'Longitude is required', invalid_type_error: 'Longitude must be between -180.0 and 180.0' })
        .min(-180, 'Longitude must be between -180.0 and 180.0')
        .max(180, 'Longitude must be between -180.0 and 180.0')
    ),
    radiusKm: z.preprocess(
      (val) => (val === undefined || val === null || val === '' ? 10.0 : parseNumberParam(val)),
      z
        .number({ invalid_type_error: 'Radius must be greater than 0 and at most 100 km' })
        .gt(0, 'Radius must be greater than 0 and at most 100 km')
        .max(100, 'Radius must be greater than 0 and at most 100 km')
    ),
    page: z.preprocess(parseIntParam, z.number().int().optional()),
    size: z.preprocess(parseIntParam, z.number().int().optional()),
    limit: z.preprocess(parseIntParam, z.number().int().optional()),
    offset: z.preprocess(parseIntParam, z.number().int().optional())
  })
  .transform((data, ctx) => {
    const effectivePage =
      data.page !== undefined
        ? data.page
        : data.offset !== undefined && data.limit !== undefined && data.limit > 0
          ? Math.floor(data.offset / data.limit)
          : 0;
    const effectiveSize = data.size !== undefined ? data.size : data.limit !== undefined ? data.limit : 20;

    if (!Number.isInteger(effectivePage) || effectivePage < 0) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'Page index must not be negative'
      });
      return z.NEVER;
    }

    if (!Number.isInteger(effectiveSize) || effectiveSize < 1 || effectiveSize > 50) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'Page size must be between 1 and 50'
      });
      return z.NEVER;
    }

    return {
      latitude: data.latitude,
      longitude: data.longitude,
      radiusKm: data.radiusKm,
      page: effectivePage,
      size: effectiveSize
    };
  });

export const theatreIdParamSchema = z.object({
  theatreId: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'theatreId must be a positive integer')
    .transform(Number)
});

const DAY_NAMES = [
  'SUNDAY',
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY'
];

function isValidCalendarIsoDate(val) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(val)) return false;
  const [y, m, d] = val.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() + 1 === m && dt.getUTCDate() === d;
}

const optionalIsoDateParam = (label) =>
  z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      if (val === undefined || val.trim() === '') return undefined;
      const trimmed = val.trim();
      if (!isValidCalendarIsoDate(trimmed)) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: `Invalid ${label} format: ${val}. Expected YYYY-MM-DD`
        });
        return z.NEVER;
      }
      return trimmed;
    });

export const theatreWeeklyScheduleQuerySchema = z
  .object({
    weekStartDate: optionalIsoDateParam('weekStartDate'),
    date: optionalIsoDateParam('date')
  })
  .transform((data, ctx) => {
    if (data.weekStartDate && data.date && data.weekStartDate !== data.date) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'weekStartDate and date parameters cannot differ'
      });
      return z.NEVER;
    }

    const effectiveDate = data.weekStartDate ?? data.date;
    if (effectiveDate) {
      const [y, m, d] = effectiveDate.split('-').map(Number);
      const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
      if (dow !== 5) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: `weekStartDate must be a Friday (received ${DAY_NAMES[dow]})`
        });
        return z.NEVER;
      }
    }

    return {
      weekStartDate: effectiveDate
    };
  });
