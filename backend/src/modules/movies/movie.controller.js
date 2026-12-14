import {
  createMovie,
  deactivateMovie,
  deleteMovie,
  getMovieById,
  getMovieShowsGroupedByTheatre,
  listMovies,
  reactivateMovie,
  updateMovie
} from './movie.service.js';

export function createMovieController(mediaConfig) {
  return {
    async create(req, res, next) {
      try {
        const result = await createMovie(req.body, mediaConfig);
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await getMovieById(req.params.movieId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await listMovies(req.query, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const result = await updateMovie(req.params.movieId, req.body, mediaConfig);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        await deleteMovie(req.params.movieId, mediaConfig);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async deactivate(req, res, next) {
      try {
        await deactivateMovie(req.params.movieId);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const result = await reactivateMovie(req.params.movieId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getShows(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await getMovieShowsGroupedByTheatre(req.params.movieId, req.query, {
          isAdmin
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
