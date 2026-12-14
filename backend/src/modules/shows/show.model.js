import mongoose from 'mongoose';

const showSchema = new mongoose.Schema(
  {
    showId: {
      type: Number,
      required: true,
      unique: true
    },
    scheduleId: {
      type: Number,
      required: true,
      index: true
    },
    movieId: {
      type: Number,
      required: true,
      index: true
    },
    movieReleaseId: {
      type: Number,
      required: true
    },
    auditoriumId: {
      type: Number,
      required: true,
      index: true
    },
    projectionId: {
      type: Number,
      required: true,
      index: true
    },
    showDate: {
      type: String,
      required: true
    },
    showStartTime: {
      type: String,
      required: true
    },
    showStatus: {
      type: String,
      enum: ['SCHEDULED', 'CANCELLED', 'COMPLETED'],
      required: true,
      default: 'SCHEDULED'
    },
    cancellationReason: {
      type: String,
      default: null,
      maxlength: 500
    }
  },
  {
    timestamps: true,
    collection: 'shows',
    versionKey: false
  }
);

showSchema.index({ auditoriumId: 1, showDate: 1, showStatus: 1 });
showSchema.index({ scheduleId: 1, movieId: 1, movieReleaseId: 1 });

export const Show = mongoose.models.Show || mongoose.model('Show', showSchema);
