import { describe, expect, it } from 'vitest';
import {
  listUsersQuerySchema,
  userIdParamSchema
} from '../../src/modules/users/user.validation.js';

describe('Admin Users Query & Param Validation', () => {
  it('accepts empty query object without forcing paged mode flags', () => {
    const parsed = listUsersQuerySchema.parse({});
    expect(parsed.page).toBeUndefined();
    expect(parsed.size).toBeUndefined();
    expect(parsed.search).toBeUndefined();
    expect(parsed.role).toBeUndefined();
    expect(parsed.status).toBeUndefined();
    expect(parsed.sortBy).toBe('userId');
    expect(parsed.sortDir).toBe('asc');
  });

  it('validates filter, pagination, and sort parameters when supplied', () => {
    const parsed = listUsersQuerySchema.parse({
      search: '  alice@example.com  ',
      role: 'HOST',
      status: 'ACTIVE',
      page: '1',
      size: '25',
      sortBy: 'email',
      sortDir: 'desc'
    });

    expect(parsed.search).toBe('alice@example.com');
    expect(parsed.role).toBe('HOST');
    expect(parsed.status).toBe('ACTIVE');
    expect(parsed.page).toBe(1);
    expect(parsed.size).toBe(25);
    expect(parsed.sortBy).toBe('email');
    expect(parsed.sortDir).toBe('desc');
  });

  it('rejects negative page, out-of-range size, and invalid role/status enums', () => {
    expect(listUsersQuerySchema.safeParse({ page: '-1' }).success).toBe(false);
    expect(listUsersQuerySchema.safeParse({ size: '0' }).success).toBe(false);
    expect(listUsersQuerySchema.safeParse({ size: '101' }).success).toBe(false);
    expect(listUsersQuerySchema.safeParse({ page: 'abc' }).success).toBe(false);
    expect(listUsersQuerySchema.safeParse({ role: 'SUPERUSER' }).success).toBe(false);
    expect(listUsersQuerySchema.safeParse({ status: 'DELETED' }).success).toBe(false);
  });

  it('validates numeric positive userId route parameter', () => {
    expect(userIdParamSchema.parse({ userId: '42' }).userId).toBe(42);
    expect(userIdParamSchema.safeParse({ userId: 'abc' }).success).toBe(false);
    expect(userIdParamSchema.safeParse({ userId: '0' }).success).toBe(false);
    expect(userIdParamSchema.safeParse({ userId: '-5' }).success).toBe(false);
  });
});
