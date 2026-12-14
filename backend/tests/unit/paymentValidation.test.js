import { describe, expect, it } from 'vitest';
import {
  adminPaymentsQuerySchema,
  initiatePaymentSchema,
  paymentBookingIdParamSchema,
  paymentIdParamSchema,
  simulatePaymentSchema
} from '../../src/modules/payments/payment.validation.js';

describe('Payment DTO, Param & Query Validation', () => {
  it('validates initiatePaymentSchema, simulatePaymentSchema, params, and adminPaymentsQuerySchema', () => {
    expect(
      initiatePaymentSchema.parse({ bookingId: 12, idempotencyKey: '  key-123  ' })
    ).toEqual({
      bookingId: 12,
      idempotencyKey: 'key-123'
    });

    expect(initiatePaymentSchema.parse({ bookingId: 12 })).toEqual({
      bookingId: 12
    });

    expect(
      simulatePaymentSchema.parse({ outcome: 'success', reason: '  ok  ' })
    ).toEqual({
      outcome: 'SUCCESS',
      reason: 'ok'
    });

    expect(paymentIdParamSchema.parse({ paymentId: '7' })).toEqual({ paymentId: 7 });
    expect(paymentBookingIdParamSchema.parse({ bookingId: '9' })).toEqual({
      bookingId: 9
    });

    expect(
      adminPaymentsQuerySchema.parse({
        bookingId: '5',
        userId: '2',
        paymentStatus: 'succeeded',
        refundStatus: 'failed',
        failedRefundsOnly: 'true',
        page: '1',
        size: '25'
      })
    ).toEqual({
      bookingId: 5,
      userId: 2,
      paymentStatus: 'SUCCEEDED',
      refundStatus: 'FAILED',
      failedRefundsOnly: true,
      page: 1,
      size: 25
    });
  });

  it('rejects invalid bookingId, oversized idempotencyKey/reason, invalid outcomes, and bad paging', () => {
    expect(initiatePaymentSchema.safeParse({ bookingId: 0 }).success).toBe(false);
    expect(
      initiatePaymentSchema.safeParse({
        bookingId: 1,
        idempotencyKey: 'k'.repeat(65)
      }).success
    ).toBe(false);
    expect(simulatePaymentSchema.safeParse({ outcome: 'INVALID' }).success).toBe(false);
    expect(
      simulatePaymentSchema.safeParse({
        outcome: 'FAILURE',
        reason: 'r'.repeat(256)
      }).success
    ).toBe(false);
    expect(paymentIdParamSchema.safeParse({ paymentId: 'abc' }).success).toBe(false);
    expect(adminPaymentsQuerySchema.safeParse({ page: '-1' }).success).toBe(false);
    expect(adminPaymentsQuerySchema.safeParse({ size: '101' }).success).toBe(false);
  });
});
