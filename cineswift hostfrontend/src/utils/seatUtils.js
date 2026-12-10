// Row-and-Column Seat Grid & Section Generator for CineSwift Theater Host Portal
// Authoritative Backend Specification:
// Auditorium -> Section -> Physical Seat
// Sections: sectionId, auditoriumId, sectionName, sectionStatus ('ACTIVE' | 'INACTIVE')
// Physical Seats: seatId, sectionId, rowName, seatPosition, gridRow, gridCol, seatStatus ('ACTIVE' | 'INACTIVE')

export function getRowLetter(rowIndex) {
  return String.fromCharCode(65 + (rowIndex % 26));
}

export function getDefaultSections(auditoriumId = 'audi-1', rows = 8) {
  const r = Math.max(1, Number(rows) || 8);
  if (r <= 3) {
    return [
      {
        sectionId: `sec-${auditoriumId}-1`,
        auditoriumId,
        sectionName: 'VIP Recliner',
        startRow: 0,
        endRow: 0,
        sectionStatus: 'ACTIVE',
      },
      {
        sectionId: `sec-${auditoriumId}-2`,
        auditoriumId,
        sectionName: 'Executive',
        startRow: 1,
        endRow: r - 1,
        sectionStatus: 'ACTIVE',
      },
    ];
  }

  const vipEnd = Math.min(1, Math.floor(r * 0.25));
  const execEnd = Math.min(r - 2, Math.floor(r * 0.65));

  return [
    {
      sectionId: `sec-${auditoriumId}-1`,
      auditoriumId,
      sectionName: 'VIP Recliner',
      startRow: 0,
      endRow: vipEnd,
      sectionStatus: 'ACTIVE',
    },
    {
      sectionId: `sec-${auditoriumId}-2`,
      auditoriumId,
      sectionName: 'Executive',
      startRow: vipEnd + 1,
      endRow: execEnd,
      sectionStatus: 'ACTIVE',
    },
    {
      sectionId: `sec-${auditoriumId}-3`,
      auditoriumId,
      sectionName: 'Balcony',
      startRow: execEnd + 1,
      endRow: r - 1,
      sectionStatus: 'ACTIVE',
    },
  ];
}

export function generateGridSeats(rows = 8, columns = 12, existingSeats = [], sections = null, auditoriumId = 'audi-1') {
  const existingMap = new Map();
  if (Array.isArray(existingSeats)) {
    existingSeats.forEach((s) => {
      const key = s.seatId || s.id || `${s.rowName}${s.seatPosition}`;
      existingMap.set(key, s.seatStatus || s.status);
    });
  }

  const validRows = Math.max(1, Math.min(26, Number(rows) || 8));
  const validCols = Math.max(1, Math.min(30, Number(columns) || 12));

  // If sections is explicitly passed as an array (including empty []), respect it!
  const activeSections = Array.isArray(sections) ? sections : [];
  if (activeSections.length === 0) {
    return [];
  }

  const sectionStatusMap = new Map();
  activeSections.forEach((sec) => sectionStatusMap.set(sec.sectionId, sec.sectionStatus));

  const seats = [];

  for (let r = 0; r < validRows; r++) {
    const rowName = getRowLetter(r);
    // Find section covering row r
    const matchingSec = activeSections.find((sec) => r >= sec.startRow && r <= sec.endRow);
    if (!matchingSec) {
      // Row not covered by any defined section
      continue;
    }
    const sectionId = matchingSec.sectionId;
    const isSectionInactive = sectionStatusMap.get(sectionId) === 'INACTIVE';

    for (let c = 0; c < validCols; c++) {
      const seatPosition = c + 1;
      const id = `${rowName}${seatPosition}`;
      const prevStatus = existingMap.get(id);

      // If parent section is inactive, seat is forced INACTIVE. Otherwise use individual status.
      let seatStatus = 'ACTIVE';
      if (isSectionInactive || prevStatus === 'INACTIVE' || prevStatus === 'MAINTENANCE BLOCKED') {
        seatStatus = 'INACTIVE';
      }

      seats.push({
        id,
        seatId: id,
        label: id,
        sectionId,
        sectionName: matchingSec.sectionName || 'Standard',
        rowName,
        seatPosition,
        gridRow: r,
        gridCol: c,
        status: seatStatus,
        seatStatus,
      });
    }
  }

  return seats;
}

// Backward-compatibility bridge
export function distributeSeatCapacity(totalCapacity) {
  const cap = Math.max(12, Number(totalCapacity) || 96);
  const rows = 8;
  const columns = Math.ceil(cap / rows);
  return {
    rows,
    columns,
    total: rows * columns,
    platinum: Math.round(cap * 0.2),
    gold: Math.round(cap * 0.4),
    silver: cap - Math.round(cap * 0.2) - Math.round(cap * 0.4),
  };
}

export function generateDynamicSeats(platCount, goldCount, silverCount, existingSeats = []) {
  const total = (Number(platCount) || 16) + (Number(goldCount) || 24) + (Number(silverCount) || 24);
  const rows = 8;
  const cols = Math.max(8, Math.ceil(total / rows));
  return generateGridSeats(rows, cols, existingSeats);
}
