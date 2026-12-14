import {
  ConflictError,
  ForbiddenError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Seat } from './seat.model.js';
import { Section } from './section.model.js';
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

function toSeatResponse(doc) {
  return {
    seatId: doc.seatId,
    sectionId: doc.sectionId,
    rowName: doc.rowName,
    seatPosition: doc.seatPosition,
    seatStatus: doc.seatStatus,
    gridRow: doc.gridRow,
    gridCol: doc.gridCol,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

async function findSectionDocOrThrow(sectionId) {
  const section = await Section.findOne({ sectionId }).lean();
  if (!section) {
    throw new NotFoundError(`Section not found with id: ${sectionId}`);
  }
  return section;
}

async function findSeatDocOrThrow(seatId) {
  const seat = await Seat.findOne({ seatId });
  if (!seat) {
    throw new NotFoundError(`Seat not found with id: ${seatId}`);
  }
  return seat;
}

async function getSeatContext(seatId) {
  const seat = await findSeatDocOrThrow(seatId);
  const section = await findSectionDocOrThrow(seat.sectionId);
  const auditorium = await findAuditoriumDocOrThrow(section.auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  return { seat, section, auditorium, theatre };
}

function assertNonAdminNotDeleted(seat, isAdmin) {
  if (!isAdmin && seat.seatStatus === 'DELETED') {
    throw new NotFoundError(`Seat not found with id: ${seat.seatId}`);
  }
}

function assertParentSectionActive(section, action) {
  if (section.sectionStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot ${action}: parent section is ${section.sectionStatus}`);
  }
}

function validateGridBoundsOrThrow(auditorium, gridRow, gridCol) {
  if (typeof auditorium.rows === 'number' && gridRow >= auditorium.rows) {
    throw new ValidationError(
      `gridRow ${gridRow} is out of bounds for auditorium grid of ${auditorium.rows} rows (0-indexed)`
    );
  }
  if (typeof auditorium.columns === 'number' && gridCol >= auditorium.columns) {
    throw new ValidationError(
      `gridCol ${gridCol} is out of bounds for auditorium grid of ${auditorium.columns} columns (0-indexed)`
    );
  }
}

async function assertUniqueSeatPositions({
  auditoriumId,
  sectionId,
  rowName,
  seatPosition,
  gridRow,
  gridCol,
  excludeSeatId = null,
  checkGrid = true,
  checkPhysical = true,
  isRestore = false
}) {
  const idFilter = excludeSeatId !== null ? { seatId: { $ne: excludeSeatId } } : {};

  if (checkGrid) {
    const gridDup = await Seat.findOne({
      auditoriumId,
      gridRow,
      gridCol,
      seatStatus: { $ne: 'DELETED' },
      ...idFilter
    }).lean();
    if (gridDup) {
      throw new ConflictError(
        isRestore
          ? `Cannot restore seat: grid coordinates (row ${gridRow}, col ${gridCol}) are already used by another active seat in auditorium ${auditoriumId}`
          : `Seat with grid coordinates (row ${gridRow}, col ${gridCol}) already exists in auditorium ${auditoriumId}`
      );
    }
  }

  if (checkPhysical) {
    const physDup = await Seat.findOne({
      sectionId,
      rowName,
      seatPosition,
      seatStatus: { $ne: 'DELETED' },
      ...idFilter
    }).lean();
    if (physDup) {
      throw new ConflictError(
        isRestore
          ? `Cannot restore seat: physical seat '${rowName}${seatPosition}' already exists in section ${sectionId}`
          : `Seat '${rowName}${seatPosition}' already exists in section ${sectionId}`
      );
    }
  }
}

export async function createSeat(sectionId, payload, authUserId, { isAdmin = false } = {}) {
  const section = await findSectionDocOrThrow(sectionId);
  const auditorium = await findAuditoriumDocOrThrow(section.auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  await assertActiveHostOwner(theatre.ownerUserId, 'create seat');
  assertParentTheatreActive(theatre, 'create seat');
  assertParentAuditoriumActive(auditorium, 'create seat');

  await assertLayoutCanBeModified(auditorium.auditoriumId);

  assertParentSectionActive(section, 'create seat');
  validateGridBoundsOrThrow(auditorium, payload.gridRow, payload.gridCol);

  await assertUniqueSeatPositions({
    auditoriumId: auditorium.auditoriumId,
    sectionId,
    rowName: payload.rowName,
    seatPosition: payload.seatPosition,
    gridRow: payload.gridRow,
    gridCol: payload.gridCol
  });

  const seatId = await getNextSequence('seats');
  try {
    const created = await Seat.create({
      seatId,
      sectionId,
      auditoriumId: auditorium.auditoriumId,
      rowName: payload.rowName,
      seatPosition: payload.seatPosition,
      gridRow: payload.gridRow,
      gridCol: payload.gridCol,
      seatStatus: 'ACTIVE'
    });
    return toSeatResponse(created);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError('Seat conflicts with existing physical position or grid coordinates');
    }
    throw err;
  }
}

export async function getSeatsBySection(sectionId, { userId, role } = {}) {
  const section = await findSectionDocOrThrow(sectionId);
  const auditorium = await findAuditoriumDocOrThrow(section.auditoriumId);
  const theatre = await findTheatreOrThrow(auditorium.theatreId);
  const docs = await Seat.find({ sectionId }).sort({ seatId: 1 }).lean();

  if (role === 'ADMIN') {
    return docs.map(toSeatResponse);
  }

  if (
    role === 'HOST' &&
    theatre.ownerUserId === userId &&
    theatre.theatreStatus !== 'DELETED'
  ) {
    return docs.filter((s) => s.seatStatus !== 'DELETED').map(toSeatResponse);
  }

  return docs.filter((s) => s.seatStatus === 'ACTIVE').map(toSeatResponse);
}

export async function getSeatById(seatId, { userId, role } = {}) {
  const seat = await Seat.findOne({ seatId }).lean();
  if (!seat) {
    throw new NotFoundError(`Seat not found with id: ${seatId}`);
  }

  if (seat.seatStatus === 'DELETED') {
    if (role !== 'ADMIN') {
      throw new NotFoundError(`Seat not found with id: ${seatId}`);
    }
    return toSeatResponse(seat);
  }

  if (seat.seatStatus === 'INACTIVE') {
    if (role === 'ADMIN') {
      return toSeatResponse(seat);
    }
    if (role === 'HOST') {
      const section = await findSectionDocOrThrow(seat.sectionId);
      const auditorium = await findAuditoriumDocOrThrow(section.auditoriumId);
      const theatre = await findTheatreOrThrow(auditorium.theatreId);
      if (theatre.ownerUserId === userId && theatre.theatreStatus !== 'DELETED') {
        return toSeatResponse(seat);
      }
    }
    throw new NotFoundError(`Seat not found with id: ${seatId}`);
  }

  return toSeatResponse(seat);
}

export async function updateSeat(seatId, payload, authUserId, { isAdmin = false } = {}) {
  const { seat, section, auditorium, theatre } = await getSeatContext(seatId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);
  assertNonAdminNotDeleted(seat, isAdmin);

  const isPhysicalChanged =
    seat.rowName !== payload.rowName || seat.seatPosition !== payload.seatPosition;
  const isGridChanged = seat.gridRow !== payload.gridRow || seat.gridCol !== payload.gridCol;

  if (isPhysicalChanged || isGridChanged) {
    await assertLayoutCanBeModified(auditorium.auditoriumId);
    validateGridBoundsOrThrow(auditorium, payload.gridRow, payload.gridCol);
    await assertUniqueSeatPositions({
      auditoriumId: auditorium.auditoriumId,
      sectionId: section.sectionId,
      rowName: payload.rowName,
      seatPosition: payload.seatPosition,
      gridRow: payload.gridRow,
      gridCol: payload.gridCol,
      excludeSeatId: seatId,
      checkGrid: isGridChanged,
      checkPhysical: isPhysicalChanged
    });
  }

  seat.rowName = payload.rowName;
  seat.seatPosition = payload.seatPosition;
  seat.gridRow = payload.gridRow;
  seat.gridCol = payload.gridCol;

  try {
    const saved = await seat.save();
    return toSeatResponse(saved);
  } catch (err) {
    if (err?.code === 11000) {
      throw new ConflictError('Seat conflicts with existing physical position or grid coordinates');
    }
    throw err;
  }
}

export async function deactivateSeat(seatId, authUserId, { isAdmin = false } = {}) {
  const { seat, theatre } = await getSeatContext(seatId);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (seat.seatStatus === 'DELETED') {
    if (!isAdmin) {
      throw new NotFoundError(`Seat not found with id: ${seatId}`);
    }
    throw new ConflictError('Cannot deactivate a DELETED seat');
  }

  if (seat.seatStatus === 'INACTIVE') {
    return;
  }

  seat.seatStatus = 'INACTIVE';
  await seat.save();
  await syncDeactivatedSeatsInInventory(seat.auditoriumId, [seatId]);
}

export async function deleteSeat(seatId, { isAdmin = false } = {}) {
  if (!isAdmin) {
    throw new ForbiddenError('Only administrators can delete seats');
  }

  const seat = await findSeatDocOrThrow(seatId);
  if (seat.seatStatus === 'DELETED') {
    return;
  }

  await assertNoScheduledShowsForAuditoriums(
    [seat.auditoriumId],
    'Cannot delete seat while active or upcoming scheduled shows exist'
  );
  await assertNoActiveHoldsForSeats(
    [seatId],
    'Cannot delete seat: active unexpired seat hold exists for this seat'
  );
  seat.seatStatus = 'DELETED';
  await seat.save();
}

export async function reactivateSeat(seatId, authUserId, { isAdmin = false } = {}) {
  const { seat, section, auditorium, theatre } = await getSeatContext(seatId);

  assertNonAdminNotDeleted(seat, isAdmin);
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (seat.seatStatus === 'DELETED') {
    throw new ConflictError(
      'Cannot reactivate a DELETED seat; use the restore endpoint instead'
    );
  }

  if (seat.seatStatus === 'ACTIVE') {
    return toSeatResponse(seat);
  }

  await assertActiveHostOwner(theatre.ownerUserId, 'reactivate seat');
  assertParentTheatreActive(theatre, 'reactivate seat');
  assertParentAuditoriumActive(auditorium, 'reactivate seat');
  assertParentSectionActive(section, 'reactivate seat');

  seat.seatStatus = 'ACTIVE';
  const saved = await seat.save();
  await syncReactivatedSeatsInInventory(seat.auditoriumId, [seatId]);
  return toSeatResponse(saved);
}

export async function restoreSeat(seatId) {
  const { seat, section, auditorium, theatre } = await getSeatContext(seatId);

  if (seat.seatStatus !== 'DELETED') {
    throw new ConflictError('Cannot restore a seat that is not DELETED');
  }

  await assertActiveHostOwner(theatre.ownerUserId, 'restore seat');
  assertParentTheatreActive(theatre, 'restore seat');
  assertParentAuditoriumActive(auditorium, 'restore seat');

  await assertLayoutCanBeModified(auditorium.auditoriumId);

  assertParentSectionActive(section, 'restore seat');
  await assertUniqueSeatPositions({
    auditoriumId: auditorium.auditoriumId,
    sectionId: section.sectionId,
    rowName: seat.rowName,
    seatPosition: seat.seatPosition,
    gridRow: seat.gridRow,
    gridCol: seat.gridCol,
    excludeSeatId: seatId,
    isRestore: true
  });

  seat.seatStatus = 'ACTIVE';
  const saved = await seat.save();
  return toSeatResponse(saved);
}

export async function deactivateSeatsForSection(sectionId) {
  await Seat.updateMany(
    { sectionId, seatStatus: 'ACTIVE' },
    { $set: { seatStatus: 'INACTIVE' } }
  );
}

export async function deleteSeatsForSection(sectionId) {
  await Seat.updateMany(
    { sectionId, seatStatus: { $ne: 'DELETED' } },
    { $set: { seatStatus: 'DELETED' } }
  );
}

export async function deactivateSeatsForSections(sectionIds) {
  if (!sectionIds || sectionIds.length === 0) {
    return;
  }
  await Seat.updateMany(
    { sectionId: { $in: sectionIds }, seatStatus: 'ACTIVE' },
    { $set: { seatStatus: 'INACTIVE' } }
  );
}

export async function deleteSeatsForSections(sectionIds) {
  if (!sectionIds || sectionIds.length === 0) {
    return;
  }
  await Seat.updateMany(
    { sectionId: { $in: sectionIds }, seatStatus: { $ne: 'DELETED' } },
    { $set: { seatStatus: 'DELETED' } }
  );
}
