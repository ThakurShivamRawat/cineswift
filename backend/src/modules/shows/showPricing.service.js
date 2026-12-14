import {
  ConflictError,
  NotFoundError,
  ValidationError
} from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Schedule } from '../schedules/schedule.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Section } from '../theatres/section.model.js';
import { Theatre } from '../theatres/theatre.model.js';
import { validateOwnershipOrThrow } from '../theatres/theatreHierarchy.helpers.js';
import { Show } from './show.model.js';
import { ShowInventory } from './showInventory.model.js';
import { ShowSectionPrice } from './showSectionPrice.model.js';
import { getShowById } from './show.service.js';

function toShowSectionPriceResponse(doc, sectionNames) {
  return {
    priceId: doc.priceId,
    showId: doc.showId,
    sectionId: doc.sectionId,
    sectionName: sectionNames.get(doc.sectionId) ?? null,
    price: doc.price,
    createdAt: doc.createdAt.toISOString(),
    updatedAt: doc.updatedAt.toISOString()
  };
}

export async function getShowPricing(showId, caller) {
  const show = await getShowById(showId, caller);
  const sections = await Section.find({ auditoriumId: show.auditoriumId })
    .select('sectionId sectionName')
    .lean();
  const sectionNames = new Map(sections.map((s) => [s.sectionId, s.sectionName]));

  const prices = await ShowSectionPrice.find({ showId }).sort({ sectionId: 1 }).lean();
  return prices.map((doc) => toShowSectionPriceResponse(doc, sectionNames));
}

export async function replaceShowPricing(
  showId,
  payload,
  authUserId,
  { isAdmin = false } = {}
) {
  const show = await Show.findOne({ showId }).lean();
  if (!show) {
    throw new NotFoundError(`Show not found with id: ${showId}`);
  }

  const schedule = await Schedule.findOne({ scheduleId: show.scheduleId }).lean();
  if (!schedule) {
    throw new NotFoundError(`Schedule with id ${show.scheduleId} not found`);
  }

  const theatre = await Theatre.findOne({ theatreId: schedule.theatreId }).lean();
  if (!theatre || (!isAdmin && theatre.theatreStatus === 'DELETED')) {
    throw new NotFoundError(`Theatre not found with id: ${schedule.theatreId}`);
  }
  validateOwnershipOrThrow(theatre, authUserId, isAdmin);

  if (show.showStatus !== 'SCHEDULED') {
    throw new ConflictError(
      `Cannot update pricing for show ${showId} because it is ${show.showStatus}`
    );
  }

  const auditoriumSections = await Section.find({ auditoriumId: show.auditoriumId }).lean();
  const nonDeletedSections = auditoriumSections.filter((s) => s.sectionStatus !== 'DELETED');
  if (nonDeletedSections.length === 0) {
    throw new ConflictError(`Auditorium ${show.auditoriumId} has no configured sections`);
  }

  const sectionsById = new Map(auditoriumSections.map((s) => [s.sectionId, s]));
  const sectionNames = new Map(auditoriumSections.map((s) => [s.sectionId, s.sectionName]));

  const seenSectionIds = new Set();
  for (const item of payload.sections) {
    if (seenSectionIds.has(item.sectionId)) {
      throw new ValidationError(`Duplicate section ID ${item.sectionId} in pricing request`);
    }
    seenSectionIds.add(item.sectionId);
    if (!sectionsById.has(item.sectionId)) {
      throw new ValidationError(
        `Section ID ${item.sectionId} does not belong to auditorium ${show.auditoriumId}`
      );
    }
  }

  for (const item of payload.sections) {
    const section = sectionsById.get(item.sectionId);
    if (section.sectionStatus !== 'ACTIVE') {
      throw new ConflictError(
        `Cannot configure pricing for inactive or deleted section ${section.sectionId} (status: ${section.sectionStatus})`
      );
    }
    const hasActiveSeat = await Seat.exists({
      sectionId: section.sectionId,
      seatStatus: 'ACTIVE'
    });
    if (!hasActiveSeat) {
      throw new ConflictError(
        `Cannot configure pricing for section ${section.sectionId} because it has no ACTIVE physical seats`
      );
    }
  }

  const existingDocs = await ShowSectionPrice.find({ showId }).sort({ sectionId: 1 });
  const existingBySectionId = new Map(existingDocs.map((doc) => [doc.sectionId, doc]));
  const now = new Date();

  const operations = [];
  for (const item of payload.sections) {
    const existing = existingBySectionId.get(item.sectionId);
    const priceAddedOrChanged =
      !existing || Number(existing.price) !== Number(item.price);

    if (priceAddedOrChanged) {
      const seatDocs = await Seat.find({ sectionId: item.sectionId })
        .select('seatId')
        .lean();
      const seatIds = seatDocs.map((s) => s.seatId);
      if (seatIds.length > 0) {
        const hasActiveHold = await ShowInventory.exists({
          showId,
          seatId: { $in: seatIds },
          status: 'HELD',
          holdExpiresAt: { $gt: now }
        });
        if (hasActiveHold) {
          throw new ConflictError(
            `Cannot update pricing for section ${item.sectionId} while active seat holds exist in that section`
          );
        }
      }
    }

    if (!existing) {
      operations.push({ type: 'insert', sectionId: item.sectionId, price: item.price });
    } else if (priceAddedOrChanged) {
      operations.push({ type: 'update', doc: existing, price: item.price });
    }
  }

  for (const op of operations) {
    if (op.type === 'insert') {
      const priceId = await getNextSequence('show_section_prices');
      await ShowSectionPrice.create({
        priceId,
        showId,
        sectionId: op.sectionId,
        price: op.price
      });
    } else {
      op.doc.price = op.price;
      await op.doc.save();
    }
  }

  const allPrices = await ShowSectionPrice.find({ showId }).sort({ sectionId: 1 }).lean();
  return allPrices.map((doc) => toShowSectionPriceResponse(doc, sectionNames));
}
