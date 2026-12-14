import { describe, expect, it } from 'vitest';
import {
  auditoriumIdParamSchema,
  createAuditoriumSchema,
  updateAuditoriumSchema
} from '../../src/modules/theatres/auditorium.validation.js';

describe('Auditorium DTO & Param Validation', () => {
  it('validates and trims createAuditoriumSchema and rejects blank name or dimensions < 1', () => {
    const parsed = createAuditoriumSchema.parse({
      auditoriumName: '  IMAX Screen 1  ',
      rows: 12,
      columns: 20
    });
    expect(parsed).toEqual({
      auditoriumName: 'IMAX Screen 1',
      rows: 12,
      columns: 20
    });

    expect(
      createAuditoriumSchema.safeParse({ auditoriumName: '   ', rows: 10, columns: 10 }).success
    ).toBe(false);
    expect(
      createAuditoriumSchema.safeParse({ auditoriumName: 'Screen 1', rows: 0, columns: 10 }).success
    ).toBe(false);
    expect(
      createAuditoriumSchema.safeParse({ auditoriumName: 'Screen 1', rows: 10, columns: 0 }).success
    ).toBe(false);
    expect(
      createAuditoriumSchema.safeParse({ auditoriumName: 'Screen 1', rows: 1.5, columns: 10 }).success
    ).toBe(false);
  });

  it('validates updateAuditoriumSchema and auditoriumIdParamSchema', () => {
    const updated = updateAuditoriumSchema.parse({
      auditoriumName: '  Screen 2  ',
      rows: 8,
      columns: 14
    });
    expect(updated).toEqual({
      auditoriumName: 'Screen 2',
      rows: 8,
      columns: 14
    });

    expect(auditoriumIdParamSchema.parse({ auditoriumId: '42' }).auditoriumId).toBe(42);
    expect(auditoriumIdParamSchema.safeParse({ auditoriumId: '0' }).success).toBe(false);
    expect(auditoriumIdParamSchema.safeParse({ auditoriumId: '-3' }).success).toBe(false);
    expect(auditoriumIdParamSchema.safeParse({ auditoriumId: 'abc' }).success).toBe(false);
  });
});
