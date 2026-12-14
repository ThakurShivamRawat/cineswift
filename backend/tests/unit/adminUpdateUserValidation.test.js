import { describe, expect, it } from 'vitest';
import { adminUpdateUserSchema } from '../../src/modules/users/user.validation.js';

describe('Admin Update User DTO Validation', () => {
  it('validates required fields, trims strings, and normalizes email to lowercase', () => {
    const parsed = adminUpdateUserSchema.parse({
      fullName: '  Updated Name  ',
      dob: '1991-09-10',
      email: '  UPDATED.User@Example.COM  ',
      phoneNumber: '  +15550101111  '
    });

    expect(parsed.fullName).toBe('Updated Name');
    expect(parsed.dob).toBe('1991-09-10');
    expect(parsed.email).toBe('updated.user@example.com');
    expect(parsed.phoneNumber).toBe('+15550101111');
  });

  it('normalizes omitted or blank phoneNumber to null', () => {
    const omitted = adminUpdateUserSchema.parse({
      fullName: 'User One',
      dob: '1990-01-01',
      email: 'one@example.com'
    });
    expect(omitted.phoneNumber).toBeNull();

    const empty = adminUpdateUserSchema.parse({
      fullName: 'User One',
      dob: '1990-01-01',
      email: 'one@example.com',
      phoneNumber: '   '
    });
    expect(empty.phoneNumber).toBeNull();
  });

  it('rejects blank fullName, missing/future dob, and missing/invalid email', () => {
    const tomorrow = new Date(Date.now() + 86400_000).toISOString().slice(0, 10);

    expect(
      adminUpdateUserSchema.safeParse({
        fullName: '   ',
        dob: '1990-01-01',
        email: 'valid@example.com'
      }).success
    ).toBe(false);

    expect(
      adminUpdateUserSchema.safeParse({
        fullName: 'Valid Name',
        dob: tomorrow,
        email: 'valid@example.com'
      }).success
    ).toBe(false);

    expect(
      adminUpdateUserSchema.safeParse({
        fullName: 'Valid Name',
        email: 'valid@example.com'
      }).success
    ).toBe(false);

    expect(
      adminUpdateUserSchema.safeParse({
        fullName: 'Valid Name',
        dob: '1990-01-01',
        email: 'not-an-email'
      }).success
    ).toBe(false);
  });
});
