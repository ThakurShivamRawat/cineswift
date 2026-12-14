import { describe, expect, it } from 'vitest';
import { adminResetPasswordSchema } from '../../src/modules/users/user.validation.js';

describe('Admin Reset Password Validation', () => {
  it('accepts valid newPassword with at least 8 characters', () => {
    const parsed = adminResetPasswordSchema.parse({ newPassword: 'ValidPassword123!' });
    expect(parsed.newPassword).toBe('ValidPassword123!');
  });

  it('rejects missing, blank, or short (< 8 chars) newPassword', () => {
    expect(adminResetPasswordSchema.safeParse({}).success).toBe(false);
    expect(adminResetPasswordSchema.safeParse({ newPassword: '' }).success).toBe(false);
    expect(adminResetPasswordSchema.safeParse({ newPassword: '   ' }).success).toBe(false);
    expect(adminResetPasswordSchema.safeParse({ newPassword: 'short' }).success).toBe(false);
  });
});
