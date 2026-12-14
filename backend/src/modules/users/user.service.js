import bcrypt from 'bcryptjs';
import { ConflictError, DuplicateEmailError, NotFoundError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { deactivateAllTheatresForHost } from '../theatres/theatre.service.js';
import { User, toUserResponse } from './user.model.js';

const BCRYPT_ROUNDS = 10;

async function registerWithRole(payload, role) {
  const normalizedEmail = payload.email.trim().toLowerCase();

  const existingActive = await User.exists({
    userEmail: normalizedEmail,
    userAccountStatus: 'ACTIVE'
  });
  if (existingActive) {
    throw new DuplicateEmailError('An account with this email already exists');
  }

  const passwordHash = await bcrypt.hash(payload.password, BCRYPT_ROUNDS);
  const userId = await getNextSequence('users');

  try {
    const created = await User.create({
      userId,
      userFullName: payload.fullName,
      userDob: payload.dob,
      userEmail: normalizedEmail,
      passwordHash,
      userPhoneNumber: payload.phoneNumber ?? null,
      userRole: role,
      userAccountStatus: 'ACTIVE',
      authVersion: 0
    });
    return toUserResponse(created);
  } catch (err) {
    if (err?.code === 11000) {
      throw new DuplicateEmailError('An account with this email already exists');
    }
    throw err;
  }
}

export async function registerCustomer(payload) {
  return registerWithRole(payload, 'CUSTOMER');
}

export async function registerHost(payload) {
  return registerWithRole(payload, 'HOST');
}

export async function getCurrentUserProfile(userId) {
  const user = await User.findOne({ userId }).lean();
  if (!user) {
    throw new NotFoundError(`User not found with id: ${userId}`);
  }
  if (user.userAccountStatus !== 'ACTIVE') {
    throw new ConflictError('Account is not active');
  }
  return toUserResponse(user);
}

export async function updateCurrentUserProfile(userId, payload) {
  const user = await User.findOne({ userId });
  if (!user) {
    throw new NotFoundError(`User not found with id: ${userId}`);
  }
  if (user.userAccountStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot update profile: account is ${user.userAccountStatus}`);
  }

  if (payload.fullName !== undefined && payload.fullName.trim().length > 0) {
    user.userFullName = payload.fullName.trim();
  }
  if (payload.dob !== undefined) {
    user.userDob = payload.dob;
  }
  if (payload.phoneNumber !== undefined && payload.phoneNumber.trim().length > 0) {
    user.userPhoneNumber = payload.phoneNumber.trim();
  }

  const saved = await user.save();
  return toUserResponse(saved);
}

export async function addPhoneNumber(userId, { phoneNumber }) {
  const updated = await User.findOneAndUpdate(
    {
      userId,
      userAccountStatus: 'ACTIVE',
      $or: [{ userPhoneNumber: null }, { userPhoneNumber: '' }]
    },
    { $set: { userPhoneNumber: phoneNumber } },
    { new: true }
  ).lean();

  if (updated) {
    return toUserResponse(updated);
  }

  const user = await User.findOne({ userId }).lean();
  if (!user) {
    throw new NotFoundError(`User not found with id: ${userId}`);
  }
  if (user.userAccountStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot add phone number: account is ${user.userAccountStatus}`);
  }
  if (user.userPhoneNumber && user.userPhoneNumber.trim().length > 0) {
    throw new ConflictError('Phone number has already been recorded and cannot be modified');
  }
  throw new ConflictError('Failed to update phone number');
}

