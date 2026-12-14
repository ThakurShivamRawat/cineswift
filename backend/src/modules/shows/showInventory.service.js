import { ConflictError } from '../../common/errors/appError.js';
import { getNextSequence } from '../../common/models/counter.model.js';
import { Seat } from '../theatres/seat.model.js';
import { Section } from '../theatres/section.model.js';
import { ShowInventory } from './showInventory.model.js';
import { ShowSectionPrice } from './showSectionPrice.model.js';

export async function provisionInventoryForShow(showId, auditoriumId) {
  const sections = await Section.find({
    auditoriumId,
    sectionStatus: { $ne: 'DELETED' }
  })
    .sort({ sectionId: 1 })
    .lean();

  const sectionIds = sections.map((s) => s.sectionId);
  const seats =
    sectionIds.length > 0
      ? await Seat.find({
          sectionId: { $in: sectionIds },
          seatStatus: { $ne: 'DELETED' }
        })
          .sort({ seatId: 1 })
          .lean()
      : [];

  if (seats.length === 0) {
    throw new ConflictError(
      `Cannot provision inventory for show ${showId}: auditorium ${auditoriumId} has no physical seats`
    );
  }

  const sectionStatusById = new Map(sections.map((s) => [s.sectionId, s.sectionStatus]));
  const docs = [];
  for (const seat of seats) {
    const sectionActive = sectionStatusById.get(seat.sectionId) === 'ACTIVE';
    const status = sectionActive && seat.seatStatus === 'ACTIVE' ? 'AVAILABLE' : 'INACTIVE';
    const showInventoryId = await getNextSequence('show_inventory');
    docs.push({
      showInventoryId,
      showId,
      seatId: seat.seatId,
      status,
      holdId: null,
      heldByUserId: null,
      holdExpiresAt: null
    });
  }

  await ShowInventory.insertMany(docs);
}

export async function deprovisionInventoryForShow(showId) {
  await Promise.all([
    ShowInventory.deleteMany({ showId }),
    ShowSectionPrice.deleteMany({ showId })
  ]);
}

export async function rebuildInventoryForShow(showId, newAuditoriumId) {
  // Check target auditorium seats BEFORE deleting old inventory so errors stay clean
  const sections = await Section.find({
    auditoriumId: newAuditoriumId,
    sectionStatus: { $ne: 'DELETED' }
  })
    .select('sectionId sectionStatus')
    .lean();
  const sectionIds = sections.map((s) => s.sectionId);
  const targetActiveSectionIds = sections
    .filter((s) => s.sectionStatus === 'ACTIVE')
    .map((s) => s.sectionId);
  const seatCount =
    sectionIds.length > 0
      ? await Seat.countDocuments({
          sectionId: { $in: sectionIds },
          seatStatus: { $ne: 'DELETED' }
        })
      : 0;
  if (seatCount === 0) {
    throw new ConflictError(
      `Cannot provision inventory for show ${showId}: auditorium ${newAuditoriumId} has no physical seats`
    );
  }

  await ShowInventory.deleteMany({ showId });
  await ShowSectionPrice.deleteMany({
    showId,
    sectionId: { $nin: targetActiveSectionIds }
  });
  await provisionInventoryForShow(showId, newAuditoriumId);
}

export async function buildShowInventoryResponse(show) {
  const sections = await Section.find({
    auditoriumId: show.auditoriumId,
    sectionStatus: { $ne: 'DELETED' }
  })
    .sort({ sectionId: 1 })
    .lean();

  const [inventoryRows, pricingRows] = await Promise.all([
    ShowInventory.find({ showId: show.showId }).sort({ seatId: 1 }).lean(),
    ShowSectionPrice.find({ showId: show.showId }).lean()
  ]);
  const inventoryBySeatId = new Map(inventoryRows.map((row) => [row.seatId, row]));
  const priceBySectionId = new Map(pricingRows.map((row) => [row.sectionId, row.price]));

  const now = new Date();
  const sectionResponses = [];

  for (const section of sections) {
    const seats = await Seat.find({
      sectionId: section.sectionId,
      seatStatus: { $ne: 'DELETED' }
    })
      .sort({ rowName: 1, seatPosition: 1, seatId: 1 })
      .lean();

    if (seats.length === 0) {
      continue;
    }

    const seatResponses = [];
    for (const seat of seats) {
      const inv = inventoryBySeatId.get(seat.seatId);
      if (!inv) {
        throw new ConflictError(
          `Show inventory integrity error: physical seat ${seat.seatId} in show ${show.showId} has no inventory record`
        );
      }

      let status;
      if (inv.status === 'BOOKED') {
        status = 'BOOKED';
      } else if (
        inv.status === 'INACTIVE' ||
        section.sectionStatus !== 'ACTIVE' ||
        seat.seatStatus !== 'ACTIVE'
      ) {
        status = 'INACTIVE';
      } else if (inv.status === 'HELD') {
        status = inv.holdExpiresAt && inv.holdExpiresAt > now ? 'HELD' : 'AVAILABLE';
      } else {
        status = 'AVAILABLE';
      }

      seatResponses.push({
        seatId: seat.seatId,
        rowName: seat.rowName,
        seatPosition: seat.seatPosition,
        gridRow: seat.gridRow,
        gridCol: seat.gridCol,
        status
      });
    }

    sectionResponses.push({
      sectionId: section.sectionId,
      sectionName: section.sectionName,
      price: priceBySectionId.get(section.sectionId) ?? null,
      seats: seatResponses
    });
  }

  return {
    showId: show.showId,
    auditoriumId: show.auditoriumId,
    sections: sectionResponses
  };
}
