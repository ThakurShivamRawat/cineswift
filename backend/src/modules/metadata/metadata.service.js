import { ConflictError, NotFoundError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { MovieProjection } from '../movies/movieProjection.model.js';
import { MovieRelease } from '../movies/movieRelease.model.js';
import { assertCanDeactivateProjection } from '../shows/show.guards.js';
import { Certificate, Genre, Language, Projection } from './metadata.model.js';

function normalizeStandardName(rawValue) {
  const trimmed = rawValue.trim();
  return {
    displayValue: trimmed,
    normalizedValue: trimmed.toLowerCase(),
    extraFields: {}
  };
}

function normalizeUpperProjectionName(rawValue) {
  const upper = rawValue.trim().toUpperCase();
  return {
    displayValue: upper,
    normalizedValue: upper.toLowerCase(),
    extraFields: {}
  };
}

export const METADATA_RESOURCES = {
  genre: {
    key: 'genre',
    Model: Genre,
    sequenceName: 'genres',
    idField: 'genreId',
    displayField: 'genreName',
    normalizedField: 'normalizedName',
    statusField: 'genreStatus',
    label: 'Genre',
    extractPayload(body) {
      return normalizeStandardName(body.genreName);
    },
    toResponse(doc) {
      return {
        genreId: doc.genreId,
        genreName: doc.genreName,
        genreStatus: doc.genreStatus
      };
    }
    // Phase 2b extension hook: beforeDelete should check Movie genres references -> ConflictError (409)
  },
  language: {
    key: 'language',
    Model: Language,
    sequenceName: 'languages',
    idField: 'languageId',
    displayField: 'languageName',
    normalizedField: 'normalizedName',
    statusField: 'languageStatus',
    label: 'Language',
    extractPayload(body) {
      return normalizeStandardName(body.languageName);
    },
    toResponse(doc) {
      return {
        languageId: doc.languageId,
        languageName: doc.languageName,
        languageStatus: doc.languageStatus
      };
    },
    async beforeDelete(languageId) {
      const hasReleases = await MovieRelease.exists({ languageId });
      if (hasReleases) {
        throw new ConflictError(
          `Cannot delete language with id ${languageId} because movie releases are currently associated with it`
        );
      }
    }
  },
  certificate: {
    key: 'certificate',
    Model: Certificate,
    sequenceName: 'certificates',
    idField: 'certificateId',
    displayField: 'certificateSymbol',
    normalizedField: 'normalizedSymbol',
    statusField: 'certificateStatus',
    label: 'Certificate',
    extractPayload(body) {
      const base = normalizeStandardName(body.certificateSymbol);
      return {
        ...base,
        extraFields: {
          certificateDescription: body.certificateDescription ?? null
        }
      };
    },
    toResponse(doc) {
      return {
        certificateId: doc.certificateId,
        certificateSymbol: doc.certificateSymbol,
        certificateDescription: doc.certificateDescription ?? null,
        certificateStatus: doc.certificateStatus
      };
    },
    async beforeDelete(certificateId) {
      const hasReleases = await MovieRelease.exists({ certificateId });
      if (hasReleases) {
        throw new ConflictError(
          `Cannot delete certificate with id ${certificateId} because movie releases are currently associated with it`
        );
      }
    }
  },
  projection: {
    key: 'projection',
    Model: Projection,
    sequenceName: 'projections',
    idField: 'projectionId',
    displayField: 'projectionName',
    normalizedField: 'normalizedName',
    statusField: 'projectionStatus',
    label: 'Projection',
    extractPayload(body) {
      return normalizeUpperProjectionName(body.projectionName);
    },
    toResponse(doc) {
      return {
        projectionId: doc.projectionId,
        projectionName: doc.projectionName,
        projectionStatus: doc.projectionStatus,
        createdAt: doc.createdAt.toISOString(),
        updatedAt: doc.updatedAt.toISOString()
      };
    },
    async beforeDelete(projectionId) {
      const inUse = await MovieProjection.exists({ projectionId });
      if (inUse) {
        throw new ConflictError('Cannot delete projection because existing records reference it');
      }
    },
    async beforeDeactivate(projectionId) {
      await assertCanDeactivateProjection(projectionId);
    }
  }
};

function notFoundError(spec, id) {
  return new NotFoundError(`${spec.label} not found with id: ${id}`);
}

function conflictError(spec, displayValue) {
  return new ConflictError(`${spec.label} '${displayValue}' already exists`);
}

function handleDuplicateKey(err, spec, displayValue) {
  if (err?.code === 11000) {
    throw conflictError(spec, displayValue);
  }
  throw err;
}

export async function createMetadata(spec, body) {
  const { displayValue, normalizedValue, extraFields } = spec.extractPayload(body);

  const existing = await spec.Model.findOne({ [spec.normalizedField]: normalizedValue });
  if (existing) {
    throw conflictError(spec, displayValue);
  }

  const nextId = await getNextSequence(spec.sequenceName);
  try {
    const created = await spec.Model.create({
      [spec.idField]: nextId,
      [spec.displayField]: displayValue,
      [spec.normalizedField]: normalizedValue,
      [spec.statusField]: 'ACTIVE',
      ...extraFields
    });
    return spec.toResponse(created);
  } catch (err) {
    handleDuplicateKey(err, spec, displayValue);
  }
}

export async function getMetadataById(spec, id, { isAdmin = false } = {}) {
  const doc = await spec.Model.findOne({ [spec.idField]: id });
  if (!doc || (!isAdmin && doc[spec.statusField] !== 'ACTIVE')) {
    throw notFoundError(spec, id);
  }
  return spec.toResponse(doc);
}

export async function listMetadata(spec, { isAdmin = false } = {}) {
  const filter = isAdmin ? {} : { [spec.statusField]: 'ACTIVE' };
  const docs = await spec.Model.find(filter).sort({
    [spec.displayField]: 1,
    [spec.idField]: 1
  });
  return docs.map((doc) => spec.toResponse(doc));
}

export async function updateMetadata(spec, id, body) {
  const doc = await spec.Model.findOne({ [spec.idField]: id });
  if (!doc) {
    throw notFoundError(spec, id);
  }

  const { displayValue, normalizedValue, extraFields } = spec.extractPayload(body);
  const conflict = await spec.Model.findOne({
    [spec.normalizedField]: normalizedValue,
    [spec.idField]: { $ne: id }
  });
  if (conflict) {
    throw conflictError(spec, displayValue);
  }

  doc[spec.displayField] = displayValue;
  doc[spec.normalizedField] = normalizedValue;
  Object.assign(doc, extraFields);

  try {
    await doc.save();
  } catch (err) {
    handleDuplicateKey(err, spec, displayValue);
  }

  return spec.toResponse(doc);
}

export async function deactivateMetadata(spec, id) {
  const doc = await spec.Model.findOne({ [spec.idField]: id });
  if (!doc) {
    throw notFoundError(spec, id);
  }

  if (doc[spec.statusField] === 'INACTIVE') {
    return;
  }

  if (spec.beforeDeactivate) {
    await spec.beforeDeactivate(id);
  }

  doc[spec.statusField] = 'INACTIVE';
  await doc.save();
}

export async function reactivateMetadata(spec, id) {
  const doc = await spec.Model.findOne({ [spec.idField]: id });
  if (!doc) {
    throw notFoundError(spec, id);
  }

  if (doc[spec.statusField] === 'ACTIVE') {
    return spec.toResponse(doc);
  }

  doc[spec.statusField] = 'ACTIVE';
  await doc.save();
  return spec.toResponse(doc);
}

export async function deleteMetadata(spec, id) {
  const doc = await spec.Model.findOne({ [spec.idField]: id });
  if (!doc) {
    throw notFoundError(spec, id);
  }

  if (spec.beforeDelete) {
    await spec.beforeDelete(id);
  }

  await spec.Model.deleteOne({ [spec.idField]: id });
}
