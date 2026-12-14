import bcrypt from 'bcryptjs';
import { InvalidCredentialsError, NotFoundError, UnauthorizedError } from '../../common/errors/appError.js';
import { User } from '../users/user.model.js';
import { signAccessToken } from './jwt.service.js';

const BCRYPT_ROUNDS = 10;

export async function login({ email, password }, jwtConfig) {
  const normalizedEmail = email.trim().toLowerCase();
  const user = await User.findOne({
    userEmail: normalizedEmail,
    userAccountStatus: 'ACTIVE'
  }).lean();

  if (!user) {
    throw new InvalidCredentialsError();
  }

  const passwordMatches = await bcrypt.compare(password, user.passwordHash);
  if (!passwordMatches) {
    throw new InvalidCredentialsError();
  }

  const accessToken = signAccessToken(user, jwtConfig);
  return {
    accessToken,
    tokenType: 'Bearer',
    expiresIn: jwtConfig.expirationSeconds
  };
}

export async function changePassword(userId, { currentPassword, newPassword }) {
  if (userId === null || userId === undefined) {
    throw new InvalidCredentialsError('Authentication required');
  }

  const user = await User.findOne({ userId });
  if (!user) {
    throw new NotFoundError(`User not found with id: ${userId}`);
  }

  if (user.userAccountStatus !== 'ACTIVE') {
    throw new UnauthorizedError();
  }

  const matches = await bcrypt.compare(currentPassword, user.passwordHash);
  if (!matches) {
    throw new InvalidCredentialsError('Current password is incorrect');
  }

  const newHash = await bcrypt.hash(newPassword, BCRYPT_ROUNDS);
  await User.updateOne(
    { userId },
    {
      $set: { passwordHash: newHash },
      $inc: { authVersion: 1 }
    }
  );

  return { message: 'Password changed successfully' };
}
