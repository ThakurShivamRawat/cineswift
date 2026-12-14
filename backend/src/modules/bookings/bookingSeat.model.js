import mongoose from 'mongoose';

const bookingSeatSchema = new mongoose.Schema(
  {
    bookingSeatId: {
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
    showId: {
      type: Number,
      required: true,
      index: true
    },
    seatId: {
      type: Number,
      required: true
    },
    sectionId: {
      type: Number,
      required: true
    },
    showInventoryId: {
      type: Number,
      default: null
    },
    price: {
      type: Number,
      required: true,
      min: 0.01
    },
    seatStatus: {
      type: String,
      enum: ['BOOKED', 'CANCELLED'],
      required: true,
      default: 'BOOKED'
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: false },
    collection: 'booking_seats',
    versionKey: false
  }
);

bookingSeatSchema.index(
  { showId: 1, seatId: 1 },
  { unique: true, partialFilterExpression: { seatStatus: 'BOOKED' } }
);

export const BookingSeat =
  mongoose.models.BookingSeat || mongoose.model('BookingSeat', bookingSeatSchema);
