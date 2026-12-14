import {
  ConflictError,
  ForbiddenError,
  NotFoundError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import {
  deactivateSeatsForSection,
  deactivateSeatsForSections,
  deleteSeatsForSection,
  deleteSeatsForSections
} from './seat.service.js';
import { Section } from './section.model.js';
import { Seat } from './seat.model.js';
import {
  assertLayoutCanBeModified,
  assertNoActiveHoldsForSeats,
  assertNoScheduledShowsForAuditoriums,
  syncDeactivatedSeatsInInventory,
  syncReactivatedSeatsInInventory
} from '../shows/show.guards.js';
import {
  assertActiveHostOwner,
  assertParentAuditoriumActive,
  assertParentTheatreActive,
  findAuditoriumDocOrThrow,
  findTheatreOrThrow,
  validateOwnershipOrThrow
} from './theatreHierarchy.helpers.js';

function toSectionResponse(doc) {
  return {
    sectionId: doc.sectionId,
    auditoriumId: doc.auditoriumId,
    sectionName: doc.sectionName,
    sectionStatus: doc.sectionStatus,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

async function findSectionDocOrThrow(sectionId) {
  const section = await Section.findOne({ sectionId });
  if (!section) {
    throw new NotFoundError(`Section not found with id: ${sectionId}`);
  }
  return section;
}

async function getSectionContext(sectionId) {
  const section = await findSectionDocOrThrow(sectionId);
  const auditorium = await findAuditoriumDocOrThrow(section.auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  return { section, auditorium, theatre };
}

function assertNonAdminNotDeleted(section, isAdmin) {
  if (!isAdmin && section.sectionStatus === 'DELETED') {
    throw new NotFoundError(`Section not found with id: ${section.sectionId}`);
  }
}

export async function createSection(auditoriumId, payload, authUserId, { isAdmin = false } = {}) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  await assertActiveHostOwner(theatre.ownerUserId, 'create section');
  assertParentTheatreActive(theatre, 'create section');
  assertParentAuditoriumActive(auditorium, 'create section');

  await assertLayoutCanBeModified(auditoriumId);

  const duplicate = await Section.findOne({
    auditoriumId,
    sectionName: payload.sectionName
  }).lean();
  if (duplicate) {
    throw new ConflictError(
      `Section with name '${payload.sectionName}' already exists in auditorium ${auditoriumId}`
    );
  }

  const sectionId = await getNextSequence('sections');
  try {
    const created = await Section.create({
      sectionId,
      auditoriumId,
      sectionName: payload.sectionName,
      sectionStatus: 'ACTIVE'
    });
    return toSectionResponse(created);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Section with name '${payload.sectionName}' already exists in auditorium ${auditoriumId}`
      );
    }
    throw err;
  }
}

export async function getSectionsByAuditorium(auditoriumId, { userId, role } = {}) {
  const auditorium = await findAuditoriumDocOrThrow(auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  const docs = await Section.find({ auditoriumId }).sort({ sectionId: 1 }).lean();

  if (role === 'ADMIN') {
    return docs.map(toSectionResponse);
  }

  if (
    role === 'HOST' &&
    theatre.ownerUserId === userId &&
    theatre.theatreStatus !== 'DELETED'
  ) {
    return docs.filter((s) => s.sectionStatus !== 'DELETED').map(toSectionResponse);
  }

  return docs.filter((s) => s.sectionStatus === 'ACTIVE').map(toSectionResponse);
}

export async function getSectionById(sectionId, { userId, role } = {}) {
  const section = await Section.findOne({ sectionId }).lean();
  if (!section) {
    throw new NotFoundError(`Section not found with id: ${sectionId}`);
  }

  if (section.sectionStatus === 'DELETED') {
    if (role !== 'ADMIN') {
      throw new NotFoundError(`Section not found with id: ${sectionId}`);
    }
    return toSectionResponse(section);
  }

  if (section.sectionStatus === 'INACTIVE') {
    if (role === 'ADMIN') {
      return toSectionResponse(section);
    }
    if (role === 'HOST') {
      const auditorium = await findAuditoriumDocOrThrow(section.auditoriumId);
      const theatre = await findTheatreOrThrow(auditorium.theatreId);
      if (theatre.ownerUserId === userId && theatre.theatreStatus !== 'DELETED') {
        return toSectionResponse(section);
      }
    }
    throw new NotFoundError(`Section not found with id: ${sectionId}`);
  }

  return toSectionResponse(section);
}

export async function updateSection(sectionId, payload, authUserId, { isAdmin = false } = {}) {
  const { section, theatre } = await getSectionContext(sectionId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertNonAdminNotDeleted(section, isAdmin);

  if (section.sectionName !== payload.sectionName) {
    const duplicate = await Section.findOne({
      auditoriumId: section.auditoriumId,
      sectionName: payload.sectionName,
      sectionId: { $ne: sectionId }
    }).lean();
    if (duplicate) {
      throw new ConflictError(
        `Section with name '${payload.sectionName}' already exists in auditorium ${section.auditoriumId}`
      );
    }
  }

  section.sectionName = payload.sectionName;
  try {
    const saved = await section.save();
    return toSectionResponse(saved);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError(
        `Section with name '${payload.sectionName}' already exists in auditorium ${section.auditoriumId}`
      );
    }
    throw err;
  }
}

export async function deactivateSection(sectionId, authUserId, { isAdmin = false } = {}) {
  const { section, theatre } = await getSectionContext(sectionId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (section.sectionStatus === 'DELETED') {
    if (!isAdmin) {
      throw new NotFoundError(`Section not found with id: ${sectionId}`);
    }
    throw new ConflictError('Cannot deactivate a DELETED section');
  }

  if (section.sectionStatus === 'INACTIVE') {
    return;
  }

  const seatDocs = await Seat.find({ sectionId }).select('seatId').lean();
  await deactivateSeatsForSection(sectionId);
  section.sectionStatus = 'INACTIVE';
  await section.save();
  await syncDeactivatedSeatsInInventory(
    section.auditoriumId,
    seatDocs.map((doc) => doc.seatId)
  );
}

export async function deleteSection(sectionId, { isAdmin = false } = {}) {
  if (!isAdmin) {
    throw new ForbiddenError('Only administrators can delete sections');
  }

  const section = await findSectionDocOrThrow(sectionId);
  if (section.sectionStatus === 'DELETED') {
    return;
  }

  await assertNoScheduledShowsForAuditoriums(
    [section.auditoriumId],
    'Cannot delete section while active or upcoming scheduled shows exist'
  );
  const sectionSeatDocs = await Seat.find({ sectionId }).select('seatId').lean();
  await assertNoActiveHoldsForSeats(
    sectionSeatDocs.map((doc) => doc.seatId),
    'Cannot delete section: active unexpired seat holds exist for seats in this section'
  );
  await deleteSeatsForSection(sectionId);
  section.sectionStatus = 'DELETED';
  await section.save();
}

export async function reactivateSection(sectionId, authUserId, { isAdmin = false } = {}) {
  const { section, auditorium, theatre } = await getSectionContext(sectionId);

  assertNonAdminNotDeleted(section, isAdmin);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (section.sectionStatus === 'DELETED') {
    throw new ConflictError(
      'Cannot reactivate a DELETED section; use the restore endpoint instead'
    );
  }

  if (section.sectionStatus === 'ACTIVE') {
    return toSectionResponse(section);
  }

  await assertActiveHostOwner(theatre.ownerUserId, 'reactivate section');
  assertParentTheatreActive(theatre, 'reactivate section');
  assertParentAuditoriumActive(auditorium, 'reactivate section');

  section.sectionStatus = 'ACTIVE';
  const saved = await section.save();
  const seatDocs = await Seat.find({ sectionId }).select('seatId').lean();
  await syncReactivatedSeatsInInventory(
    section.auditoriumId,
    seatDocs.map((doc) => doc.seatId)
  );
  return toSectionResponse(saved);
}

export async function restoreSection(sectionId) {
  const { section, auditorium, theatre } = await getSectionContext(sectionId);

  if (section.sectionStatus !== 'DELETED') {
    throw new ConflictError('Cannot restore a section that is not DELETED');
  }

  await assertActiveHostOwner(theatre.ownerUserId, 'restore section');
  assertParentTheatreActive(theatre, 'restore section');
  assertParentAuditoriumActive(auditorium, 'restore section');

  section.sectionStatus = 'ACTIVE';
  const saved = await section.save();
  return toSectionResponse(saved);
}

export async function deactivateSectionsForAuditorium(auditoriumId) {
  const sections = await Section.find({ auditoriumId }).select('sectionId').lean();
  const sectionIds = sections.map((s) => s.sectionId);
  if (sectionIds.length === 0) {
    return;
  }
  await Section.updateMany(
    { auditoriumId, sectionStatus: 'ACTIVE' },
    { $set: { sectionStatus: 'INACTIVE' } }
  );
  const seatDocs = await Seat.find({ sectionId: { $in: sectionIds } }).select('seatId').lean();
  await deactivateSeatsForSections(sectionIds);
  await syncDeactivatedSeatsInInventory(
    auditoriumId,
    seatDocs.map((doc) => doc.seatId)
  );
}

export async function deleteSectionsForAuditorium(auditoriumId) {
  const sections = await Section.find({ auditoriumId }).select('sectionId').lean();
  const sectionIds = sections.map((s) => s.sectionId);
  if (sectionIds.length === 0) {
    return;
  }
  await Section.updateMany(
    { auditoriumId, sectionStatus: { $ne: 'DELETED' } },
    { $set: { sectionStatus: 'DELETED' } }
  );
  await deleteSeatsForSections(sectionIds);
}

export async function deactivateSectionsForAuditoriums(auditoriumIds) {
  if (!auditoriumIds || auditoriumIds.length === 0) {
    return;
  }
  const sections = await Section.find({ auditoriumId: { $in: auditoriumIds } })
    .select('sectionId auditoriumId')
    .lean();
  const sectionIds = sections.map((s) => s.sectionId);
  if (sectionIds.length === 0) {
    return;
  }
  await Section.updateMany(
    { auditoriumId: { $in: auditoriumIds }, sectionStatus: 'ACTIVE' },
    { $set: { sectionStatus: 'INACTIVE' } }
  );
  const seatDocs = await Seat.find({ sectionId: { $in: sectionIds } })
    .select('seatId sectionId')
    .lean();
  await deactivateSeatsForSections(sectionIds);
  const auditoriumBySectionId = new Map(sections.map((s) => [s.sectionId, s.auditoriumId]));
  const seatIdsByAuditorium = new Map();
  for (const doc of seatDocs) {
    const audId = auditoriumBySectionId.get(doc.sectionId);
    if (!audId) continue;
    if (!seatIdsByAuditorium.has(audId)) seatIdsByAuditorium.set(audId, []);
    seatIdsByAuditorium.get(audId).push(doc.seatId);
  }
  for (const [audId, ids] of seatIdsByAuditorium.entries()) {
    await syncDeactivatedSeatsInInventory(audId, ids);
  }
}

export async function deleteSectionsForAuditoriums(auditoriumIds) {
  if (!auditoriumIds || auditoriumIds.length === 0) {
    return;
  }
  const sections = await Section.find({ auditoriumId: { $in: auditoriumIds } })
    .select('sectionId')
    .lean();
  const sectionIds = sections.map((s) => s.sectionId);
  if (sectionIds.length === 0) {
    return;
  }
  await Section.updateMany(
    { auditoriumId: { $in: auditoriumIds }, sectionStatus: { $ne: 'DELETED' } },
    { $set: { sectionStatus: 'DELETED' } }
  );
  await deleteSeatsForSections(sectionIds);
}
