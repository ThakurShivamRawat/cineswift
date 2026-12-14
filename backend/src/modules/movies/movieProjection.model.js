import mongoose from 'mongoose';

const movieProjectionSchema = new mongoose.Schema(
  {
    movieId: {
      type: Number,
      required: true,
      index: true
    },
    projectionId: {
      type: Number,
      required: true,
      index: true
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: false },
    collection: 'movie_projection'
  }
);

movieProjectionSchema.index({ movieId: 1, projectionId: 1 }, { unique: true });

export const MovieProjection =
  mongoose.models.MovieProjection || mongoose.model('MovieProjection', movieProjectionSchema);
