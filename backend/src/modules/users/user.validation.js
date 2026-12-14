import { z } from 'zod';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PHONE_RE = /^\+?[0-9]{7,15}$/;

function isPastDateString(dateStr) {
  if (!DATE_RE.test(dateStr)) {
    return false;
  }
  const parsed = new Date(`${dateStr}T00:00:00.000Z`);
  if (Number.isNaN(parsed.getTime()) || parsed.toISOString().slice(0, 10) !== dateStr) {
    return false;
  }
  const todayUtc = new Date().toISOString().slice(0, 10);
  return dateStr < todayUtc;
}

export const registerUserSchema = z.object({
  fullName: z
    .string({ required_error: 'Full name is required', invalid_type_error: 'Full name is required' })
    .trim()
    .min(1, 'Full name is required'),
  dob: z
    .string({ required_error: 'Date of birth is required', invalid_type_error: 'Date of birth is required' })
    .trim()
    .min(1, 'Date of birth is required')
    .refine(isPastDateString, { message: 'Date of birth must be in the past' }),
  email: z
    .string({ required_error: 'Email is required', invalid_type_error: 'Email is required' })
    .trim()
    .min(1, 'Email is required')
    .refine((val) => EMAIL_RE.test(val), { message: 'Invalid email format' })
    .transform((val) => val.toLowerCase()),
  password: z
    .string({ required_error: 'Password is required', invalid_type_error: 'Password is required' })
    .min(1, 'Password is required')
    .min(8, 'Password must be at least 8 characters'),
  phoneNumber: z
    .union([z.string(), z.null(), z.undefined()])
    .transform((val) => {
      if (val === null || val === undefined) return null;
      const trimmed = val.trim();
      return trimmed.length > 0 ? trimmed : null;
    })
});

export const updateUserProfileSchema = z.object({
  fullName: z.preprocess(
    (val) => (val === null ? undefined : typeof val === 'string' ? val.trim() : val),
    z
      .string({ invalid_type_error: 'Full name must be between 1 and 100 characters' })
      .min(1, 'Full name must be between 1 and 100 characters')
      .max(100, 'Full name must be between 1 and 100 characters')
      .optional()
  ),
  dob: z.preprocess(
    (val) => (val === null ? undefined : typeof val === 'string' ? val.trim() : val),
    z
      .string({ invalid_type_error: 'Date of birth must be in the past' })
      .refine(isPastDateString, { message: 'Date of birth must be in the past' })
      .optional()
  ),
  phoneNumber: z.preprocess(
    (val) => (val === null ? undefined : typeof val === 'string' ? val.trim() : val),
    z
      .string({ invalid_type_error: 'Invalid phone number format' })
      .regex(PHONE_RE, 'Invalid phone number format')
      .optional()
  )
});

export const updatePhoneNumberSchema = z.object({
  phoneNumber: z
    .string({ required_error: 'Phone number is required', invalid_type_error: 'Phone number is required' })
    .trim()
    .min(1, 'Phone number is required')
    .regex(PHONE_RE, 'Invalid phone number format')
});

function parseOptionalInt(val, fieldName) {
  if (val === undefined || val === null || val === '') return undefined;
  const str = String(val).trim();
  if (!/^-?\d+$/.test(str)) {
    return NaN;
  }
  return Number(str);
}

export const listUsersQuerySchema = z.object({
  search: z
    .union([z.string(), z.undefined()])
    .transform((val) => (val === undefined ? undefined : val.trim())),
  role: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? undefined : String(val).trim()),
    z.enum(['CUSTOMER', 'HOST', 'ADMIN'], { message: 'Invalid role filter' }).optional()
  ),
  status: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? undefined : String(val).trim()),
    z.enum(['ACTIVE', 'DISABLED', 'SUSPENDED'], { message: 'Invalid status filter' }).optional()
  ),
  page: z.preprocess(
    (val) => parseOptionalInt(val, 'page'),
    z
      .number({ invalid_type_error: 'Page index must be a valid integer' })
      .int('Page index must be a valid integer')
      .min(0, 'Page index must not be negative')
      .optional()
  ),
  size: z.preprocess(
    (val) => parseOptionalInt(val, 'size'),
    z
      .number({ invalid_type_error: 'Page size must be a valid integer' })
      .int('Page size must be a valid integer')
      .min(1, 'Page size must be between 1 and 100')
      .max(100, 'Page size must be between 1 and 100')
      .optional()
  ),
  sortBy: z
    .union([z.string(), z.undefined()])
    .transform((val) => (val && val.trim().length > 0 ? val.trim() : 'userId')),
  sortDir: z
    .union([z.string(), z.undefined()])
    .transform((val) => (val && val.trim().toLowerCase() === 'desc' ? 'desc' : 'asc'))
});

export const userIdParamSchema = z.object({
  userId: z
    .string({ required_error: 'User ID is required' })
    .trim()
    .regex(/^[1-9]\d*$/, 'Invalid userId parameter')
    .transform((val) => Number(val))
});

export const adminResetPasswordSchema = z.object({
  newPassword: z
    .string({
      required_error: 'New password is required',
      invalid_type_error: 'New password is required'
    })
    .refine((val) => val.trim().length > 0, { message: 'New password is required' })
    .refine((val) => val.length >= 8, { message: 'Password must be at least 8 characters' })
});

export const adminUpdateUserSchema = z.object({
  fullName: z
    .string({ required_error: 'Full name is required', invalid_type_error: 'Full name is required' })
    .trim()
    .min(1, 'Full name is required'),
  dob: z
    .string({ required_error: 'Date of birth is required', invalid_type_error: 'Date of birth is required' })
    .trim()
    .min(1, 'Date of birth is required')
    .refine(isPastDateString, { message: 'Date of birth must be in the past' }),
  email: z
    .string({ required_error: 'Email is required', invalid_type_error: 'Email is required' })
    .trim()
    .min(1, 'Email is required')
    .refine((val) => EMAIL_RE.test(val), { message: 'Invalid email format' })
    .transform((val) => val.toLowerCase()),
  phoneNumber: z
    .union([z.string(), z.null(), z.undefined()])
    .transform((val) => {
      if (val === null || val === undefined) return null;
      const trimmed = val.trim();
      return trimmed.length > 0 ? trimmed : null;
    })
});
