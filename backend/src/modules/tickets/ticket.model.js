import mongoose from 'mongoose';

const ticketSchema = new mongoose.Schema(
  {
    ticketId: {
      type: Number,
      required: true,
      unique: true
    },
    ticketNumber: {
      type: String,
      required: true,
      unique: true,
      maxlength: 36
    },
    bookingId: {
      type: Number,
      required: true,
      unique: true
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
    status: {
      type: String,
      enum: ['ACTIVE', 'CANCELLED'],
      required: true,
      default: 'ACTIVE'
    },
    issuedAt: {
      type: Date,
      required: true,
      default: () => new Date()
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: true },
    collection: 'tickets'
  }
);

export const Ticket = mongoose.models.Ticket || mongoose.model('Ticket', ticketSchema);
