import { describe, expect, it } from 'vitest';
import {
  createSectionSchema,
  sectionIdParamSchema,
  updateSectionSchema
} from '../../src/modules/theatres/section.validation.js';

describe('Section DTO & Param Validation', () => {
  it('validates, trims, and uppercases sectionName in createSectionSchema and updateSectionSchema', () => {
    const created = createSectionSchema.parse({ sectionName: '  PremiumGold  ' });
    expect(created).toEqual({ sectionName: 'PREMIUMGOLD' });

    const updated = updateSectionSchema.parse({ sectionName: '  royal_balcony ' });
    expect(updated).toEqual({ sectionName: 'ROYAL_BALCONY' });

    expect(createSectionSchema.safeParse({ sectionName: '   ' }).success).toBe(false);
    expect(createSectionSchema.safeParse({}).success).toBe(false);
    expect(updateSectionSchema.safeParse({ sectionName: '' }).success).toBe(false);
  });

  it('validates positive integer sectionIdParamSchema', () => {
    expect(sectionIdParamSchema.parse({ sectionId: '17' }).sectionId).toBe(17);
    expect(sectionIdParamSchema.safeParse({ sectionId: '0' }).success).toBe(false);
    expect(sectionIdParamSchema.safeParse({ sectionId: '-1' }).success).toBe(false);
    expect(sectionIdParamSchema.safeParse({ sectionId: 'xyz' }).success).toBe(false);
  });
});
