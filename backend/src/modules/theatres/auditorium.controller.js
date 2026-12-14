import {
  createAuditorium,
  deactivateAuditorium,
  deleteAuditorium,
  getAuditoriumById,
  getAuditoriumsByTheatre,
  reactivateAuditorium,
  restoreAuditorium,
  updateAuditorium
} from './auditorium.service.js';

export function createAuditoriumController() {
  return {
    async create(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createAuditorium(req.params.theatreId, req.body, req.user.userId, {
          isAdmin
        });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async listByTheatre(req, res, next) {
      try {
        const result = await getAuditoriumsByTheatre(req.params.theatreId, {
          userId: req.user.userId,
          role: req.user.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const result = await getAuditoriumById(req.params.auditoriumId, {
          userId: req.user.userId,
          role: req.user.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await updateAuditorium(req.params.auditoriumId, req.body, req.user.userId, {
          isAdmin
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async deactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        await deactivateAuditorium(req.params.auditoriumId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await reactivateAuditorium(
          req.params.auditoriumId,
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
        await deleteAuditorium(req.params.auditoriumId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async restore(req, res, next) {
      try {
        const result = await restoreAuditorium(req.params.auditoriumId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
