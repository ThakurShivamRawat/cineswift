import mongoose from 'mongoose';

const movieReleaseSchema = new mongoose.Schema(
  {
    movieId: {
      type: Number,
      required: true,
      index: true
    },
    movieReleaseId: {
      type: Number,
      required: true
    },
    languageId: {
      type: Number,
      required: true,
      index: true
    },
    certificateId: {
      type: Number,
      required: true,
      index: true
    },
    releaseStatus: {
      type: String,
      enum: ['ACTIVE', 'INACTIVE'],
      required: true,
      default: 'ACTIVE'
    },
    movieDuration: {
      type: Number,
      required: true,
      min: 1
    },
    releaseDate: {
      type: String,
      required: true
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: true },
    collection: 'movie_releases'
  }
);

movieReleaseSchema.index({ movieId: 1, movieReleaseId: 1 }, { unique: true });
movieReleaseSchema.index({ movieId: 1, releaseStatus: 1, movieReleaseId: 1 });

export const MovieRelease =
  mongoose.models.MovieRelease || mongoose.model('MovieRelease', movieReleaseSchema);
