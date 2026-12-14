import {
  deleteMoviePoster,
  getMoviePosters,
  replaceMoviePoster,
  uploadMoviePoster
} from './moviePoster.service.js';

export function createMoviePosterController(cloudinaryClient) {
  return {
    async upload(req, res, next) {
      try {
        const result = await uploadMoviePoster(req.params.movieId, req.file, cloudinaryClient);
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async replace(req, res, next) {
      try {
        const result = await replaceMoviePoster(
          req.params.movieId,
          req.params.posterId,
          req.file,
          cloudinaryClient
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        await deleteMoviePoster(req.params.movieId, req.params.posterId, cloudinaryClient);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        const result = await getMoviePosters(req.params.movieId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
