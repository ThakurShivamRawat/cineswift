import mongoose from 'mongoose';

const bookingSchema = new mongoose.Schema(
  {
    bookingId: {
      type: Number,
      required: true,
      unique: true,
      index: true
    },
    bookingReference: {
      type: String,
      required: true,
      unique: true,
      maxlength: 32
    },
    holdId: {
      type: String,
      required: true,
      unique: true,
      maxlength: 36
    },
    userId: {
      type: Number,
      required: true,
      index: true
    },
    showId: {
      type: Number,
      required: true,
      index: true
    },
    bookingStatus: {
      type: String,
      enum: ['PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED'],
      required: true,
      default: 'PENDING_PAYMENT'
    },
    cancellationReason: {
      type: String,
      default: null,
      maxlength: 100
    },
    totalAmount: {
      type: Number,
      required: true,
      min: 0.01
    },
    bookingTime: {
      type: Date,
      required: true,
      default: () => new Date()
    },
    paymentDeadline: {
      type: Date,
      default: null
    }
  },
  {
    timestamps: true,
    collection: 'bookings',
    versionKey: false
  }
);

bookingSchema.index({ bookingStatus: 1, paymentDeadline: 1 });
bookingSchema.index({ userId: 1, bookingTime: -1, bookingId: -1 });

export const Booking = mongoose.models.Booking || mongoose.model('Booking', bookingSchema);
