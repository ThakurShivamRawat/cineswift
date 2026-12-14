import mongoose from 'mongoose';

const theatreSchema = new mongoose.Schema(
  {
    theatreId: {
      type: Number,
      required: true,
      unique: true
    },
    ownerUserId: {
      type: Number,
      required: true,
      index: true
    },
    theatreName: {
      type: String,
      required: true,
      trim: true
    },
    theatreLatitude: {
      type: Number,
      required: true,
      min: -90,
      max: 90
    },
    theatreLongitude: {
      type: Number,
      required: true,
      min: -180,
      max: 180
    },
    theatreStatus: {
      type: String,
      enum: ['ACTIVE', 'INACTIVE', 'DELETED'],
      required: true,
      default: 'ACTIVE'
    },
    state: {
      type: String,
      required: true,
      trim: true
    },
    addressLine: {
      type: String,
      required: true,
      trim: true
    },
    locality: {
      type: String,
      required: true,
      trim: true
    },
    pincode: {
      type: String,
      required: true,
      trim: true
    },
    city: {
      type: String,
      required: true,
      trim: true
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: true },
    collection: 'theatres'
  }
);

theatreSchema.index({ theatreStatus: 1, theatreName: 1, theatreId: 1 });
theatreSchema.index({ ownerUserId: 1, theatreStatus: 1, theatreId: 1 });

export const Theatre = mongoose.models.Theatre || mongoose.model('Theatre', theatreSchema);
