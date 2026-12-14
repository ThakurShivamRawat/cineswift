import { describe, expect, it } from 'vitest';
import { replaceShowPricingSchema } from '../../src/modules/shows/show.validation.js';

describe('Show Pricing DTO Validation', () => {
  it('accepts canonical sections array and @JsonAlias prices array with valid decimal prices', () => {
    const canonical = replaceShowPricingSchema.parse({
      sections: [
        { sectionId: 1, price: 250 },
        { sectionId: 2, price: 399.5 }
      ]
    });
    expect(canonical).toEqual({
      sections: [
        { sectionId: 1, price: 250 },
        { sectionId: 2, price: 399.5 }
      ]
    });

    const aliased = replaceShowPricingSchema.parse({
      prices: [{ sectionId: 3, price: 0.01 }]
    });
    expect(aliased).toEqual({
      sections: [{ sectionId: 3, price: 0.01 }]
    });
  });

  it('rejects empty sections, non-positive prices, >2 decimal digits, and invalid sectionIds', () => {
    expect(replaceShowPricingSchema.safeParse({ sections: [] }).success).toBe(false);
    expect(replaceShowPricingSchema.safeParse({}).success).toBe(false);
    expect(
      replaceShowPricingSchema.safeParse({
        sections: [{ sectionId: 1, price: 0 }]
      }).success
    ).toBe(false);
    expect(
      replaceShowPricingSchema.safeParse({
        sections: [{ sectionId: 1, price: -10 }]
      }).success
    ).toBe(false);
    expect(
      replaceShowPricingSchema.safeParse({
        sections: [{ sectionId: 1, price: 199.999 }]
      }).success
    ).toBe(false);
    expect(
      replaceShowPricingSchema.safeParse({
        sections: [{ sectionId: 1, price: 100000000 }]
      }).success
    ).toBe(false);
    expect(
      replaceShowPricingSchema.safeParse({
        sections: [{ sectionId: 0, price: 150 }]
      }).success
    ).toBe(false);
  });
});
