import {
  createMovieRelease,
  deactivateMovieRelease,
  deleteMovieRelease,
  getMovieRelease,
  listMovieReleases,
  reactivateMovieRelease,
  updateMovieRelease
} from './movieRelease.service.js';

export function createMovieReleaseController() {
  return {
    async create(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await createMovieRelease(req.params.movieId, req.body, { isAdmin });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await getMovieRelease(req.params.movieId, req.params.releaseId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await listMovieReleases(req.params.movieId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await updateMovieRelease(
          req.params.movieId,
          req.params.releaseId,
          req.body,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async deactivate(req, res, next) {
      try {
        await deactivateMovieRelease(req.params.movieId, req.params.releaseId);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await reactivateMovieRelease(
          req.params.movieId,
          req.params.releaseId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        await deleteMovieRelease(req.params.movieId, req.params.releaseId);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    }
  };
}
