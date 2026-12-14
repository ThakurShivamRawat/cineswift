import { z } from 'zod';

const positiveIntParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

const positiveIntField = (name) =>
  z
    .number({
      required_error: `${name} must not be null`,
      invalid_type_error: `${name} must be a positive integer`
    })
    .int(`${name} must be an integer`)
    .positive(`${name} must be positive`);

export const initiatePaymentSchema = z.object({
  bookingId: positiveIntField('Booking ID'),
  idempotencyKey: z
    .string({ invalid_type_error: 'Idempotency key must be a string' })
    .trim()
    .max(64, 'Idempotency key must not exceed 64 characters')
    .optional()
});

export const simulatePaymentSchema = z.object({
  outcome: z.preprocess(
    (val) => (typeof val === 'string' ? val.trim().toUpperCase() : val),
    z.enum(['SUCCESS', 'FAILURE', 'EXPIRED', 'PENDING'], {
      required_error: 'Outcome must not be null',
      invalid_type_error: 'Outcome must be SUCCESS, FAILURE, EXPIRED, or PENDING'
    })
  ),
  reason: z.preprocess(
    (val) => (val === null ? undefined : val),
    z
      .string({ invalid_type_error: 'Reason must be a string' })
      .max(255, 'Failure reason must not exceed 255 characters')
      .transform((val) => val.trim())
      .optional()
  )
});

export const paymentIdParamSchema = z.object({
  paymentId: positiveIntParam('paymentId')
});

export const paymentBookingIdParamSchema = z.object({
  bookingId: positiveIntParam('bookingId')
});

const statusEnum = z
  .string()
  .trim()
  .transform((v) => v.toUpperCase())
  .refine(
    (v) => ['INITIATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED'].includes(v),
    'Invalid payment status'
  );

const refundEnum = z
  .string()
  .trim()
  .transform((v) => v.toUpperCase())
  .refine(
    (v) => ['NONE', 'REQUIRED', 'COMPLETED', 'FAILED'].includes(v),
    'Invalid refund status'
  );

export const adminPaymentsQuerySchema = z.object({
  bookingId: positiveIntParam('bookingId').optional(),
  userId: positiveIntParam('userId').optional(),
  status: statusEnum.optional(),
  paymentStatus: statusEnum.optional(),
  refundStatus: refundEnum.optional(),
  failedRefundsOnly: z
    .string()
    .trim()
    .transform((v) => v.toLowerCase() === 'true')
    .optional(),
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
    .refine((v) => v >= 1 && v <= 100, 'Page size must be between 1 and 100')
    .optional()
});
