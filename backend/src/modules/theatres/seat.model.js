import mongoose from 'mongoose';

const seatSchema = new mongoose.Schema(
  {
    seatId: {
      type: Number,
      required: true,
      unique: true
    },
    sectionId: {
      type: Number,
      required: true,
      index: true
    },
    auditoriumId: {
      type: Number,
      required: true,
      index: true
    },
    rowName: {
      type: String,
      required: true,
      trim: true
    },
    seatPosition: {
      type: Number,
      required: true,
      min: 1
    },
    seatStatus: {
      type: String,
      enum: ['ACTIVE', 'INACTIVE', 'DELETED'],
      required: true,
      default: 'ACTIVE'
    },
    gridRow: {
      type: Number,
      required: true,
      min: 0
    },
    gridCol: {
      type: Number,
      required: true,
      min: 0
    }
  },
  {
    timestamps: true,
    versionKey: false
  }
);

seatSchema.index(
  { auditoriumId: 1, gridRow: 1, gridCol: 1 },
  { unique: true, partialFilterExpression: { seatStatus: { $ne: 'DELETED' } } }
);
seatSchema.index(
  { sectionId: 1, rowName: 1, seatPosition: 1 },
  { unique: true, partialFilterExpression: { seatStatus: { $ne: 'DELETED' } } }
);

export const Seat = mongoose.models.Seat || mongoose.model('Seat', seatSchema);
