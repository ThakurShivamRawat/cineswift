import {
  addProjectionToMovie,
  getProjectionsForMovie,
  removeProjectionFromMovie
} from './movieProjection.service.js';

export function createMovieProjectionController() {
  return {
    async add(req, res, next) {
      try {
        const result = await addProjectionToMovie(req.params.movieId, req.body);
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await getProjectionsForMovie(req.params.movieId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        await removeProjectionFromMovie(req.params.movieId, req.params.projectionId);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    }
  };
}
