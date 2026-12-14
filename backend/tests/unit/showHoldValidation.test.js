import { describe, expect, it } from 'vitest';
import {
  createHoldSchema,
  holdParamsSchema
} from '../../src/modules/shows/show.validation.js';

describe('Seat Hold DTO & Param Validation', () => {
  it('validates createHoldSchema seatIds and holdParamsSchema', () => {
    const parsed = createHoldSchema.parse({ seatIds: [5, 2, 9] });
    expect(parsed).toEqual({ seatIds: [5, 2, 9] });

    const params = holdParamsSchema.parse({
      showId: '12',
      holdId: '7f1b4d82-2f0a-4a51-9b19-1d2e3f4a5b6c'
    });
    expect(params).toEqual({
      showId: 12,
      holdId: '7f1b4d82-2f0a-4a51-9b19-1d2e3f4a5b6c'
    });
  });

  it('rejects empty, >10, duplicate, or invalid seatIds and invalid hold params', () => {
    expect(createHoldSchema.safeParse({ seatIds: [] }).success).toBe(false);
    expect(
      createHoldSchema.safeParse({
        seatIds: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11]
      }).success
    ).toBe(false);
    expect(createHoldSchema.safeParse({ seatIds: [1, 2, 1] }).success).toBe(false);
    expect(createHoldSchema.safeParse({ seatIds: [0, 2] }).success).toBe(false);
    expect(createHoldSchema.safeParse({ seatIds: [-3] }).success).toBe(false);
    expect(holdParamsSchema.safeParse({ showId: '0', holdId: 'abc' }).success).toBe(false);
    expect(holdParamsSchema.safeParse({ showId: '5', holdId: '   ' }).success).toBe(false);
  });
});
