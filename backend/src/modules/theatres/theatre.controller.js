import {
  createTheatre,
  deactivateTheatre,
  deleteTheatre,
  getDistinctActiveCities,
  getMyTheatres,
  getNearbyTheatres,
  getTheatreById,
  getTheatreWeeklySchedule,
  listTheatres,
  reactivateTheatre,
  restoreTheatre,
  updateTheatre
} from './theatre.service.js';

export function createTheatreController() {
  return {
    async create(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createTheatre(req.body, req.user.userId, { isAdmin });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async cities(_req, res, next) {
      try {
        const result = await getDistinctActiveCities();
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async nearby(req, res, next) {
      try {
        const result = await getNearbyTheatres(req.query);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async mine(req, res, next) {
      try {
        const result = await getMyTheatres(req.user.userId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        const result = await listTheatres(req.query, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const result = await getTheatreById(req.params.theatreId, {
          userId: req.user.userId,
          role: req.user.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async weeklySchedule(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await getTheatreWeeklySchedule(
          req.params.theatreId,
          req.query.weekStartDate,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await updateTheatre(
          req.params.theatreId,
          req.body,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async deactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        await deactivateTheatre(req.params.theatreId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await reactivateTheatre(
          req.params.theatreId,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        await deleteTheatre(req.params.theatreId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async restore(req, res, next) {
      try {
        const result = await restoreTheatre(req.params.theatreId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
