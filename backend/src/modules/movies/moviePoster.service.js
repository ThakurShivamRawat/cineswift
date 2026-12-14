import crypto from 'node:crypto';
import { NotFoundError, ServiceUnavailableError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Movie } from './movie.model.js';
import { MoviePoster } from './moviePoster.model.js';
import { validateUploadedPosterImage } from './moviePoster.validation.js';

function toAdminPosterResponse(doc) {
  const storageProvider =
    doc.cloudinaryPublicId && doc.cloudinaryPublicId.trim().length > 0 ? 'CLOUDINARY' : 'EXTERNAL';

  return {
    posterId: doc.posterId,
    posterUrl: doc.posterUrl,
    format: doc.format ?? null,
    width: doc.width ?? null,
    height: doc.height ?? null,
    bytes: doc.bytes ?? null,
    storageProvider,
    createdAt: doc.createdAt.toISOString()
  };
}

export async function syncMoviePosterUrlsOnAdd(movieId, addedUrl) {
  await Movie.updateOne({ movieId }, { $push: { posterUrls: addedUrl } });
}

export async function syncMoviePosterUrlsOnReplace(movieId, oldUrl, newUrl) {
  const movie = await Movie.findOne({ movieId });
  if (!movie) return;
  const idx = (movie.posterUrls || []).indexOf(oldUrl);
  if (idx >= 0) {
    movie.posterUrls[idx] = newUrl;
  } else {
    movie.posterUrls.push(newUrl);
  }
  await movie.save();
}

export async function syncMoviePosterUrlsOnDelete(movieId, removedUrl) {
  await Movie.updateOne({ movieId }, { $pull: { posterUrls: removedUrl } });
}

async function ensureMovieExists(movieId) {
  const exists = await Movie.exists({ movieId });
  if (!exists) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }
}

export async function uploadMoviePoster(movieId, file, cloudinaryClient) {
  await ensureMovieExists(movieId);

  if (!cloudinaryClient || !cloudinaryClient.isEnabled()) {
    throw new ServiceUnavailableError('Cloudinary poster storage integration is disabled');
  }

  const metadata = validateUploadedPosterImage(file);
  const publicId = `movies/${movieId}/posters/${crypto.randomUUID()}`;
  const uploadResult = await cloudinaryClient.uploadImage(file.buffer, null, publicId);

  try {
    const posterId = await getNextSequence('movie_posters');
    const created = await MoviePoster.create({
      posterId,
      movieId,
      posterUrl: uploadResult.deliveryUrl,
      cloudinaryPublicId: uploadResult.publicId,
      cloudinaryAssetId: uploadResult.assetId ?? null,
      format: metadata.format,
      width: metadata.width,
      height: metadata.height,
      bytes: metadata.bytes
    });
    await syncMoviePosterUrlsOnAdd(movieId, uploadResult.deliveryUrl);
    return toAdminPosterResponse(created);
  } catch (err) {
    try {
      await cloudinaryClient.deleteImage(uploadResult.publicId);
    } catch {
      // Best-effort compensating cleanup when DB persistence fails
    }
    throw err;
  }
}

export async function replaceMoviePoster(movieId, posterId, file, cloudinaryClient) {
  await ensureMovieExists(movieId);

  const existing = await MoviePoster.findOne({ movieId, posterId });
  if (!existing) {
    throw new NotFoundError(`Poster ${posterId} not found on movie ${movieId}`);
  }

  if (!cloudinaryClient || !cloudinaryClient.isEnabled()) {
    throw new ServiceUnavailableError('Cloudinary poster storage integration is disabled');
  }

  const metadata = validateUploadedPosterImage(file);
  const newPublicId = `movies/${movieId}/posters/${crypto.randomUUID()}`;
  const uploadResult = await cloudinaryClient.uploadImage(file.buffer, null, newPublicId);
  const oldPublicId = existing.cloudinaryPublicId;
  const oldPosterUrl = existing.posterUrl;

  try {
    existing.posterUrl = uploadResult.deliveryUrl;
    existing.cloudinaryPublicId = uploadResult.publicId;
    existing.cloudinaryAssetId = uploadResult.assetId ?? null;
    existing.format = metadata.format;
    existing.width = metadata.width;
    existing.height = metadata.height;
    existing.bytes = metadata.bytes;

    const saved = await existing.save();
    await syncMoviePosterUrlsOnReplace(movieId, oldPosterUrl, uploadResult.deliveryUrl);

    if (oldPublicId && oldPublicId.trim().length > 0) {
      try {
        await cloudinaryClient.deleteImage(oldPublicId);
      } catch {
        // Best-effort post-commit removal of superseded asset
      }
    }

    return toAdminPosterResponse(saved);
  } catch (err) {
    try {
      await cloudinaryClient.deleteImage(uploadResult.publicId);
    } catch {
      // Compensating cleanup for newly uploaded asset
    }
    throw err;
  }
}

export async function deleteMoviePoster(movieId, posterId, cloudinaryClient) {
  await ensureMovieExists(movieId);

  const existing = await MoviePoster.findOne({ movieId, posterId }).lean();
  if (!existing) {
    throw new NotFoundError(`Poster ${posterId} not found on movie ${movieId}`);
  }

  const isCloudinaryManaged =
    existing.cloudinaryPublicId && existing.cloudinaryPublicId.trim().length > 0;
  if (isCloudinaryManaged && (!cloudinaryClient || !cloudinaryClient.isEnabled())) {
    throw new ServiceUnavailableError('Cloudinary poster storage integration is disabled');
  }

  await MoviePoster.deleteOne({ movieId, posterId });
  await syncMoviePosterUrlsOnDelete(movieId, existing.posterUrl);

  if (isCloudinaryManaged) {
    try {
      await cloudinaryClient.deleteImage(existing.cloudinaryPublicId);
    } catch {
      // Best-effort cleanup after DB deletion
    }
  }
}

export async function getMoviePosters(movieId) {
  await ensureMovieExists(movieId);

  const posters = await MoviePoster.find({ movieId }).sort({ posterId: 1 }).lean();
  return posters.map(toAdminPosterResponse);
}