export async function selfDisableAccount(userId) {
  const user = await User.findOne({ userId });
  if (!user) {
    throw new NotFoundError(`User not found with id: ${userId}`);
  }
  if (user.userRole === 'ADMIN') {
    throw new ConflictError('Cannot disable an administrator account through self-service');
  }
  if (user.userAccountStatus === 'DISABLED') {
    return toUserResponse(user);
  }

  const updated = await User.findOneAndUpdate(
    { userId, userAccountStatus: { $ne: 'DISABLED' } },
    {
      $set: { userAccountStatus: 'DISABLED' },
      $inc: { authVersion: 1 }
    },
    { new: true }
  ).lean();

  if (!updated) {
    const reloaded = await User.findOne({ userId }).lean();
    return toUserResponse(reloaded);
  }

  if (updated.userRole === 'HOST') {
    await deactivateAllTheatresForHost(userId);
  }
  return toUserResponse(updated);
}

function escapeRegex(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

export async function listAllUsers() {
  const users = await User.find({}).sort({ userId: 1 }).lean();
  return users.map(toUserResponse);
}

export async function searchUsersPaged({
  search,
  role,
  status,
  page = 0,
  size = 20,
  sortBy = 'userId',
  sortDir = 'asc'
}) {
  const filter = {};
  if (role) {
    filter.userRole = role;
  }
  if (status) {
    filter.userAccountStatus = status;
  }
  if (search && search.trim().length > 0) {
    const regex = new RegExp(escapeRegex(search.trim()), 'i');
    filter.$or = [{ userFullName: regex }, { userEmail: regex }];
  }

  let sortField = 'userId';
  switch ((sortBy || '').trim().toLowerCase()) {
    case 'fullname':
    case 'userfullname':
      sortField = 'userFullName';
      break;
    case 'email':
    case 'useremail':
      sortField = 'userEmail';
      break;
    case 'createdat':
      sortField = 'createdAt';
      break;
    default:
      sortField = 'userId';
      break;
  }

  const dir = sortDir && sortDir.trim().toLowerCase() === 'desc' ? -1 : 1;
  const sortSpec = sortField === 'userId' ? { userId: dir } : { [sortField]: dir, userId: 1 };

  const [docs, totalElements] = await Promise.all([
    User.find(filter)
      .sort(sortSpec)
      .skip(page * size)
      .limit(size)
      .lean(),
    User.countDocuments(filter)
  ]);

  return {
    content: docs.map(toUserResponse),
    page,
    size,
    totalElements,
    totalPages: totalElements === 0 ? 0 : Math.ceil(totalElements / size)
  };
}

export async function getUserById(userId) {
  const user = await User.findOne({ userId }).lean();
  if (!user) {
    throw new NotFoundError(`User not found with id: ${userId}`);
  }
  return toUserResponse(user);
}

export async function adminSuspendUser(targetUserId, authenticatedAdminId) {
  const target = await User.findOne({ userId: targetUserId }).lean();
  if (!target) {
    throw new NotFoundError(`User not found with id: ${targetUserId}`);
  }
  if (target.userRole === 'ADMIN') {
    throw new ConflictError('Cannot suspend an administrator account');
  }
  if (target.userAccountStatus === 'SUSPENDED') {
    return toUserResponse(target);
  }

  const updated = await User.findOneAndUpdate(
    { userId: targetUserId, userAccountStatus: { $ne: 'SUSPENDED' } },
    {
      $set: { userAccountStatus: 'SUSPENDED' },
      $inc: { authVersion: 1 }
    },
    { new: true }
  ).lean();

  if (!updated) {
    const reloaded = await User.findOne({ userId: targetUserId }).lean();
    return toUserResponse(reloaded);
  }

  if (updated.userRole === 'HOST') {
    await deactivateAllTheatresForHost(targetUserId);
  }
  return toUserResponse(updated);
}

export async function adminReactivateUser(targetUserId, authenticatedAdminId) {
  const target = await User.findOne({ userId: targetUserId }).lean();
  if (!target) {
    throw new NotFoundError(`User not found with id: ${targetUserId}`);
  }
  if (target.userRole === 'ADMIN') {
    throw new ConflictError('Cannot reactivate an administrator account via this endpoint');
  }
  if (target.userAccountStatus === 'ACTIVE') {
    return toUserResponse(target);
  }

  const emailInUse = await User.exists({
    userEmail: target.userEmail,
    userAccountStatus: 'ACTIVE',
    userId: { $ne: targetUserId }
  });
  if (emailInUse) {
    throw new ConflictError(
      `Cannot reactivate account: email ${target.userEmail} is currently in use by another active account`
    );
  }

  try {
    const updated = await User.findOneAndUpdate(
      { userId: targetUserId, userAccountStatus: { $ne: 'ACTIVE' } },
      {
        $set: { userAccountStatus: 'ACTIVE' },
        $inc: { authVersion: 1 }
      },
      { new: true }
    ).lean();

    if (!updated) {
      const reloaded = await User.findOne({ userId: targetUserId }).lean();
      return toUserResponse(reloaded);
    }

    return toUserResponse(updated);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError('Cannot reactivate account: email is currently in use by another active account');
    }
    throw err;
  }
}

