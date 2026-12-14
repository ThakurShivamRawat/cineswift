import mongoose from 'mongoose';

const reservationSettingsSchema = new mongoose.Schema(
  {
    settingsId: {
      type: Number,
      required: true,
      unique: true,
      default: 1,
      min: 1,
      max: 1
    },
    holdDurationSeconds: {
      type: Number,
      required: true,
      min: 1
    },
    paymentDeadlineSeconds: {
      type: Number,
      required: true,
      min: 1
    },
    updatedAt: {
      type: Date,
      default: () => new Date()
    },
    updatedByUserId: {
      type: Number,
      default: null
    }
  },
  {
    collection: 'reservation_settings'
  }
);

export const ReservationSettings =
  mongoose.models.ReservationSettings ||
  mongoose.model('ReservationSettings', reservationSettingsSchema);
