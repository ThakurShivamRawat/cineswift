import { describe, expect, it } from 'vitest';
import {
  updatePhoneNumberSchema,
  updateUserProfileSchema
} from '../../src/modules/users/user.validation.js';

describe('User Profile & Phone DTO Validation', () => {
  it('accepts partial updateUserProfileSchema fields and trims fullName and phoneNumber', () => {
    const parsed = updateUserProfileSchema.parse({
      fullName: '  Alice Smith  ',
      dob: '1994-06-15',
      phoneNumber: ' +1234567890 '
    });

    expect(parsed.fullName).toBe('Alice Smith');
    expect(parsed.dob).toBe('1994-06-15');
    expect(parsed.phoneNumber).toBe('+1234567890');
  });

  it('allows empty object or omitted optional fields on updateUserProfileSchema', () => {
    const parsed = updateUserProfileSchema.parse({ fullName: 'Only Name' });
    expect(parsed.fullName).toBe('Only Name');
    expect(parsed.dob).toBeUndefined();
    expect(parsed.phoneNumber).toBeUndefined();
  });

  it('rejects blank/overlong fullName, future dob, and invalid phoneNumber on updateUserProfileSchema', () => {
    const tomorrow = new Date(Date.now() + 86400_000).toISOString().slice(0, 10);

    expect(updateUserProfileSchema.safeParse({ fullName: '   ' }).success).toBe(false);
    expect(updateUserProfileSchema.safeParse({ fullName: 'a'.repeat(101) }).success).toBe(false);
    expect(updateUserProfileSchema.safeParse({ dob: tomorrow }).success).toBe(false);
    expect(updateUserProfileSchema.safeParse({ phoneNumber: '123-abc' }).success).toBe(false);
    expect(updateUserProfileSchema.safeParse({ phoneNumber: '12345' }).success).toBe(false);
  });

  it('validates updatePhoneNumberSchema (required, trimmed, 7-15 digits with optional +)', () => {
    const ok = updatePhoneNumberSchema.parse({ phoneNumber: ' +919876543210 ' });
    expect(ok.phoneNumber).toBe('+919876543210');

    expect(updatePhoneNumberSchema.safeParse({ phoneNumber: '' }).success).toBe(false);
    expect(updatePhoneNumberSchema.safeParse({ phoneNumber: '   ' }).success).toBe(false);
    expect(updatePhoneNumberSchema.safeParse({ phoneNumber: '12345' }).success).toBe(false);
    expect(updatePhoneNumberSchema.safeParse({ phoneNumber: '+1234567890123456' }).success).toBe(false);
    expect(updatePhoneNumberSchema.safeParse({}).success).toBe(false);
  });
});
