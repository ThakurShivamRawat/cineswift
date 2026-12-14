import mongoose from 'mongoose';

const sectionSchema = new mongoose.Schema(
  {
    sectionId: {
      type: Number,
      required: true,
      unique: true
    },
    auditoriumId: {
      type: Number,
      required: true,
      index: true
    },
    sectionName: {
      type: String,
      required: true,
      trim: true,
      uppercase: true
    },
    sectionStatus: {
      type: String,
      enum: ['ACTIVE', 'INACTIVE', 'DELETED'],
      required: true,
      default: 'ACTIVE'
    }
  },
  {
    timestamps: true,
    versionKey: false
  }
);

sectionSchema.index({ auditoriumId: 1, sectionName: 1 }, { unique: true });

export const Section =
  mongoose.models.Section || mongoose.model('Section', sectionSchema);
