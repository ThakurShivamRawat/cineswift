import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  ArrowLeft,
  Clock,
  Pencil,
  Sparkles,
  Check,
  Lock,
  Armchair,
  ShieldCheck,
  CreditCard,
} from 'lucide-react';
import api from '../services/api';

const REDIS_HOLD_DURATION_SECONDS = 599; // Starts live lock countdown at 09:59 (10:00 TTL window)

function formatCountdown(seconds) {
  const safe = Math.max(0, Number(seconds) || 0);
  const mins = String(Math.floor(safe / 60)).padStart(2, '0');
  const secs = String(safe % 60).padStart(2, '0');
  return `${mins}:${secs}`;
}

function summarizeSeatGroups(seatObjects) {
  const groups = new Map();
  seatObjects.forEach((seat) => {
    const key = `${seat.tierKey}-${seat.price}`;
    if (!groups.has(key)) {
      groups.set(key, {
        tierKey: seat.tierKey,
        tierTitle: seat.tierTitle,
        price: seat.price,
        ids: [],
      });
    }
    groups.get(key).ids.push(seat.id);
  });
  return Array.from(groups.values());
}

/**
 * Split seats in a row into blocks to preserve physical aisle gaps
 */
function splitIntoAisleBlocks(seatsInRow) {
  if (!seatsInRow || seatsInRow.length === 0) return [];
  const sorted = [...seatsInRow].sort(
    (a, b) => (a.gridCol ?? a.seatPosition) - (b.gridCol ?? b.seatPosition)
  );
  const blocks = [];
  let currentBlock = [];
  for (let i = 0; i < sorted.length; i++) {
    const seat = sorted[i];
    if (currentBlock.length > 0) {
      const prev = currentBlock[currentBlock.length - 1];
      const prevCol = prev.gridCol !== undefined ? prev.gridCol : prev.seatPosition;
      const currCol = seat.gridCol !== undefined ? seat.gridCol : seat.seatPosition;
      if (currCol > prevCol + 1) {
        blocks.push(currentBlock);
        currentBlock = [];
      }
    }
    currentBlock.push(seat);
  }
  if (currentBlock.length > 0) {
    blocks.push(currentBlock);
  }
  return blocks;
}

/**
 * Live Auditorium Seat Layout & Redis Atomic Lock Engine
 * Bound strictly to GET /api/shows/{id}/inventory and POST /api/shows/{id}/holds
 */
