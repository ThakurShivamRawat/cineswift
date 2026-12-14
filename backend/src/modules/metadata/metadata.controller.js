import {
  createMetadata,
  deactivateMetadata,
  deleteMetadata,
  getMetadataById,
  listMetadata,
  reactivateMetadata,
  updateMetadata
} from './metadata.service.js';

export function createMetadataController(spec) {
  const { idField } = spec;

  return {
    async create(req, res, next) {
      try {
        const result = await createMetadata(spec, req.body);
        return res.status(201).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async getById(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await getMetadataById(spec, req.params[idField], { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async list(req, res, next) {
      try {
        const isAdmin = req.user?.role === 'ADMIN';
        const result = await listMetadata(spec, { isAdmin });
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async update(req, res, next) {
      try {
        const result = await updateMetadata(spec, req.params[idField], req.body);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async deactivate(req, res, next) {
      try {
        await deactivateMetadata(spec, req.params[idField]);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    },

    async reactivate(req, res, next) {
      try {
        const result = await reactivateMetadata(spec, req.params[idField]);
        return res.status(200).json(result);
      } catch (err) {
        return next(err);
      }
    },

    async remove(req, res, next) {
      try {
        await deleteMetadata(spec, req.params[idField]);
        return res.status(204).send();
      } catch (err) {
        return next(err);
      }
    }
  };
}
