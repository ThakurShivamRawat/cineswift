import {
  addMovieReleaseToSchedule,
  createSchedule,
  deactivateSchedule,
  deleteSchedule,
  getMovieReleasesForSchedule,
  getScheduleById,
  getSchedulesByTheatre,
  publishSchedule,
  reactivateSchedule,
  removeMovieReleaseFromSchedule,
  updateSchedule
} from './schedule.service.js';

export function createScheduleController() {
  return {
    async create(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createSchedule(req.body, req.user.userId, { isAdmin });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const result = await getScheduleById(req.params.scheduleId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        if (req.query.theatreId === undefined) {
          return res.status(200).json([]);
        }
        const result = await getSchedulesByTheatre(req.query.theatreId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async listByTheatre(req, res, next) {
      try {
        const result = await getSchedulesByTheatre(req.params.theatreId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await updateSchedule(req.params.scheduleId, req.body, req.user.userId, {
          isAdmin
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async publish(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await publishSchedule(req.params.scheduleId, req.user.userId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async deactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await deactivateSchedule(
          req.params.scheduleId,
          req.body,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await reactivateSchedule(req.params.scheduleId, req.user.userId, {
          isAdmin
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        await deleteSchedule(req.params.scheduleId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async listMovieReleases(req, res, next) {
      try {
        const result = await getMovieReleasesForSchedule(req.params.scheduleId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async addMovieRelease(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await addMovieReleaseToSchedule(
          req.params.scheduleId,
          req.body,
          req.user.userId,
          { isAdmin }
        );
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async removeMovieRelease(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        await removeMovieReleaseFromSchedule(
          req.params.scheduleId,
          req.params.movieId,
          req.params.movieReleaseId,
          req.user.userId,
          { isAdmin }
        );
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    }
  };
}
