import { ConflictError, NotFoundError } from '../../common/errors/appError.js';
import { Projection } from '../metadata/metadata.model.js';
import { Movie } from './movie.model.js';
import { MovieProjection } from './movieProjection.model.js';

function toProjectionDto(doc) {
  return {
    projectionId: doc.projectionId,
    projectionName: doc.projectionName,
    projectionStatus: doc.projectionStatus,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

export async function addProjectionToMovie(movieId, { projectionId }) {
  const [movieExists, projection] = await Promise.all([
    Movie.exists({ movieId }),
    Projection.findOne({ projectionId }).lean()
  ]);

  if (!movieExists) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }
  if (!projection) {
    throw new NotFoundError(`Projection not found with id: ${projectionId}`);
  }
  if (projection.projectionStatus === 'INACTIVE') {
    throw new ConflictError(`Cannot associate inactive projection format: ${projection.projectionName}`);
  }

  const alreadyLinked = await MovieProjection.exists({ movieId, projectionId });
  if (alreadyLinked) {
    throw new ConflictError(`Movie with id ${movieId} is already associated with projection id ${projectionId}`);
  }

  try {
    await MovieProjection.create({ movieId, projectionId });
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Movie with id ${movieId} is already associated with projection id ${projectionId}`
      );
    }
    throw err;
  }

  return toProjectionDto(projection);
}

export async function getProjectionsForMovie(movieId, { isAdmin = false } = {}) {
  const movieExists = await Movie.exists({ movieId });
  if (!movieExists) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }

  const links = await MovieProjection.find({ movieId }).lean();
  if (links.length === 0) {
    return [];
  }

  const projectionIds = links.map((link) => link.projectionId);
  const filter = { projectionId: { $in: projectionIds } };
  if (!isAdmin) {
    filter.projectionStatus = 'ACTIVE';
  }

  const projections = await Projection.find(filter)
    .sort({ projectionName: 1, projectionId: 1 })
    .lean();

  return projections.map(toProjectionDto);
}

export async function removeProjectionFromMovie(movieId, projectionId) {
  const [movieExists, projectionExists] = await Promise.all([
    Movie.exists({ movieId }),
    Projection.exists({ projectionId })
  ]);

  if (!movieExists) {
    throw new NotFoundError(`Movie not found with id: ${movieId}`);
  }
  if (!projectionExists) {
    throw new NotFoundError(`Projection not found with id: ${projectionId}`);
  }

  const deleted = await MovieProjection.findOneAndDelete({ movieId, projectionId }).lean();
  if (!deleted) {
    throw new NotFoundError(`Projection ${projectionId} is not associated with movie ${movieId}`);
  }
  // Phase 4 extension hook: check Show references before deleting movie projection -> ConflictError (409)
}
