import { describe, expect, it } from 'vitest';
import {
  createTheatreSchema,
  listTheatresQuerySchema,
  nearbyTheatresQuerySchema,
  theatreIdParamSchema,
  updateTheatreSchema
} from '../../src/modules/theatres/theatre.validation.js';

describe('Theatre DTO, Query & Param Validation', () => {
  const validPayload = {
    theatreName: '  PVR Orion  ',
    theatreLatitude: 12.9716,
    theatreLongitude: 77.5946,
    state: ' Karnataka ',
    addressLine: ' 123 Brigade Rd ',
    locality: ' MG Road ',
    pincode: ' 560001 ',
    city: ' Bangalore '
  };

  it('validates and trims createTheatreSchema and rejects out-of-range coordinates', () => {
    const parsed = createTheatreSchema.parse({ ...validPayload, ownerUserId: 5 });
    expect(parsed.theatreName).toBe('PVR Orion');
    expect(parsed.city).toBe('Bangalore');
    expect(parsed.ownerUserId).toBe(5);

    expect(createTheatreSchema.safeParse({ ...validPayload, theatreName: '   ' }).success).toBe(false);
    expect(createTheatreSchema.safeParse({ ...validPayload, theatreLatitude: 95 }).success).toBe(false);
    expect(createTheatreSchema.safeParse({ ...validPayload, theatreLongitude: -181 }).success).toBe(false);
  });

  it('validates updateTheatreSchema including optional theatreStatus and ownerUserId', () => {
    const parsed = updateTheatreSchema.parse({
      ...validPayload,
      theatreStatus: 'ACTIVE',
      ownerUserId: 9
    });
    expect(parsed.theatreStatus).toBe('ACTIVE');
    expect(parsed.ownerUserId).toBe(9);
  });

  it('validates nearbyTheatresQuerySchema bounds and limit/offset conversion', () => {
    const basic = nearbyTheatresQuerySchema.parse({
      latitude: '12.97',
      longitude: '77.59'
    });
    expect(basic).toEqual({
      latitude: 12.97,
      longitude: 77.59,
      radiusKm: 10,
      page: 0,
      size: 20
    });

    const withOffsetLimit = nearbyTheatresQuerySchema.parse({
      latitude: '12.97',
      longitude: '77.59',
      radiusKm: '25',
      limit: '10',
      offset: '20'
    });
    expect(withOffsetLimit.page).toBe(2);
    expect(withOffsetLimit.size).toBe(10);

    expect(nearbyTheatresQuerySchema.safeParse({ latitude: '91', longitude: '77' }).success).toBe(false);
    expect(nearbyTheatresQuerySchema.safeParse({ latitude: '12', longitude: '77', radiusKm: '0' }).success).toBe(false);
    expect(nearbyTheatresQuerySchema.safeParse({ latitude: '12', longitude: '77', radiusKm: '101' }).success).toBe(false);
    expect(nearbyTheatresQuerySchema.safeParse({ latitude: '12', longitude: '77', size: '51' }).success).toBe(false);
  });

  it('validates listTheatresQuerySchema and theatreIdParamSchema', () => {
    const listParsed = listTheatresQuerySchema.parse({
      city: ' Bangalore ',
      status: 'active'
    });
    expect(listParsed.city).toBe('Bangalore');
    expect(listParsed.status).toBe('ACTIVE');

    expect(listTheatresQuerySchema.safeParse({ status: 'UNKNOWN' }).success).toBe(false);
    expect(theatreIdParamSchema.parse({ theatreId: '15' }).theatreId).toBe(15);
    expect(theatreIdParamSchema.safeParse({ theatreId: '0' }).success).toBe(false);
    expect(theatreIdParamSchema.safeParse({ theatreId: 'abc' }).success).toBe(false);
  });
});
