import {
  createSection,
  deactivateSection,
  deleteSection,
  getSectionById,
  getSectionsByAuditorium,
  reactivateSection,
  restoreSection,
  updateSection
} from './section.service.js';

export function createSectionController() {
  return {
    async create(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await createSection(req.params.auditoriumId, req.body, req.user.userId, {
          isAdmin
        });
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async listByAuditorium(req, res, next) {
      try {
        const result = await getSectionsByAuditorium(req.params.auditoriumId, {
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
        const result = await getSectionById(req.params.sectionId, {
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
        const result = await updateSection(req.params.sectionId, req.body, req.user.userId, {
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
        await deactivateSection(req.params.sectionId, req.user.userId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const isAdmin = req.user.role === 'ADMIN';
        const result = await reactivateSection(req.params.sectionId, req.user.userId, {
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
        await deleteSection(req.params.sectionId, { isAdmin });
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async restore(req, res, next) {
      try {
        const result = await restoreSection(req.params.sectionId);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    }
  };
}
