import { describe, expect, it } from 'vitest';
import {
  certificateBodySchema,
  createIdParamSchema,
  genreBodySchema,
  languageBodySchema,
  projectionBodySchema
} from '../../src/modules/metadata/metadata.validation.js';

describe('Metadata DTO & Param Validation', () => {
  it('validates and trims genreBodySchema (max 50)', () => {
    expect(genreBodySchema.parse({ genreName: '  Sci-Fi  ' }).genreName).toBe('Sci-Fi');
    expect(genreBodySchema.safeParse({ genreName: '   ' }).success).toBe(false);
    expect(genreBodySchema.safeParse({ genreName: 'a'.repeat(51) }).success).toBe(false);
  });

  it('validates and trims languageBodySchema (max 50)', () => {
    expect(languageBodySchema.parse({ languageName: '  Hindi  ' }).languageName).toBe('Hindi');
    expect(languageBodySchema.safeParse({ languageName: '' }).success).toBe(false);
    expect(languageBodySchema.safeParse({ languageName: 'a'.repeat(51) }).success).toBe(false);
  });

  it('validates certificateBodySchema and normalizes blank description to null', () => {
    const parsed = certificateBodySchema.parse({
      certificateSymbol: '  UA 13+  ',
      certificateDescription: '   '
    });
    expect(parsed.certificateSymbol).toBe('UA 13+');
    expect(parsed.certificateDescription).toBeNull();

    const withDesc = certificateBodySchema.parse({
      certificateSymbol: 'A',
      certificateDescription: '  Adults Only  '
    });
    expect(withDesc.certificateDescription).toBe('Adults Only');

    expect(certificateBodySchema.safeParse({ certificateSymbol: '' }).success).toBe(false);
    expect(
      certificateBodySchema.safeParse({
        certificateSymbol: 'UA',
        certificateDescription: 'a'.repeat(256)
      }).success
    ).toBe(false);
  });

  it('validates projectionBodySchema (max 100) and uppercases trimmed projectionName', () => {
    expect(projectionBodySchema.parse({ projectionName: '  imax laser  ' }).projectionName).toBe('IMAX LASER');
    expect(projectionBodySchema.safeParse({ projectionName: '   ' }).success).toBe(false);
    expect(projectionBodySchema.safeParse({ projectionName: 'a'.repeat(101) }).success).toBe(false);
  });

  it('validates positive integer metadata ID params', () => {
    const schema = createIdParamSchema('genreId');
    expect(schema.parse({ genreId: '12' }).genreId).toBe(12);
    expect(schema.safeParse({ genreId: '0' }).success).toBe(false);
    expect(schema.safeParse({ genreId: 'abc' }).success).toBe(false);
  });
});
