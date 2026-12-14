import { z } from 'zod';

const positiveIntParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

export const ticketBookingIdParamSchema = z.object({
  bookingId: positiveIntParam('bookingId')
});

export const ticketVerifyParamSchema = z.object({
  ticketNumber: z.string().trim()
});
