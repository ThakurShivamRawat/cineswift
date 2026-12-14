import { ConflictError, NotFoundError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Auditorium } from './auditorium.model.js';
import {
  assertNoActiveHoldsForAuditoriums,
  assertNoScheduledShowsForAuditoriums
} from '../shows/show.guards.js';
import {
  deactivateSectionsForAuditorium,
  deactivateSectionsForAuditoriums,
  deleteSectionsForAuditorium,
  deleteSectionsForAuditoriums
} from './section.service.js';
import { Seat } from './seat.model.js';
import { Theatre } from './theatre.model.js';
import {
  assertActiveHostOwner,
  assertParentTheatreActive,
  findAuditoriumDocOrThrow,
  findTheatreOrThrow,
  validateOwnershipOrThrow
} from './theatreHierarchy.helpers.js';

function toAuditoriumResponse(doc) {
  return {
    auditoriumId: doc.auditoriumId,
    theatreId: doc.theatreId,
    auditoriumName: doc.auditoriumName,
    auditoriumStatus: doc.auditoriumStatus,
    rows: doc.rows,
    columns: doc.columns,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

function assertNonAdminNotDeleted(auditorium, isAdmin) {
  if (!isAdmin && auditorium.auditoriumStatus === 'DELETED') {
    throw new NotFoundError(`Auditorium not found with id: ${auditorium.auditoriumId}`);
  }
}

export async function createAuditorium(theatreId, payload, authUserId, { isAdmin = false } = {}) {
  const theatre = await findTheatreOrThrow(theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  await assertActiveHostOwner(theatre.ownerUserId, 'create auditorium');
  assertParentTheatreActive(theatre, 'create auditorium');

  const duplicate = await Auditorium.findOne({
    theatreId,
    auditoriumName: payload.auditoriumName
  }).lean();
  if (duplicate) {
    throw new ConflictError(
      `Auditorium with name '${payload.auditoriumName}' already exists in theatre ${theatreId}`
    );
  }

  const auditoriumId = await getNextSequence('auditoriums');
  try {
    const created = await Auditorium.create({
      auditoriumId,
      theatreId,
      auditoriumName: payload.auditoriumName,
      rows: payload.rows,
      columns: payload.columns,
      auditoriumStatus: 'ACTIVE'
    });
    return toAuditoriumResponse(created);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Auditorium with name '${payload.auditoriumName}' already exists in theatre ${theatreId}`
      );
    }
    throw err;
  }
}

export async function getAuditoriumsByTheatre(theatreId, { userId, role } = {}) {
  const theatre = await findTheatreOrThrow(theatreId);
  const docs = await Auditorium.find({ theatreId }).sort({ auditoriumId: 1 }).lean();

  if (role === 'ADMIN') {
    return docs.map(toAuditoriumResponse);
  }

  if (
    role === 'HOST' &&
    theatre.ownerUserId === userId &&
    theatre.theatreStatus !== 'DELETED'
  ) {
    return docs.filter((a) => a.auditoriumStatus !== 'DELETED').map(toAuditoriumResponse);
  }

  return docs.filter((a) => a.auditoriumStatus === 'ACTIVE').map(toAuditoriumResponse);
}

export async function getAuditoriumById(auditoriumId, { userId, role } = {}) {
  const auditorium = await Auditorium.findOne({ auditoriumId }).lean();
  if (!auditorium) {
    throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
  }

  if (auditorium.auditoriumStatus === 'DELETED') {
    if (role !== 'ADMIN') {
      throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
    }
    return toAuditoriumResponse(auditorium);
  }

  if (auditorium.auditoriumStatus === 'INACTIVE') {
    if (role === 'ADMIN') {
      return toAuditoriumResponse(auditorium);
    }
    if (role === 'HOST') {
      const theatre = await Theatre.findOne({ theatreId: auditorium.theatreId }).lean();
      if (theatre && theatre.ownerUserId === userId && theatre.theatreStatus !== 'DELETED') {
        return toAuditoriumResponse(auditorium);
      }
    }
    throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
  }

  return toAuditoriumResponse(auditorium);
}

export async function updateAuditorium(auditoriumId, payload, authUserId, { isAdmin = false } = {}) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertNonAdminNotDeleted(auditorium, isAdmin);

  if (auditorium.auditoriumName.toLowerCase() !== payload.auditoriumName.toLowerCase()) {
    const duplicate = await Auditorium.findOne({
      theatreId: auditorium.theatreId,
      auditoriumName: payload.auditoriumName,
      auditoriumId: { $ne: auditoriumId }
    }).lean();
    if (duplicate) {
      throw new ConflictError(
        `Auditorium with name '${payload.auditoriumName}' already exists in theatre ${auditorium.theatreId}`
      );
    }
  }

  const exceedsBounds = await Seat.exists({
    auditoriumId,
    $or: [{ gridRow: { $gte: payload.rows } }, { gridCol: { $gte: payload.columns } }]
  });
  if (exceedsBounds) {
    throw new ConflictError(
      `Cannot shrink auditorium ${auditoriumId} to ${payload.rows}x${payload.columns}: existing seats exceed new boundaries`
    );
  }

  auditorium.auditoriumName = payload.auditoriumName;
  auditorium.rows = payload.rows;
  auditorium.columns = payload.columns;

  try {
    const saved = await auditorium.save();
    return toAuditoriumResponse(saved);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Auditorium with name '${payload.auditoriumName}' already exists in theatre ${auditorium.theatreId}`
      );
    }
    throw err;
  }
}

export async function deactivateAuditorium(auditoriumId, authUserId, { isAdmin = false } = {}) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (auditorium.auditoriumStatus === 'DELETED') {
    if (!isAdmin) {
      throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
    }
    throw new ConflictError('Cannot deactivate a DELETED auditorium');
  }

  if (auditorium.auditoriumStatus === 'INACTIVE') {
    return;
  }

  // Phase 3d/4 extension hook: TheatreDeactivationGuard.validateCanDeactivateAuditorium(auditoriumId)
  await deactivateSectionsForAuditorium(auditoriumId);
  auditorium.auditoriumStatus = 'INACTIVE';
  await auditorium.save();
}

