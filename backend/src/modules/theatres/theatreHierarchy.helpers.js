import {
  ConflictError,
  ForbiddenError,
  NotFoundError
} from '../../common/errors/appError.js';
import { User } from '../users/user.model.js';
import { Auditorium } from './auditorium.model.js';
import { Theatre } from './theatre.model.js';

export async function findTheatreOrThrow(theatreId) {
  const theatre = await Theatre.findOne({ theatreId }).lean();
  if (!theatre) {
    throw new NotFoundError(`Theatre not found with id: ${theatreId}`);
  }
  return theatre;
}

export async function findAuditoriumDocOrThrow(auditoriumId) {
  const auditorium = await Auditorium.findOne({ auditoriumId });
  if (!auditorium) {
    throw new NotFoundError(`Auditorium not found with id: ${auditoriumId}`);
  }
  return auditorium;
}

export function validateOwnershipOrThrow(theatre, authUserId, isAdmin) {
  if (!isAdmin && theatre.ownerUserId !== authUserId) {
    throw new ForbiddenError(
      `User ${authUserId} does not have ownership permission for theatre ${theatre.theatreId}`
    );
  }
}

export async function assertActiveHostOwner(ownerUserId, action) {
  const owner = await User.findOne({ userId: ownerUserId }).lean();
  if (!owner || owner.userRole !== 'HOST' || owner.userAccountStatus !== 'ACTIVE') {
    throw new ConflictError(`Cannot ${action}: owner ${ownerUserId} is not an active host`);
  }
}

export function assertParentTheatreActive(theatre, action) {
  if (theatre.theatreStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot ${action}: parent theatre ${theatre.theatreId} is ${theatre.theatreStatus}`
    );
  }
}

export function assertParentAuditoriumActive(auditorium, action) {
  if (auditorium.auditoriumStatus !== 'ACTIVE') {
    throw new ConflictError(
      `Cannot ${action}: parent auditorium is ${auditorium.auditoriumStatus}`
    );
  }
}