export default function SeatLayoutModal({
  context,
  selectedCity = 'Gwalior',
  isPaused = false,
  onBackToShowtimes,
  onRequireAuth,
  onShowToast,
  onProceedToCheckout,
}) {
  const [targetSeatCount, setTargetSeatCount] = useState(
    context?.seatCount || 2
  );
  const [isTicketCountOpen, setIsTicketCountOpen] = useState(false);
  const [selectedSeatIds, setSelectedSeatIds] = useState([]);
  const [lockTimeRemaining, setLockTimeRemaining] = useState(
    REDIS_HOLD_DURATION_SECONDS
  );
  const [realInventory, setRealInventory] = useState(null);
  const [loadingInventory, setLoadingInventory] = useState(true);
  const [activeHoldId, setActiveHoldId] = useState(null);
  const [isHoldingSeats, setIsHoldingSeats] = useState(false);

  const ticketDropdownRef = useRef(null);
  const prevSelectedCountRef = useRef(0);

  const showId = context?.showtime?.showId || context?.showId || context?.showtime?.id;

  // Fetch real inventory from Spring Boot backend
  useEffect(() => {
    let isMounted = true;
    if (showId) {
      setLoadingInventory(true);
      api.shows
        .getShowInventory(showId)
        .then((data) => {
          if (isMounted) {
            setRealInventory(data);
          }
        })
        .catch((err) => {
          console.error('Failed to load show inventory:', err);
          if (isMounted) setRealInventory(null);
        })
        .finally(() => {
          if (isMounted) setLoadingInventory(false);
        });
    } else {
      setRealInventory(null);
      setLoadingInventory(false);
    }
    return () => {
      isMounted = false;
    };
  }, [showId]);

  // Sync context changes when entering a fresh showtime
  useEffect(() => {
    setTargetSeatCount(context?.seatCount || 2);
    setSelectedSeatIds([]);
    setLockTimeRemaining(REDIS_HOLD_DURATION_SECONDS);
    setActiveHoldId(null);
    prevSelectedCountRef.current = 0;
  }, [
    context?.movie?.id,
    context?.cinema?.id,
    context?.date?.isoDate,
    context?.showtime?.time,
    context?.seatCount,
  ]);

  // Close ticket count dropdown on outside click or Escape
  useEffect(() => {
    const handleOutside = (e) => {
      if (
        ticketDropdownRef.current &&
        !ticketDropdownRef.current.contains(e.target)
      ) {
        setIsTicketCountOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (isPaused) return;
      if (e.key === 'Escape') {
        if (isTicketCountOpen) {
          setIsTicketCountOpen(false);
        } else if (onBackToShowtimes) {
          onBackToShowtimes();
        }
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [isPaused, isTicketCountOpen, onBackToShowtimes]);

  // Reset or start 10-minute hold countdown when selected seats transition
  useEffect(() => {
    const prevCount = prevSelectedCountRef.current;
    const currCount = selectedSeatIds.length;
    if (prevCount === 0 && currCount > 0) {
      setLockTimeRemaining(REDIS_HOLD_DURATION_SECONDS);
    } else if (currCount === 0) {
      setLockTimeRemaining(REDIS_HOLD_DURATION_SECONDS);
    }
    prevSelectedCountRef.current = currCount;
  }, [selectedSeatIds.length]);

  // Live 1-second interval while seats are held
  useEffect(() => {
    if (selectedSeatIds.length === 0) return undefined;

    const timer = setInterval(() => {
      setLockTimeRemaining((prev) => {
        if (prev <= 1) {
          return 0;
        }
        return prev - 1;
      });
    }, 1000);

    return () => clearInterval(timer);
  }, [selectedSeatIds.length]);

  // Handle hold expiry cleanly
  useEffect(() => {
    if (lockTimeRemaining === 0 && selectedSeatIds.length > 0) {
      setSelectedSeatIds([]);
      setActiveHoldId(null);
      setLockTimeRemaining(REDIS_HOLD_DURATION_SECONDS);
      if (onShowToast) {
        onShowToast(
          'Seat hold expired! Please re-select your seats.',
          'error'
        );
      }
    }
  }, [lockTimeRemaining, selectedSeatIds.length, onShowToast]);

  const handleReleaseHold = async () => {
    if (activeHoldId && showId) {
      try {
        await api.bookings.releaseHold(showId, activeHoldId);
      } catch (e) {
        console.warn('Failed to release backend hold:', e);
      }
    }
    setActiveHoldId(null);
    setSelectedSeatIds([]);
    setLockTimeRemaining(REDIS_HOLD_DURATION_SECONDS);
    if (onShowToast) {
      onShowToast('Seat hold released.', 'info');
    }
  };

  // Derive real tier sections and flat seats map directly from backend inventory
  const { tierSections, allSeatsMap } = useMemo(() => {
    if (!realInventory || !Array.isArray(realInventory.sections)) {
      return { tierSections: [], allSeatsMap: {} };
    }

    const seatsMap = {};
    const sections = realInventory.sections.map((sec, secIdx) => {
      const price = Number(sec.price) || 0;
      const isRecliner = String(sec.sectionName || '').toUpperCase().includes('RECLINER');

      // Group seats by rowName
      const rowsMap = new Map();
      (sec.seats || []).forEach((st) => {
        const row = st.rowName || 'A';
        if (!rowsMap.has(row)) {
          rowsMap.set(row, []);
        }
        rowsMap.get(row).push(st);
      });

      // Sort rows by gridRow or alphabetical rowName
      const sortedRowNames = Array.from(rowsMap.keys()).sort((a, b) => {
        const firstA = rowsMap.get(a)[0];
        const firstB = rowsMap.get(b)[0];
        const rowNumA = firstA?.gridRow ?? a.charCodeAt(0);
        const rowNumB = firstB?.gridRow ?? b.charCodeAt(0);
        return rowNumA - rowNumB;
      });

      const rows = sortedRowNames.map((rowLetter, rowOffset) => {
        const rawSeats = rowsMap.get(rowLetter) || [];
        const blockList = splitIntoAisleBlocks(rawSeats);

        const blocks = blockList.map((blk) =>
          blk.map((st) => {
            let seatStatus = 'available';
            const upperStatus = String(st.status || '').toUpperCase();
            if (upperStatus === 'BOOKED') {
              seatStatus = 'booked';
            } else if (upperStatus === 'HELD') {
              seatStatus = 'locked';
            } else if (upperStatus === 'INACTIVE') {
              seatStatus = 'booked'; // Inactive maintenance slot
            }

            const seatIdStr = `${rowLetter}${st.seatPosition}`;
            const seatObj = {
              id: seatIdStr,
              realSeatId: st.seatId,
              seatId: st.seatId,
              row: rowLetter,
              number: st.seatPosition,
              gridRow: st.gridRow,
              gridCol: st.gridCol,
              sortOrder: secIdx * 1000 + rowOffset * 100 + st.seatPosition,
              tierKey: sec.sectionName,
              tierTitle: sec.sectionName,
              price,
              isRecliner,
              status: seatStatus,
            };
            seatsMap[seatIdStr] = seatObj;
            return seatObj;
          })
        );

        return {
          rowLetter,
          blocks,
        };
      });

      return {
        key: sec.sectionName || `SECTION-${sec.sectionId}`,
        displayTitle: sec.sectionName || `Section ${sec.sectionId}`,
        subtitle: isRecliner ? 'Luxury Motorized Recliners • Extra Legroom' : 'Standard Cinema Seating',
        price,
        isRecliner,
        rows,
      };
    });

    return { tierSections: sections, allSeatsMap: seatsMap };
  }, [realInventory]);

  const selectedSeatObjects = useMemo(() => {
    return selectedSeatIds
      .map((id) => allSeatsMap[id])
      .filter(Boolean)
      .sort((a, b) => a.sortOrder - b.sortOrder);
  }, [selectedSeatIds, allSeatsMap]);

  const pricing = useMemo(() => {
    const totalAmount = selectedSeatObjects.reduce(
      (sum, seat) => sum + seat.price,
      0
    );
    return {
      ticketsSubtotal: totalAmount,
      totalAmount,
      totalPayable: totalAmount,
    };
  }, [selectedSeatObjects]);

  const seatGroups = useMemo(
    () => summarizeSeatGroups(selectedSeatObjects),
    [selectedSeatObjects]
  );

  if (!context) return null;

  const { movie, cinema, date, showtime, language, format } = context;
  const screenFormatLabel = String(
    showtime?.format || format || '2D'
  ).toUpperCase();
  const formattedDate = date
    ? `${date.dayName} ${date.dateNum} ${date.monthName}`
    : '';

  const handleSeatClick = (seat) => {
    if (seat.status === 'booked') return;

    if (seat.status === 'locked') {
      if (onShowToast) {
        onShowToast(
          `Seat ${seat.id} is temporarily held by another customer`,
          'info'
        );
      }
      return;
    }

    setSelectedSeatIds((prev) => {
      if (prev.includes(seat.id)) {
        return prev.filter((id) => id !== seat.id);
      }
      if (prev.length < targetSeatCount) {
        return [...prev, seat.id];
      }
      if (targetSeatCount <= 1) {
        return [seat.id];
      }
      return [...prev.slice(-(targetSeatCount - 1)), seat.id];
    });
  };

  const handleTargetSeatCountChange = (newCount) => {
    setTargetSeatCount(newCount);
    setSelectedSeatIds((prev) =>
      prev.length > newCount ? prev.slice(0, newCount) : prev
    );
    setIsTicketCountOpen(false);
  };

  const handleProceedClick = async () => {
    if (selectedSeatObjects.length === 0 || isHoldingSeats) return;
    if (!api.getToken()) {
      if (onRequireAuth) {
        onRequireAuth();
      } else if (onShowToast) {
        onShowToast('Please sign in to hold seats and continue checkout', 'info');
      }
      return;
    }
    setIsHoldingSeats(true);

    try {
      const seatIdsToHold = selectedSeatObjects.map((s) => s.realSeatId || s.seatId);
      const targetShowId = showId || context?.showtime?.showId || context?.showId || context?.showtime?.id;
      const holdResp = await api.bookings.createHold(targetShowId, seatIdsToHold);
      const holdId =
        holdResp?.holdId ||
        (typeof crypto !== 'undefined' && crypto.randomUUID
          ? crypto.randomUUID()
          : `HLD-${Date.now()}`);
      setActiveHoldId(holdId);

      const bookingDraft = {
        showId: targetShowId,
        holdId,
        movieId: movie.id,
        movieTitle: movie.title,
        certification: movie.certification,
        posterImage: movie.posterImage,
        cinemaId: cinema.id,
        cinemaName: cinema.name,
        cinemaAddress: cinema.address,
        city: selectedCity,
        dateIso: date.isoDate,
        dateLabel: date.label,
        showtimeTime: showtime.time,
        showtimeFormat: showtime.format || format,
        language,
        format: showtime.format || format,
        selectedSeats: selectedSeatObjects.map((s) => ({
          id: s.id,
          realSeatId: s.realSeatId,
          row: s.row,
          number: s.number,
          tierKey: s.tierKey,
          tierTitle: s.tierTitle,
          price: s.price,
        })),
        seatIds: seatIdsToHold,
        seatCount: selectedSeatObjects.length,
        ticketsSubtotal: pricing.totalAmount,
        totalAmount: pricing.totalAmount,
        totalPayable: pricing.totalAmount,
        lockTimeRemaining,
        lockedAtIso: new Date().toISOString(),
      };

      if (onProceedToCheckout) {
        onProceedToCheckout(bookingDraft);
      }
    } catch (err) {
      if (onShowToast) {
        onShowToast(
          err.message || 'Failed to hold selected seats. Please try another seat.',
          'error'
        );
      }
    } finally {
      setIsHoldingSeats(false);
    }
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Select seats for ${movie.title}`}
      className="fixed inset-0 z-50 bg-[#0A0D14] text-slate-100 flex flex-col"
    >
      {/* Top Auditorium Header */}
      <header className="bg-[#0F1420] border-b border-white/10 shrink-0">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 py-2.5 flex flex-col md:flex-row md:items-center md:justify-between gap-2.5">
          {/* Left: Back Button + Movie & Showtime Metadata */}
          <div className="flex items-start sm:items-center gap-3 sm:gap-5 min-w-0">
            <button
              type="button"
              onClick={() => onBackToShowtimes && onBackToShowtimes()}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-xs sm:text-sm font-semibold text-slate-200 hover:text-white transition-colors shrink-0 cursor-pointer"
            >
              <ArrowLeft className="w-4 h-4" />
              <span>Back to Showtimes</span>
            </button>

            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-base sm:text-lg lg:text-xl font-extrabold text-white truncate">
                  {movie.title}
                </h1>
                <span className="px-2 py-0.5 rounded bg-white/10 border border-white/20 text-[10px] font-bold text-slate-200">
                  {movie.certification}
                </span>
                <span className="px-2 py-0.5 rounded bg-rose-500/15 border border-rose-500/30 text-[10px] font-bold text-rose-300 uppercase">
                  {screenFormatLabel}
                </span>
              </div>

              <p className="text-xs text-slate-400 truncate">
                {cinema.name} • {formattedDate} •{' '}
                <span className="text-slate-200 font-semibold">
                  {showtime.time}
                </span>
              </p>
            </div>
          </div>

          {/* Right: Live Lock Countdown & Ticket Count Selector */}
          <div className="flex items-center gap-3 shrink-0 self-end md:self-center">
            {selectedSeatIds.length > 0 ? (
              <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-xl bg-rose-500/15 border border-rose-500/30 text-rose-300 text-xs font-bold">
                <Clock className="w-4 h-4 animate-spin" />
                <span>Locked: {formatCountdown(lockTimeRemaining)}</span>
                <button
                  type="button"
                  onClick={handleReleaseHold}
                  aria-label="Release Hold"
                  className="px-2.5 py-1 rounded-lg bg-rose-500/20 hover:bg-rose-500/30 border border-rose-500/40 text-[11px] font-semibold text-rose-200 hover:text-white transition-all cursor-pointer"
                >
                  Release
                </button>
              </div>
            ) : (
              <div className="hidden sm:inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-white/5 border border-white/10 text-xs text-slate-400">
                <ShieldCheck className="w-3.5 h-3.5 text-emerald-400" />
                <span>Select seats for 10-min instant hold</span>
              </div>
            )}

            {/* Interactive 1-10 Ticket Count Switcher */}
            <div className="relative" ref={ticketDropdownRef}>
              <button
                type="button"
                onClick={() => setIsTicketCountOpen((prev) => !prev)}
                aria-expanded={isTicketCountOpen}
                aria-label="Change ticket count"
                className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl bg-[#161D2F] hover:bg-[#1E263D] border border-white/15 text-xs sm:text-sm font-bold text-white transition-all cursor-pointer"
              >
                <span>
                  {targetSeatCount}{' '}
                  {targetSeatCount === 1 ? 'Ticket' : 'Tickets'}
                </span>
                <Pencil className="w-3.5 h-3.5 text-rose-400" />
              </button>

              {isTicketCountOpen && (
                <div className="absolute right-0 mt-2 w-64 rounded-2xl bg-[#0F1420] border border-white/15 shadow-2xl shadow-black/90 p-3.5 space-y-2.5 z-40">
                  <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                    Adjust Ticket Count
                  </div>
                  <div className="grid grid-cols-5 gap-1.5">
                    {Array.from({ length: 10 }, (_, idx) => idx + 1).map(
                      (num) => {
                        const active = num === targetSeatCount;
                        return (
                          <button
                            key={num}
                            type="button"
                            onClick={() => handleTargetSeatCountChange(num)}
                            aria-pressed={active}
                            aria-label={`Select ${num} tickets`}
                            className={`h-9 rounded-lg text-xs font-bold transition-all cursor-pointer ${
                              active
                                ? 'bg-rose-500 text-white shadow-md shadow-rose-500/30'
                                : 'bg-white/5 hover:bg-white/10 text-slate-300 border border-white/10'
                            }`}
                          >
                            {num}
                          </button>
                        );
                      }
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>

        {/* Auditorium Legend Strip */}
        <div className="bg-[#0B0F19] border-t border-white/5 px-4 sm:px-8 py-1.5">
          <div className="max-w-[1440px] mx-auto flex flex-wrap items-center justify-center sm:justify-between gap-4 text-[11px] font-semibold text-slate-300">
            <div className="flex flex-wrap items-center gap-4 sm:gap-6">
              <span className="inline-flex items-center gap-2">
                <span className="w-4 h-4 rounded-md border border-emerald-500/55 bg-[#121927]" />
                <span>Available</span>
              </span>
              <span className="inline-flex items-center gap-2">
                <span className="w-4 h-4 rounded-md bg-gradient-to-br from-rose-500 to-indigo-600 border border-rose-400" />
                <span>Selected</span>
              </span>
              <span className="inline-flex items-center gap-2">
                <span className="w-4 h-4 rounded-md border border-amber-500/60 bg-amber-500/15" />
                <span>Locked by Another User</span>
              </span>
              <span className="inline-flex items-center gap-2">
                <span className="w-4 h-4 rounded-md bg-slate-800/80 border border-slate-700/40" />
                <span>Sold Out</span>
              </span>
            </div>

            <span className="hidden md:inline-flex items-center gap-1.5 text-slate-400">
              <Lock className="w-3.5 h-3.5 text-rose-400" />
              <span>Real-time atomic seat reservation active</span>
            </span>
          </div>
        </div>
      </header>

      {/* Scrollable Interactive Auditorium Canvas */}
      <div
        data-seat-canvas="true"
        className="flex-1 overflow-y-auto overflow-x-auto py-3 px-4 sm:px-8 flex flex-col"
      >
        <div className="min-w-[660px] max-w-4xl w-full mx-auto my-auto space-y-4 pb-2">
          {loadingInventory ? (
            <div className="py-20 text-center space-y-3">
              <div className="w-8 h-8 border-2 border-rose-500 border-t-transparent rounded-full animate-spin mx-auto" />
              <p className="text-sm text-slate-400">Loading live seat layout &amp; pricing...</p>
            </div>
          ) : tierSections.length === 0 ? (
            <div className="py-20 text-center space-y-3">
              <Armchair className="w-12 h-12 text-slate-600 mx-auto" />
              <p className="text-sm font-bold text-slate-300">No Seating Configured</p>
              <p className="text-xs text-slate-500">
                Seating and pricing are not yet configured for this show.
              </p>
            </div>
          ) : (
            tierSections.map((section) => (
              <section
                key={section.key}
                aria-label={`${section.displayTitle} ₹${section.price}`}
                className="space-y-1.5"
              >
                {/* Tier Price Header */}
                <div className="flex items-center justify-between border-b border-white/10 pb-1">
                  <div className="flex items-center gap-2">
                    {section.isRecliner && (
                      <Armchair className="w-3.5 h-3.5 text-amber-400" />
                    )}
                    <h2 className="text-[11px] sm:text-xs font-extrabold uppercase tracking-wider text-slate-200">
                      {section.displayTitle} — ₹{section.price}
                    </h2>
                  </div>
                  <span className="text-[10px] sm:text-[11px] text-slate-400">
                    {section.subtitle}
                  </span>
                </div>

                {/* Seat Rows inside Tier */}
                <div className="space-y-1.5 flex flex-col items-center">
                  {section.rows.map((row) => (
                    <div
                      key={row.rowLetter}
                      className="flex items-center gap-4 sm:gap-5"
                    >
                      {/* Left Row Label */}
                      <span className="w-5 text-[11px] font-bold text-slate-500 text-right select-none">
                        {row.rowLetter}
                      </span>

                      {/* Seat Blocks Split by Aisles */}
                      <div className="flex items-center gap-5 sm:gap-8">
                        {row.blocks.map((blockSeats, blockIdx) => (
                          <div
                            key={`${row.rowLetter}-blk-${blockIdx}`}
                            className="flex items-center gap-1.5"
                          >
                            {blockSeats.map((seat) => {
                              const isSelected = selectedSeatIds.includes(
                                seat.id
                              );
                              const effectiveStatus = isSelected
                                ? 'selected'
                                : seat.status;

                              const sizeClasses = seat.isRecliner
                                ? 'w-9 h-7 sm:w-10 sm:h-8 text-[11px] rounded-lg'
                                : 'w-6 h-6 sm:w-7 sm:h-7 text-[10px] rounded-md';

                              let stateClasses =
                                'border-emerald-500/45 bg-[#121927] text-slate-200 hover:border-rose-400 hover:scale-105 cursor-pointer';
                              if (effectiveStatus === 'selected') {
                                stateClasses =
                                  'bg-gradient-to-br from-rose-500 to-indigo-600 border-rose-400 text-white shadow-lg shadow-rose-500/30 scale-105 cursor-pointer';
                              } else if (effectiveStatus === 'locked') {
                                stateClasses =
                                  'border-amber-500/60 bg-amber-500/15 text-amber-300 animate-pulse cursor-not-allowed';
                              } else if (effectiveStatus === 'booked') {
                                stateClasses =
                                  'bg-slate-800/70 border-slate-700/40 text-slate-600 cursor-not-allowed';
                              }

                              const statusTitle =
                                effectiveStatus === 'locked'
                                  ? 'Temporarily held by another user'
                                  : effectiveStatus === 'booked'
                                    ? 'Sold Out'
                                    : effectiveStatus === 'selected'
                                      ? `${seat.id} • Selected (${seat.tierTitle} ₹${seat.price})`
                                      : `${seat.id} • ${seat.tierTitle} ₹${seat.price}`;

                              return (
                                <button
                                  key={seat.id}
                                  type="button"
                                  disabled={effectiveStatus === 'booked'}
                                  aria-disabled={
                                    effectiveStatus === 'locked' ||
                                    effectiveStatus === 'booked'
                                  }
                                  aria-pressed={isSelected}
                                  aria-label={statusTitle}
                                  title={statusTitle}
                                  data-seat-id={seat.id}
                                  data-seat-status={effectiveStatus}
                                  data-seat-tier={seat.tierKey}
                                  onClick={() => handleSeatClick(seat)}
                                  className={`${sizeClasses} border font-bold flex items-center justify-center transition-all select-none ${stateClasses}`}
                                >
                                  {effectiveStatus === 'selected' ? (
                                    <span className="font-extrabold">
                                      {seat.number}
                                    </span>
                                  ) : effectiveStatus === 'locked' ? (
                                    <Lock className="w-3 h-3" />
                                  ) : (
                                    <span>{seat.number}</span>
                                  )}
                                </button>
                              );
                            })}
                          </div>
                        ))}
                      </div>

                      {/* Right Row Label */}
                      <span className="w-5 text-xs font-bold text-slate-500 text-left select-none">
                        {row.rowLetter}
                      </span>
                    </div>
                  ))}
                </div>
              </section>
            ))
          )}

          {/* Curved 3D-Style Cinema Screen Indicator */}
          <div className="pt-3 pb-1 flex flex-col items-center justify-center space-y-1.5">
            <div className="w-full max-w-lg relative">
              <div className="h-3.5 border-t-4 border-indigo-400/80 rounded-t-[100%] shadow-[0_-10px_25px_rgba(99,102,241,0.35)] bg-gradient-to-b from-indigo-500/20 to-transparent" />
            </div>
            <div className="flex flex-col items-center gap-1 text-center">
              <p className="text-[10px] sm:text-[11px] font-extrabold tracking-[0.22em] text-slate-400 uppercase">
                SCREEN THIS WAY — ALL EYES HERE PLEASE
              </p>
              <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-indigo-500/10 border border-indigo-500/30 text-[10px] font-bold tracking-wider text-indigo-300 uppercase">
                <Sparkles className="w-3 h-3 text-indigo-400" />
                <span>{screenFormatLabel}</span>
              </span>
            </div>
          </div>
        </div>
      </div>

      {/* Sticky Bottom Checkout Bar */}
      <footer className="bg-[#0F1420] border-t border-white/15 shrink-0 shadow-[0_-10px_40px_rgba(0,0,0,0.65)]">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 py-3 flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3">
          {/* Left: Selected Seat Summary */}
          <div className="space-y-1 min-w-0">
            {selectedSeatObjects.length > 0 ? (
              <>
                <div className="flex flex-wrap items-center gap-2 text-sm font-extrabold text-white">
                  <span className="inline-flex items-center gap-1.5 text-rose-400">
                    <Check className="w-4 h-4" />
                    Selected ({selectedSeatObjects.length}/{targetSeatCount}):
                  </span>
                  <span>
                    {selectedSeatObjects.map((s) => s.id).join(', ')}
                  </span>
                </div>
                <div className="flex flex-wrap items-center gap-2 text-xs text-slate-400">
                  {seatGroups.map((grp, idx) => (
                    <span key={`${grp.tierKey}-${grp.price}`}>
                      {idx > 0 && ' • '}
                      {grp.ids.join(', ')} ({grp.tierKey} • ₹{grp.price} each)
                    </span>
                  ))}
                </div>
              </>
            ) : (
              <div className="text-xs sm:text-sm font-semibold text-slate-400">
                Tap any available seat above to lock up to {targetSeatCount}{' '}
                {targetSeatCount === 1 ? 'seat' : 'seats'}
              </div>
            )}
          </div>

          {/* Right: Live Price Breakdown & CTA */}
          <div className="flex flex-col sm:flex-row sm:items-center gap-4 sm:gap-6 shrink-0">
            {selectedSeatObjects.length > 0 && (
              <div className="flex flex-wrap items-center gap-4 sm:gap-5 text-xs">
                <div>
                  <div className="text-slate-400">Total Amount</div>
                  <div className="text-base font-extrabold text-emerald-400">
                    ₹{pricing.totalAmount}
                  </div>
                </div>
              </div>
            )}

            <button
              type="button"
              disabled={selectedSeatObjects.length === 0 || isHoldingSeats}
              onClick={handleProceedClick}
              className={`px-6 py-3.5 rounded-2xl font-bold text-sm flex items-center justify-center gap-2 transition-all shrink-0 ${
                selectedSeatObjects.length === 0 || isHoldingSeats
                  ? 'bg-white/10 text-slate-500 cursor-not-allowed'
                  : 'bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600 hover:opacity-95 text-white shadow-xl shadow-rose-500/25 cursor-pointer'
              }`}
            >
              <CreditCard className="w-4 h-4" />
              <span>
                {isHoldingSeats
                  ? 'Holding Seats...'
                  : selectedSeatObjects.length === 0
                    ? `Select ${targetSeatCount} ${targetSeatCount === 1 ? 'Seat' : 'Seats'} to Proceed`
                    : `Proceed to Pay ₹${pricing.totalAmount}`}
              </span>
            </button>
          </div>
        </div>
      </footer>
    </div>
  );
}