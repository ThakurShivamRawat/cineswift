import { describe, expect, it } from 'vitest';
import {
  ticketBookingIdParamSchema,
  ticketVerifyParamSchema
} from '../../src/modules/tickets/ticket.validation.js';
import { computeTicketVerificationState } from '../../src/modules/tickets/ticket.service.js';

describe('Ticket Param Validation & Verification State Rules', () => {
  it('validates bookingId and ticketNumber route parameters', () => {
    expect(ticketBookingIdParamSchema.parse({ bookingId: '42' })).toEqual({ bookingId: 42 });
    expect(ticketBookingIdParamSchema.safeParse({ bookingId: '0' }).success).toBe(false);
    expect(ticketBookingIdParamSchema.safeParse({ bookingId: '-5' }).success).toBe(false);
    expect(ticketBookingIdParamSchema.safeParse({ bookingId: 'abc' }).success).toBe(false);

    expect(ticketVerifyParamSchema.parse({ ticketNumber: '  TKT-ABC123  ' })).toEqual({
      ticketNumber: 'TKT-ABC123'
    });
  });

  it('computes ticket verification validity and reported status across booking/show states', () => {
    expect(
      computeTicketVerificationState({
        ticketStatus: 'ACTIVE',
        bookingStatus: 'CONFIRMED',
        showStatus: 'SCHEDULED'
      })
    ).toEqual({ valid: true, reportedStatus: 'ACTIVE' });

    expect(
      computeTicketVerificationState({
        ticketStatus: 'ACTIVE',
        bookingStatus: 'CONFIRMED',
        showStatus: 'COMPLETED'
      })
    ).toEqual({ valid: false, reportedStatus: 'ACTIVE' });

    expect(
      computeTicketVerificationState({
        ticketStatus: 'ACTIVE',
        bookingStatus: 'CANCELLED',
        showStatus: 'SCHEDULED'
      })
    ).toEqual({ valid: false, reportedStatus: 'CANCELLED' });

    expect(
      computeTicketVerificationState({
        ticketStatus: 'ACTIVE',
        bookingStatus: 'CONFIRMED',
        showStatus: 'CANCELLED'
      })
    ).toEqual({ valid: false, reportedStatus: 'CANCELLED' });

    expect(
      computeTicketVerificationState({
        ticketStatus: 'CANCELLED',
        bookingStatus: 'CANCELLED',
        showStatus: 'SCHEDULED'
      })
    ).toEqual({ valid: false, reportedStatus: 'CANCELLED' });
  });
});
