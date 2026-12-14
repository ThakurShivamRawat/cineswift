import mongoose from 'mongoose';

const movieSchema = new mongoose.Schema(
  {
    movieId: {
      type: Number,
      required: true,
      unique: true
    },
    movieTitle: {
      type: String,
      required: true,
      trim: true
    },
    movieDescription: {
      type: String,
      default: null
    },
    movieStatus: {
      type: String,
      enum: ['ACTIVE', 'INACTIVE'],
      required: true,
      default: 'ACTIVE'
    },
    posterUrls: {
      type: [String],
      default: []
    },
    trailerUrls: {
      type: [String],
      default: []
    },
    genreIds: {
      type: [Number],
      default: [],
      index: true
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: true },
    collection: 'movies'
  }
);

movieSchema.index({ movieStatus: 1, movieTitle: 1, movieId: 1 });

export const Movie = mongoose.models.Movie || mongoose.model('Movie', movieSchema);