export async function adminResetPassword(targetUserId, { newPassword }, authenticatedAdminId) {
  const target = await User.findOne({ userId: targetUserId }).lean();
  if (!target) {
    throw new NotFoundError(`User not found with id: ${targetUserId}`);
  }
  if (target.userRole === 'ADMIN' && targetUserId !== authenticatedAdminId) {
    throw new ConflictError('Cannot reset password for another administrator');
  }

  const passwordHash = await bcrypt.hash(newPassword, BCRYPT_ROUNDS);
  const updated = await User.findOneAndUpdate(
    { userId: targetUserId },
    {
      $set: { passwordHash },
      $inc: { authVersion: 1 }
    },
    { new: true }
  ).lean();

  return toUserResponse(updated);
}

export async function adminUpdateUser(targetUserId, payload) {
  const target = await User.findOne({ userId: targetUserId });
  if (!target) {
    throw new NotFoundError(`User not found with id: ${targetUserId}`);
  }
  if (target.userRole === 'ADMIN') {
    throw new ConflictError('Cannot modify an administrator account');
  }

  const normalizedEmail = payload.email.trim().toLowerCase();
  if (normalizedEmail !== target.userEmail && target.userAccountStatus === 'ACTIVE') {
    const emailTaken = await User.exists({
      userEmail: normalizedEmail,
      userAccountStatus: 'ACTIVE',
      userId: { $ne: targetUserId }
    });
    if (emailTaken) {
      throw new DuplicateEmailError('An active account with this email already exists');
    }
  }

  target.userFullName = payload.fullName;
  target.userDob = payload.dob;
  target.userEmail = normalizedEmail;
  target.userPhoneNumber = payload.phoneNumber ?? null;

  try {
    const saved = await target.save();
    return toUserResponse(saved);
  } catch (err) {
    if (err?.code === 11000) {
      throw new DuplicateEmailError('An active account with this email already exists');
    }
    throw err;
  }
}

export async function adminDeleteUser(targetUserId) {
  const target = await User.findOne({ userId: targetUserId }).lean();
  if (!target) {
    throw new NotFoundError(`User not found with id: ${targetUserId}`);
  }
  if (target.userRole === 'ADMIN') {
    throw new ConflictError('Cannot delete or disable an administrator account');
  }
  if (target.userAccountStatus === 'DISABLED') {
    return toUserResponse(target);
  }

  const updated = await User.findOneAndUpdate(
    { userId: targetUserId, userAccountStatus: { $ne: 'DISABLED' } },
    {
      $set: { userAccountStatus: 'DISABLED' },
      $inc: { authVersion: 1 }
    },
    { new: true }
  ).lean();

  if (!updated) {
    const reloaded = await User.findOne({ userId: targetUserId }).lean();
    return toUserResponse(reloaded);
  }

  if (updated.userRole === 'HOST') {
    await deactivateAllTheatresForHost(targetUserId);
  }
  return toUserResponse(updated);
}
