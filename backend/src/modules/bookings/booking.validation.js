import { z } from 'zod';

const positiveIntParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

export const createBookingSchema = z.object({
  holdId: z
    .string({
      required_error: 'Hold ID must not be blank',
      invalid_type_error: 'Hold ID must not be blank'
    })
    .trim()
    .min(1, 'Hold ID must not be blank')
    .max(64, 'Hold ID must not exceed 64 characters')
});

export const cancelBookingSchema = z.object({
  cancellationReason: z
    .string({
      required_error: 'Cancellation reason must not be blank',
      invalid_type_error: 'Cancellation reason must not be blank'
    })
    .trim()
    .min(1, 'Cancellation reason must not be blank')
    .max(100, 'Cancellation reason must not exceed 100 characters')
});

export const bookingIdParamSchema = z.object({
  bookingId: positiveIntParam('bookingId')
});

export const myBookingsQuerySchema = z.object({
  page: z
    .string()
    .trim()
    .regex(/^\d+$/, 'Page index must not be negative')
    .transform(Number)
    .optional(),
  size: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'Page size must be between 1 and 100')
    .transform(Number)
    .refine((val) => val >= 1 && val <= 100, 'Page size must be between 1 and 100')
    .optional(),
  status: z
    .string()
    .trim()
    .transform((val) => val.toUpperCase())
    .refine(
      (val) => ['PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED'].includes(val),
      'Invalid booking status filter'
    )
    .optional(),
  timeline: z
    .string()
    .trim()
    .transform((val) => val.toUpperCase())
    .refine((val) => ['UPCOMING', 'PAST'].includes(val), 'Invalid timeline filter')
    .optional()
});
