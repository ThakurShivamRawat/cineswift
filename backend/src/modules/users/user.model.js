import mongoose from 'mongoose';

const userSchema = new mongoose.Schema(
  {
    userId: { type: Number, required: true, unique: true },
    userFullName: { type: String, required: true, trim: true },
    userDob: { type: String, required: true },
    userEmail: { type: String, required: true, trim: true, lowercase: true },
    passwordHash: { type: String, required: true },
    userPhoneNumber: { type: String, default: null },
    userRole: {
      type: String,
      required: true,
      enum: ['CUSTOMER', 'HOST', 'ADMIN']
    },
    userAccountStatus: {
      type: String,
      required: true,
      enum: ['ACTIVE', 'DISABLED', 'SUSPENDED'],
      default: 'ACTIVE'
    },
    authVersion: { type: Number, required: true, default: 0 }
  },
  {
    timestamps: true,
    versionKey: false,
    collection: 'users'
  }
);

userSchema.index(
  { userEmail: 1 },
  {
    unique: true,
    partialFilterExpression: { userAccountStatus: 'ACTIVE' }
  }
);

export const User = mongoose.models.User || mongoose.model('User', userSchema);

export function toUserResponse(user) {
  return {
    userId: user.userId,
    fullName: user.userFullName,
    dob: user.userDob,
    email: user.userEmail,
    phoneNumber: user.userPhoneNumber ?? null,
    role: user.userRole,
    accountStatus: user.userAccountStatus,
    createdAt: user.createdAt instanceof Date ? user.createdAt.toISOString() : user.createdAt,
    updatedAt: user.updatedAt instanceof Date ? user.updatedAt.toISOString() : user.updatedAt
  };
}
