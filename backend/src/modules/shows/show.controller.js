import { ValidationError } from '../../common/errors/appError.js';
import {
  cancelShow,
  createShow,
  deleteShow,
  getShowById,
  getShowInventory,
  getShowsBySchedule,
  updateShow
} from './show.service.js';
import { getShowPricing, replaceShowPricing } from './showPricing.service.js';
import { acquireHold, getHoldSession, releaseHold } from './showHold.service.js';

export function createShowController() {
  return {
    async createRoot(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createShow(req.body, req.user.userId, { isAdmin });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async createForSchedule(req, res, next) {
      try {
        const pathScheduleId = req.params.scheduleId;
        if (req.body.scheduleId !== undefined && req.body.scheduleId !== pathScheduleId) {
          throw new ValidationError(
            `Schedule ID in path (${pathScheduleId}) does not match schedule ID in request body (${req.body.scheduleId})`
          );
        }
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createShow(
          { ...req.body, scheduleId: pathScheduleId },
          req.user.userId,
          { isAdmin }
        );
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const result = await getShowById(req.params.showId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async listByQuery(req, res, next) {
      try {
        const result = await getShowsBySchedule(req.query.scheduleId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async listBySchedulePath(req, res, next) {
      try {
        const result = await getShowsBySchedule(req.params.scheduleId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getInventory(req, res, next) {
      try {
        const result = await getShowInventory(req.params.showId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getPricing(req, res, next) {
      try {
        const result = await getShowPricing(req.params.showId, {
          userId: req.user?.userId,
          role: req.user?.role
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async replacePricing(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await replaceShowPricing(
          req.params.showId,
          req.body,
          req.user.userId,
          { isAdmin }
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async acquireHold(req, res, next) {
      try {
        const result = await acquireHold(
          req.params.showId,
          req.user.userId,
          req.body.seatIds
        );
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getHoldSession(req, res, next) {
      try {
        const result = await getHoldSession(
          req.params.showId,
          req.params.holdId,
          req.user.userId
        );
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async releaseHold(req, res, next) {
      try {
        await releaseHold(req.params.showId, req.params.holdId, req.user.userId);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await updateShow(req.params.showId, req.body, req.user.userId, {
          isAdmin
        });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async cancel(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await cancelShow(
          req.params.showId,
          req.body.cancellationReason,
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
        await deleteShow(req.params.showId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    }
  };
}