export async function reactivateAuditorium(auditoriumId, authUserId, { isAdmin = false } = {}) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertNonAdminNotDeleted(auditorium, isAdmin);

  await assertActiveHostOwner(theatre.ownerUserId, 'reactivate auditorium');
  assertParentTheatreActive(theatre, 'reactivate auditorium');

  auditorium.auditoriumStatus = 'ACTIVE';
  const saved = await auditorium.save();
  return toAuditoriumResponse(saved);
}

export async function deleteAuditorium(auditoriumId, authUserId, { isAdmin = false } = {}) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (auditorium.auditoriumStatus === 'DELETED') {
    if (!isAdmin) {
      throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
    }
    return;
  }

  await assertNoScheduledShowsForAuditoriums(
    [auditoriumId],
    'Cannot delete auditorium while active or upcoming scheduled shows exist'
  );
  await assertNoActiveHoldsForAuditoriums(
    [auditoriumId],
    'Cannot delete auditorium: active unexpired seat holds exist in this auditorium'
  );
  await deleteSectionsForAuditorium(auditoriumId);
  auditorium.auditoriumStatus = 'DELETED';
  await auditorium.save();
}

export async function restoreAuditorium(auditoriumId) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);

  await assertActiveHostOwner(theatre.ownerUserId, 'restore auditorium');
  assertParentTheatreActive(theatre, 'restore auditorium');

  auditorium.auditoriumStatus = 'ACTIVE';
  const saved = await auditorium.save();
  return toAuditoriumResponse(saved);
}

export async function deactivateAuditoriumsForTheatre(theatreId) {
  const auditoriums = await Auditorium.find({ theatreId }).select('auditoriumId').lean();
  const auditoriumIds = auditoriums.map((a) => a.auditoriumId);
  if (auditoriumIds.length === 0) {
    return;
  }
  await Auditorium.updateMany(
    { theatreId, auditoriumStatus: 'ACTIVE' },
    { $set: { auditoriumStatus: 'INACTIVE' } }
  );
  await deactivateSectionsForAuditoriums(auditoriumIds);
}

export async function deleteAuditoriumsForTheatre(theatreId) {
  const auditoriums = await Auditorium.find({ theatreId }).select('auditoriumId').lean();
  const auditoriumIds = auditoriums.map((a) => a.auditoriumId);
  if (auditoriumIds.length === 0) {
    return;
  }
  await Auditorium.updateMany(
    { theatreId, auditoriumStatus: { $ne: 'DELETED' } },
    { $set: { auditoriumStatus: 'DELETED' } }
  );
  await deleteSectionsForAuditoriums(auditoriumIds);
}

export async function deactivateAuditoriumsForTheatres(theatreIds) {
  if (!theatreIds || theatreIds.length === 0) {
    return;
  }
  const auditoriums = await Auditorium.find({ theatreId: { $in: theatreIds } })
    .select('auditoriumId')
    .lean();
  const auditoriumIds = auditoriums.map((a) => a.auditoriumId);
  if (auditoriumIds.length === 0) {
    return;
  }
  await Auditorium.updateMany(
    { theatreId: { $in: theatreIds }, auditoriumStatus: 'ACTIVE' },
    { $set: { auditoriumStatus: 'INACTIVE' } }
  );
  await deactivateSectionsForAuditoriums(auditoriumIds);
}
