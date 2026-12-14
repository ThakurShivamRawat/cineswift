import { describe, expect, it } from 'vitest';
import {
  createSeatSchema,
  seatIdParamSchema,
  updateSeatSchema
} from '../../src/modules/theatres/seat.validation.js';

describe('Seat DTO & Param Validation', () => {
  it('validates and trims rowName while preserving case and enforces numeric bounds', () => {
    const created = createSeatSchema.parse({
      rowName: '  Ab  ',
      seatPosition: 1,
      gridRow: 0,
      gridCol: 0
    });
    expect(created).toEqual({
      rowName: 'Ab',
      seatPosition: 1,
      gridRow: 0,
      gridCol: 0
    });

    const updated = updateSeatSchema.parse({
      rowName: ' C ',
      seatPosition: 12,
      gridRow: 4,
      gridCol: 9
    });
    expect(updated).toEqual({
      rowName: 'C',
      seatPosition: 12,
      gridRow: 4,
      gridCol: 9
    });

    expect(
      createSeatSchema.safeParse({ rowName: '  ', seatPosition: 1, gridRow: 0, gridCol: 0 }).success
    ).toBe(false);
    expect(
      createSeatSchema.safeParse({ rowName: 'A', seatPosition: 0, gridRow: 0, gridCol: 0 }).success
    ).toBe(false);
    expect(
      createSeatSchema.safeParse({ rowName: 'A', seatPosition: 1, gridRow: -1, gridCol: 0 }).success
    ).toBe(false);
    expect(
      createSeatSchema.safeParse({ rowName: 'A', seatPosition: 1, gridRow: 0, gridCol: -1 }).success
    ).toBe(false);
    expect(
      createSeatSchema.safeParse({ rowName: 'A', seatPosition: 1.5, gridRow: 0, gridCol: 0 }).success
    ).toBe(false);
  });

  it('validates positive integer seatIdParamSchema', () => {
    expect(seatIdParamSchema.parse({ seatId: '25' }).seatId).toBe(25);
    expect(seatIdParamSchema.safeParse({ seatId: '0' }).success).toBe(false);
    expect(seatIdParamSchema.safeParse({ seatId: '-5' }).success).toBe(false);
    expect(seatIdParamSchema.safeParse({ seatId: 'abc' }).success).toBe(false);
  });
});
