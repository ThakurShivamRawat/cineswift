import mongoose from 'mongoose';

const showInventorySchema = new mongoose.Schema(
  {
    showInventoryId: {
      type: Number,
      required: true,
      unique: true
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
    status: {
      type: String,
      enum: ['AVAILABLE', 'HELD', 'BOOKED', 'INACTIVE'],
      required: true,
      default: 'AVAILABLE'
    },
    holdId: {
      type: String,
      default: null
    },
    heldByUserId: {
      type: Number,
      default: null
    },
    holdExpiresAt: {
      type: Date,
      default: null
    }
  },
  {
    timestamps: true,
    collection: 'show_inventory',
    optimisticConcurrency: true
  }
);

showInventorySchema.index({ showId: 1, seatId: 1 }, { unique: true });

export const ShowInventory =
  mongoose.models.ShowInventory || mongoose.model('ShowInventory', showInventorySchema);
