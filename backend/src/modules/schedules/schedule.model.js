import mongoose from 'mongoose';

const scheduleMovieReleaseSchema = new mongoose.Schema(
  {
    movieId: {
      type: Number,
      required: true
    },
    movieReleaseId: {
      type: Number,
      required: true
    }
  },
  { _id: false }
);

const scheduleSchema = new mongoose.Schema(
  {
    scheduleId: {
      type: Number,
      required: true,
      unique: true
    },
    theatreId: {
      type: Number,
      required: true,
      index: true
    },
    fromDate: {
      type: String,
      required: true
    },
    toDate: {
      type: String,
      required: true
    },
    bookingStartDate: {
      type: String,
      required: true
    },
    scheduleStatus: {
      type: String,
      enum: ['DRAFT', 'ACTIVE', 'INACTIVE', 'EXPIRED'],
      required: true,
      default: 'DRAFT'
    },
    movieReleases: {
      type: [scheduleMovieReleaseSchema],
      default: []
    }
  },
  {
    timestamps: true,
    collection: 'schedules',
    versionKey: false
  }
);

scheduleSchema.index({ theatreId: 1, fromDate: 1, toDate: 1 }, { unique: true });

export const Schedule =
  mongoose.models.Schedule || mongoose.model('Schedule', scheduleSchema);
