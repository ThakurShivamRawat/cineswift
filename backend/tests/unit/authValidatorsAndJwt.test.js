import { describe, expect, it } from 'vitest';
import { registerUserSchema } from '../../src/modules/users/user.validation.js';
import { changePasswordSchema, loginSchema } from '../../src/modules/auth/auth.validation.js';
import { signAccessToken, verifyAccessToken } from '../../src/modules/auth/jwt.service.js';

describe('Auth & Registration DTO Validation', () => {
  it('normalizes email and trims fullName on registerUserSchema', () => {
    const parsed = registerUserSchema.parse({
      fullName: '  Alice Customer  ',
      dob: '1995-04-15',
      email: '  ALICE@Example.COM ',
      password: 'Password123!',
      phoneNumber: ' +15550100001 '
    });

    expect(parsed.fullName).toBe('Alice Customer');
    expect(parsed.email).toBe('alice@example.com');
    expect(parsed.phoneNumber).toBe('+15550100001');
  });

  it('rejects future dob, invalid email, and short password on registration', () => {
    const tomorrow = new Date(Date.now() + 86400_000).toISOString().slice(0, 10);
    const result = registerUserSchema.safeParse({
      fullName: '',
      dob: tomorrow,
      email: 'bad-email',
      password: 'short'
    });

    expect(result.success).toBe(false);
    expect(result.error.issues.length).toBeGreaterThanOrEqual(4);
  });

  it('normalizes email on loginSchema and rejects blank password', () => {
    const ok = loginSchema.parse({ email: '  USER@Example.COM ', password: 'Password123!' });
    expect(ok.email).toBe('user@example.com');

    const bad = loginSchema.safeParse({ email: 'bad', password: '' });
    expect(bad.success).toBe(false);
  });

  it('supports camelCase and snake_case aliases on changePasswordSchema', () => {
    const parsed = changePasswordSchema.parse({
      current_password: 'OldPassword123!',
      new_password: 'NewPassword456!'
    });
    expect(parsed.currentPassword).toBe('OldPassword123!');
    expect(parsed.newPassword).toBe('NewPassword456!');

    const bad = changePasswordSchema.safeParse({
      currentPassword: 'OldPassword123!',
      newPassword: 'short'
    });
    expect(bad.success).toBe(false);
  });
});

describe('JWT Service', () => {
  const jwtConfig = {
    secret: 'unit_test_jwt_secret_minimum_32_characters_long_key',
    issuer: 'cineswift',
    expirationSeconds: 86400
  };

  it('signs and verifies HS256 JWT with sub, email, role, and authVersion', () => {
    const token = signAccessToken(
      { userId: 7, userEmail: 'cust@example.com', userRole: 'CUSTOMER', authVersion: 2 },
      jwtConfig
    );
    const claims = verifyAccessToken(token, jwtConfig);
    expect(claims.sub).toBe('7');
    expect(claims.iss).toBe('cineswift');
    expect(claims.email).toBe('cust@example.com');
    expect(claims.role).toBe('CUSTOMER');
    expect(claims.authVersion).toBe(2);
  });

  it('rejects JWT signed with wrong secret or wrong issuer', () => {
    const token = signAccessToken(
      { userId: 7, userEmail: 'cust@example.com', userRole: 'CUSTOMER', authVersion: 0 },
      jwtConfig
    );

    expect(() =>
      verifyAccessToken(token, { ...jwtConfig, secret: 'different_secret_with_minimum_32_characters_long' })
    ).toThrow();

    expect(() =>
      verifyAccessToken(token, { ...jwtConfig, issuer: 'other-issuer' })
    ).toThrow();
  });
});
