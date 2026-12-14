import mongoose from 'mongoose';

const paymentSchema = new mongoose.Schema(
  {
    paymentId: {
      type: Number,
      required: true,
      unique: true,
      index: true
    },
    bookingId: {
      type: Number,
      required: true,
      index: true
    },
    userId: {
      type: Number,
      required: true,
      index: true
    },
    amount: {
      type: Number,
      required: true,
      min: 0.01
    },
    currency: {
      type: String,
      required: true,
      default: 'INR',
      maxlength: 3
    },
    idempotencyKey: {
      type: String,
      required: true,
      maxlength: 64
    },
    status: {
      type: String,
      enum: ['INITIATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED'],
      required: true,
      default: 'PENDING'
    },
    refundStatus: {
      type: String,
      enum: ['NONE', 'REQUIRED', 'COMPLETED', 'FAILED'],
      required: true,
      default: 'NONE'
    },
    appliedToBooking: {
      type: Boolean,
      required: true,
      default: false
    },
    gatewayReference: {
      type: String,
      default: null,
      maxlength: 64
    },
    failureReason: {
      type: String,
      default: null,
      maxlength: 255
    },
    automaticRefundAttempts: {
      type: Number,
      required: true,
      default: 0
    },
    manualRefundAttempts: {
      type: Number,
      required: true,
      default: 0
    },
    lastRefundAttemptAt: {
      type: Date,
      default: null
    },
    lastRefundFailureReason: {
      type: String,
      default: null,
      maxlength: 255
    },
    lastAdminRefundUserId: {
      type: Number,
      default: null
    }
  },
  {
    timestamps: true,
    collection: 'payments',
    versionKey: '__v',
    optimisticConcurrency: true
  }
);

paymentSchema.index({ userId: 1, idempotencyKey: 1 }, { unique: true });
paymentSchema.index({ bookingId: 1, paymentId: 1 });
paymentSchema.index({ refundStatus: 1, automaticRefundAttempts: 1 });

export const Payment = mongoose.models.Payment || mongoose.model('Payment', paymentSchema);
