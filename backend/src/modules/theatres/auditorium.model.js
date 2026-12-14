import mongoose from 'mongoose';

const auditoriumSchema = new mongoose.Schema(
  {
    auditoriumId: {
      type: Number,
      required: true,
      unique: true
    },
    theatreId: {
      type: Number,
      required: true,
      index: true
    },
    auditoriumName: {
      type: String,
      required: true,
      trim: true
    },
    auditoriumStatus: {
      type: String,
      enum: ['ACTIVE', 'INACTIVE', 'DELETED'],
      required: true,
      default: 'ACTIVE'
    },
    rows: {
      type: Number,
      required: true,
      min: 1
    },
    columns: {
      type: Number,
      required: true,
      min: 1
    }
  },
  {
    timestamps: true,
    versionKey: false
  }
);

auditoriumSchema.index({ theatreId: 1, auditoriumName: 1 }, { unique: true });

export const Auditorium =
  mongoose.models.Auditorium || mongoose.model('Auditorium', auditoriumSchema);
