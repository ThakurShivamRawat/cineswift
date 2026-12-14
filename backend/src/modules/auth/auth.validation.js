import { z } from 'zod';

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export const loginSchema = z.object({
  email: z
    .string({ required_error: 'Email is required', invalid_type_error: 'Email is required' })
    .trim()
    .min(1, 'Email is required')
    .refine((val) => EMAIL_RE.test(val), { message: 'Email must be a valid email address' })
    .transform((val) => val.toLowerCase()),
  password: z
    .string({ required_error: 'Password is required', invalid_type_error: 'Password is required' })
    .trim()
    .min(1, 'Password is required')
});

export const changePasswordSchema = z.preprocess(
  (raw) => {
    if (!raw || typeof raw !== 'object') return raw;
    return {
      currentPassword: raw.currentPassword ?? raw.current_password,
      newPassword: raw.newPassword ?? raw.new_password
    };
  },
  z.object({
    currentPassword: z
      .string({
        required_error: 'Current password is required',
        invalid_type_error: 'Current password is required'
      })
      .trim()
      .min(1, 'Current password is required'),
    newPassword: z
      .string({
        required_error: 'New password is required',
        invalid_type_error: 'New password is required'
      })
      .trim()
      .min(1, 'New password is required')
      .min(8, 'Password must be at least 8 characters')
  })
);
