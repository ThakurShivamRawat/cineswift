import {
  createSeat,
  deactivateSeat,
  deleteSeat,
  getSeatById,
  getSeatsBySection,
  reactivateSeat,
  restoreSeat,
  updateSeat
} from './seat.service.js';

export function createSeatController() {
  return {
    async create(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createSeat(req.params.sectionId, req.body, req.user.userId, {
          isAdmin
        });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async listBySection(req, res, next) {
      try {
        const result = await getSeatsBySection(req.params.sectionId, {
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
        const result = await getSeatById(req.params.seatId, {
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
        const result = await updateSeat(req.params.seatId, req.body, req.user.userId, {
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
        await deactivateSeat(req.params.seatId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await reactivateSeat(req.params.seatId, req.user.userId, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        await deleteSeat(req.params.seatId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async restore(req, res, next) {
      try {
        const result = await restoreSeat(req.params.seatId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
