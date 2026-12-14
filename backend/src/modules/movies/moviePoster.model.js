import mongoose from 'mongoose';

const moviePosterSchema = new mongoose.Schema(
  {
    posterId: {
      type: Number,
      required: true,
      unique: true
    },
    movieId: {
      type: Number,
      required: true,
      index: true
    },
    posterUrl: {
      type: String,
      required: true
    },
    cloudinaryPublicId: {
      type: String,
      default: null
    },
    cloudinaryAssetId: {
      type: String,
      default: null
    },
    format: {
      type: String,
      default: null
    },
    width: {
      type: Number,
      default: null
    },
    height: {
      type: Number,
      default: null
    },
    bytes: {
      type: Number,
      default: null
    }
  },
  {
    timestamps: { createdAt: true, updatedAt: false },
    collection: 'movie_posters'
  }
);

moviePosterSchema.index({ movieId: 1, posterId: 1 });

export const MoviePoster =
  mongoose.models.MoviePoster || mongoose.model('MoviePoster', moviePosterSchema);
