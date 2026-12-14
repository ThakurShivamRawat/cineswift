import React, { useState, useEffect, useMemo, useCallback } from 'react';
import {
  QrCode,
  Activity,
  CheckCircle2,
  AlertTriangle,
  XCircle,
  Scan,
  ShieldCheck,
  RotateCcw,
  Grid,
  X,
  Layers,
  Sparkles,
  Armchair,
  RefreshCw,
} from 'lucide-react';
import { hostScheduleApi, hostOccupancyApi } from '../services/api';
import { getRowLetter } from '../utils/seatUtils';

export default function OccupancyModule({
  selectedVenueId,
  venues = [],
  showToast,
}) {
  const activeVenuesList = Array.isArray(venues) ? venues : [];
  const currentVenue = useMemo(() => {
    return (
      activeVenuesList.find((v) => String(v.id) === String(selectedVenueId)) ||
      activeVenuesList[0] ||
      null
    );
  }, [activeVenuesList, selectedVenueId]);

  // Shows, Inventory & Authoritative Occupancy state
  const [shows, setShows] = useState([]);
  const [showInventories, setShowInventories] = useState({}); // { [showId]: ShowInventoryResponse }
  const [showOccupancies, setShowOccupancies] = useState({}); // { [showId]: ShowOccupancyResponse }
  const [loading, setLoading] = useState(false);
  const [refreshing, setRefreshing] = useState(false);

  // Checked-in registry { [ticketNumber]: timestamp }
  const [checkedInMap, setCheckedInMap] = useState(() => {
    try {
      const stored = localStorage.getItem('cineswift_checked_in_tickets');
      if (stored) return JSON.parse(stored);
    } catch {}
    return {};
  });

  // Scan audit log history
  const [scanHistory, setScanHistory] = useState(() => {
    try {
      const stored = localStorage.getItem('cineswift_gate_scan_history');
      if (stored) {
        const parsed = JSON.parse(stored);
        if (Array.isArray(parsed)) {
          return parsed.filter(
            (s) => s && s.ticketNumber && (s.bookingRef || s.bookingReference)
          );
        }
      }
    } catch {}
    return [];
  });

  // FIX 6: Empty initial ticketInput (zero hardcoded mock ticket)
  const [ticketInput, setTicketInput] = useState('');
  const [scanResult, setScanResult] = useState(null);

  // Inspector modal state for live seat grid of a show
  const [inspectingShow, setInspectingShow] = useState(null);

  // Load real scheduled shows and their inventories from backend
  useEffect(() => {
    if (!currentVenue) {
      setShows([]);
      setShowInventories({});
      return;
    }

    const theatreId = currentVenue.theatreId || currentVenue.id;
    if (!theatreId || isNaN(Number(theatreId))) {
      setShows([]);
      setShowInventories({});
      return;
    }

    let isMounted = true;
    setLoading(true);

    async function loadShowsAndInventory() {
      try {
        const scheds = await hostScheduleApi.getSchedulesByTheatre(theatreId);
        let allShows = [];
        if (Array.isArray(scheds) && scheds.length > 0) {
          const showPromises = scheds.map((sch) =>
            hostScheduleApi.getShowsBySchedule(sch.scheduleId).catch(() => [])
          );
          const showResults = await Promise.all(showPromises);
          allShows = showResults.flat().filter(Boolean);
        }

        const invMap = {};
        const occMap = {};
        if (allShows.length > 0) {
          const telemetryPromises = allShows.map(async (sh) => {
            try {
              const [invRes, occRes] = await Promise.allSettled([
                hostOccupancyApi.getShowInventory(sh.showId),
                hostOccupancyApi.getShowOccupancy(sh.showId),
              ]);
              if (invRes.status === 'fulfilled' && invRes.value) invMap[sh.showId] = invRes.value;
              if (occRes.status === 'fulfilled' && occRes.value) occMap[sh.showId] = occRes.value;
            } catch {
              // Ignore individual show telemetry error
            }
          });
          await Promise.all(telemetryPromises);
        }

        if (isMounted) {
          setShows(allShows);
          setShowInventories(invMap);
          setShowOccupancies(occMap);
          setLoading(false);
        }
      } catch {
        if (isMounted) setLoading(false);
      }
    }

    loadShowsAndInventory();

    return () => {
      isMounted = false;
    };
  }, [currentVenue]);

  const handleRefresh = useCallback(async () => {
    if (!currentVenue || refreshing) return;
    const theatreId = currentVenue.theatreId || currentVenue.id;
    if (!theatreId || isNaN(Number(theatreId))) return;

    setRefreshing(true);
    try {
      const scheds = await hostScheduleApi.getSchedulesByTheatre(theatreId).catch(() => []);
      let allShows = [];
      if (Array.isArray(scheds) && scheds.length > 0) {
        const showPromises = scheds.map((sch) =>
          hostScheduleApi.getShowsBySchedule(sch.scheduleId).catch(() => [])
        );
        const showResults = await Promise.all(showPromises);
        allShows = showResults.flat().filter(Boolean);
      }

      const invMap = {};
      const occMap = {};
      if (allShows.length > 0) {
        const telemetryPromises = allShows.map(async (sh) => {
          try {
            const [invRes, occRes] = await Promise.allSettled([
              hostOccupancyApi.getShowInventory(sh.showId),
              hostOccupancyApi.getShowOccupancy(sh.showId),
            ]);
            if (invRes.status === 'fulfilled' && invRes.value) invMap[sh.showId] = invRes.value;
            if (occRes.status === 'fulfilled' && occRes.value) occMap[sh.showId] = occRes.value;
          } catch {}
        });
        await Promise.all(telemetryPromises);
      }

      setShows(allShows);
      setShowInventories(invMap);
      setShowOccupancies(occMap);
    } finally {
      setRefreshing(false);
    }
  }, [currentVenue, refreshing]);

  useEffect(() => {
    const onFocus = () => {
      handleRefresh();
    };
    window.addEventListener('focus', onFocus);
    return () => window.removeEventListener('focus', onFocus);
  }, [handleRefresh]);

  // Verify ticket submission
  const handleVerifyTicket = async (e) => {
    if (e) e.preventDefault();
    const cleanCode = ticketInput.trim();
    if (!cleanCode) return;

    const scanTime = new Date().toLocaleTimeString();

    try {
      // 1. Try real backend verify endpoint: GET /api/tickets/{ticketNumber}/verify
      const verifyRes = await hostOccupancyApi.verifyTicket(cleanCode);

      if (verifyRes && verifyRes.valid) {
        if (verifyRes.ticketStatus === 'CANCELLED') {
          setScanResult({
            type: 'CANCELLED',
            ticketNumber: cleanCode,
            bookingReference: verifyRes.bookingReference || '—',
            data: verifyRes,
            message: 'This booking was cancelled / refunded. Entry denied.',
          });

          const entry = {
            id: `scan-${Date.now()}-${Math.random().toString(36).substr(2, 4)}`,
            timestamp: scanTime,
            ticketNumber: cleanCode,
            bookingRef: verifyRes.bookingReference || '—',
            seats: verifyRes.seatNumbers ? verifyRes.seatNumbers.join(', ') : '—',
            result: 'CANCELLED DENIED',
          };
          const nextHistory = [entry, ...scanHistory.slice(0, 19)];
          setScanHistory(nextHistory);
          showToast('Gate Alert: Ticket is CANCELLED! Entry denied', 'warning');
          return;
        }

        // DUPLICATE STATE
        if (checkedInMap[cleanCode.toUpperCase()]) {
          const previousTime = checkedInMap[cleanCode.toUpperCase()];
          setScanResult({
            type: 'DUPLICATE',
            ticketNumber: cleanCode,
            bookingReference: verifyRes.bookingReference || '—',
            data: verifyRes,
            firstScannedAt: previousTime,
          });

          const entry = {
            id: `scan-${Date.now()}-${Math.random().toString(36).substr(2, 4)}`,
            timestamp: scanTime,
            ticketNumber: cleanCode,
            bookingRef: verifyRes.bookingReference || '—',
            seats: verifyRes.seatNumbers ? verifyRes.seatNumbers.join(', ') : '—',
            result: 'DUPLICATE BLOCKED',
          };
          const nextHistory = [entry, ...scanHistory.slice(0, 19)];
          setScanHistory(nextHistory);
          showToast('Gate Alert: Ticket was already scanned! Duplicate entry blocked', 'warning');
          return;
        }

        // VALID ADMISSION
        const nextMap = {
          ...checkedInMap,
          [cleanCode.toUpperCase()]: scanTime,
        };
        setCheckedInMap(nextMap);

        setScanResult({
          type: 'VALID',
          ticketNumber: cleanCode,
          bookingReference: verifyRes.bookingReference || '—',
          data: verifyRes,
          scannedAt: scanTime,
        });

        const entry = {
          id: `scan-${Date.now()}-${Math.random().toString(36).substr(2, 4)}`,
          timestamp: scanTime,
          ticketNumber: cleanCode,
          bookingRef: verifyRes.bookingReference || '—',
          seats: verifyRes.seatNumbers ? verifyRes.seatNumbers.join(', ') : '—',
          result: 'VALID ADMISSION',
        };
        const nextHistory = [entry, ...scanHistory.slice(0, 19)];
        setScanHistory(nextHistory);
        showToast(`Turnstile Gate: Entry Granted for ${cleanCode}!`, 'success');
        return;
      }

      // If invalid
      setScanResult({
        type: 'INVALID',
        ticketNumber: cleanCode,
        message: 'Invalid or counterfeit QR payload. No booking record exists on CineSwift ledger.',
      });

      const entry = {
        id: `scan-${Date.now()}-${Math.random().toString(36).substr(2, 4)}`,
        timestamp: scanTime,
        ticketNumber: cleanCode,
        bookingRef: '—',
        seats: '—',
        result: 'INVALID REJECTED',
      };
      const nextHistory = [entry, ...scanHistory.slice(0, 19)];
      setScanHistory(nextHistory);
      showToast('Gate Alert: Invalid ticket! Entry rejected', 'error');
    } catch (err) {
      setScanResult({
        type: 'INVALID',
        ticketNumber: cleanCode,
        message: err.message || 'Ticket verification failed.',
      });

      const entry = {
        id: `scan-${Date.now()}-${Math.random().toString(36).substr(2, 4)}`,
        timestamp: scanTime,
        ticketNumber: cleanCode,
        bookingRef: '—',
        seats: '—',
        result: 'ERROR REJECTED',
      };
      const nextHistory = [entry, ...scanHistory.slice(0, 19)];
      setScanHistory(nextHistory);
      showToast(`Verification error: ${err.message}`, 'error');
    }
  };

  const handleResetScanner = () => {
    setTicketInput('');
    setScanResult(null);
  };

  const handleClearHistory = () => {
    setScanHistory([]);
    try {
      localStorage.removeItem('cineswift_gate_scan_history');
    } catch {}
    showToast('Gate scan history cleared', 'info');
  };

  if (!currentVenue) {
    return (
      <div className="p-12 text-center rounded-3xl bg-[#0F1420] border border-white/10 space-y-4">
        <QrCode className="w-16 h-16 text-slate-600 mx-auto" />
        <h2 className="text-xl font-bold text-white">No Theatre Facility Selected</h2>
        <p className="text-sm text-slate-400">
          Please select or register a cinema facility to view live inventory and scan tickets.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-6 animate-in fade-in duration-300">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-extrabold text-white flex items-center gap-2">
            <QrCode className="w-6 h-6 text-teal-400" />
            <span>Live Show Inventory &amp; Gate Turnstile QR Verification</span>
          </h1>
          <p className="text-xs text-slate-400 mt-1">
            Real-time seat state telemetry (`AVAILABLE`, `HELD`, `BOOKED`, `MAINTENANCE`) and gate turnstile ticket verification for{' '}
            <strong className="text-slate-200">{currentVenue.theatreName || currentVenue.name}</strong>.
          </p>
        </div>

        <button
          type="button"
          id="btn-occupancy-refresh-live"
          onClick={handleRefresh}
          disabled={refreshing}
          className="px-3.5 py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 hover:border-white/20 text-slate-300 hover:text-white font-semibold text-xs flex items-center gap-1.5 transition-all cursor-pointer shrink-0 disabled:opacity-50"
        >
          <RefreshCw className={`w-3.5 h-3.5 text-teal-400 ${refreshing ? 'animate-spin' : ''}`} />
          <span>{refreshing ? 'Refreshing...' : 'Refresh Live Data'}</span>
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Left: Backend-Authentic Live Show Inventory Breakdown */}
        <div className="lg:col-span-6 p-6 rounded-3xl bg-[#0F1420] border border-white/10 space-y-4 shadow-xl">
          <div className="flex items-center justify-between border-b border-white/10 pb-3">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-xl bg-teal-500/10 border border-teal-500/20 flex items-center justify-center text-teal-400">
                <Activity className="w-4 h-4 animate-pulse" />
              </div>
              <div>
                <h2 className="text-sm font-bold text-white">Live Show Inventory Status</h2>
                <p className="text-[11px] text-slate-400">
                  Real-time seat state telemetry across scheduled shows
                </p>
              </div>
            </div>
          </div>

          <div className="space-y-3 pt-1">
            {shows.length === 0 ? (
              <div className="py-12 text-center space-y-2 text-slate-400">
                <Activity className="w-10 h-10 mx-auto text-slate-600" />
                <p className="font-semibold text-sm text-slate-300">No scheduled shows found</p>
                <p className="text-xs">Schedule shows in the Showtimes tab to view live seat telemetry.</p>
              </div>
            ) : (
              shows.map((sh) => {
                const inv = showInventories[sh.showId];
                const occ = showOccupancies[sh.showId];
                let available = 0;
                let held = 0;
                let booked = 0;
                let maintenance = 0;
                let totalSeats = 0;

                if (occ) {
                  available = Number(occ.availableSeats) || 0;
                  held = Number(occ.heldSeats) || 0;
                  booked = Number(occ.bookedSeats) || 0;
                  maintenance = Number(occ.inactiveSeats) || 0;
                  totalSeats = Number(occ.totalSeats) || available + held + booked + maintenance;
                } else if (inv && Array.isArray(inv.sections)) {
                  inv.sections.forEach((sec) => {
                    const seats = Array.isArray(sec.seats) ? sec.seats : [];
                    seats.forEach((st) => {
                      totalSeats++;
                      if (st.status === 'AVAILABLE') available++;
                      else if (st.status === 'HELD') held++;
                      else if (st.status === 'BOOKED') booked++;
                      else if (st.status === 'INACTIVE' || st.status === 'BLOCKED' || st.status === 'MAINTENANCE') maintenance++;
                    });
                  });
                }

                const occupancyPct = occ && occ.occupancyPercentage !== undefined
                  ? Math.round(Number(occ.occupancyPercentage) * 100) / 100
                  : totalSeats > 0 ? Math.min(100, Math.round((booked / totalSeats) * 100)) : 0;

                return (
                  <div
                    key={sh.showId}
                    data-show-id={sh.showId}
                    className="p-4 rounded-2xl bg-[#0A0D14] border border-white/5 space-y-3 hover:border-teal-500/30 transition-all"
                  >
                    <div className="flex items-center justify-between">
                      <div>
                        <span className="font-bold text-white text-xs">
                          {sh.movieTitle} {sh.languageName ? `(${sh.languageName})` : ''}
                        </span>
                        <p className="text-[11px] text-slate-400 mt-0.5">
                          {sh.auditoriumName || `Audi ${sh.auditoriumId}`} &bull; {sh.showDate} at {sh.showStartTime}
                        </p>
                      </div>

                      <div className="flex items-center gap-2.5">
                        <span className="text-xs font-bold text-slate-200">
                          {occupancyPct}% Occupancy
                        </span>

                        <button
                          type="button"
                          id={`btn-inspect-grid-${sh.showId}`}
                          onClick={() => setInspectingShow(sh)}
                          className="px-2.5 py-1 rounded-xl bg-teal-500/15 hover:bg-teal-500/25 text-teal-300 border border-teal-500/30 text-xs font-semibold flex items-center gap-1 transition-all cursor-pointer"
                          title="Inspect Live Seat Grid"
                        >
                          <Grid className="w-3.5 h-3.5" />
                          <span>Inspect Grid</span>
                        </button>
                      </div>
                    </div>

                    {/* Seat State Progress Bar */}
                    <div className="w-full h-2 rounded-full bg-white/5 overflow-hidden flex">
                      <div
                        style={{ width: `${totalSeats > 0 ? (booked / totalSeats) * 100 : 0}%` }}
                        className="bg-indigo-500"
                        title="BOOKED"
                      />
                      <div
                        style={{ width: `${totalSeats > 0 ? (held / totalSeats) * 100 : 0}%` }}
                        className="bg-amber-400"
                        title="HELD"
                      />
                      <div
                        style={{ width: `${totalSeats > 0 ? (available / totalSeats) * 100 : 0}%` }}
                        className="bg-emerald-500"
                        title="AVAILABLE"
                      />
                      <div
                        style={{ width: `${totalSeats > 0 ? (maintenance / totalSeats) * 100 : 0}%` }}
                        className="bg-slate-600"
                        title="MAINTENANCE"
                      />
                    </div>

                    {/* Seat State Breakdown Pills */}
                    <div className="flex items-center justify-between text-[10px] font-semibold pt-1">
                      <span className="flex items-center gap-1 text-emerald-400">
                        <span className="w-2 h-2 rounded-full bg-emerald-400" />
                        AVAILABLE: {available}
                      </span>
                      <span className="flex items-center gap-1 text-amber-300">
                        <span className="w-2 h-2 rounded-full bg-amber-400" />
                        HELD: {held}
                      </span>
                      <span className="flex items-center gap-1 text-indigo-400">
                        <span className="w-2 h-2 rounded-full bg-indigo-500" />
                        BOOKED: {booked}
                      </span>
                      <span className="flex items-center gap-1 text-slate-400">
                        <span className="w-2 h-2 rounded-full bg-slate-600" />
                        MAINTENANCE: {maintenance}
                      </span>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>

        {/* Right: Gate Turnstile QR Scanner */}
        <div className="lg:col-span-6 p-6 rounded-3xl bg-[#0F1420] border border-white/10 space-y-4 shadow-xl">
          <div className="flex items-center justify-between border-b border-white/10 pb-3">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-xl bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400">
                <Scan className="w-4 h-4" />
              </div>
              <div>
                <h2 className="text-sm font-bold text-white">Gate Turnstile QR Scanner</h2>
                <p className="text-[11px] text-slate-400">
                  Cryptographic Ticket verification engine (zero PII)
                </p>
              </div>
            </div>
          </div>

          <form onSubmit={handleVerifyTicket} className="space-y-3">
            <div>
              <label htmlFor="input-ticket-code" className="text-xs font-semibold text-slate-300 block mb-1">
                Scan QR Payload / Enter Ticket Number (TKT-...)
              </label>
              <div className="flex gap-2">
                <input
                  type="text"
                  id="input-ticket-code"
                  value={ticketInput}
                  onChange={(e) => setTicketInput(e.target.value)}
                  placeholder="e.g. TKT-A1B2C3D4E5F60718293A4B5C6D7E8F90"
                  className="flex-1 px-3.5 py-2.5 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-xs font-mono text-white placeholder-slate-500 focus:outline-none transition-colors"
                />
                <button
                  type="submit"
                  id="btn-verify-ticket"
                  className="px-4 py-2.5 bg-emerald-500 hover:bg-emerald-400 text-white rounded-xl text-xs font-bold shadow-lg shadow-emerald-500/20 transition-all cursor-pointer"
                >
                  Verify Ticket
                </button>
              </div>
            </div>
          </form>

          {/* Scanner Result Card */}
          {scanResult && (
            <div
              id="scan-result-card"
              className={`p-5 rounded-2xl border transition-all animate-in fade-in duration-200 ${
                scanResult.type === 'VALID'
                  ? 'bg-emerald-500/10 border-emerald-500/40 text-emerald-200'
                  : scanResult.type === 'DUPLICATE'
                  ? 'bg-amber-500/10 border-amber-500/40 text-amber-200'
                  : 'bg-rose-500/10 border-rose-500/40 text-rose-200'
              }`}
            >
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-2">
                  {scanResult.type === 'VALID' && <CheckCircle2 className="w-5 h-5 text-emerald-400 shrink-0" />}
                  {scanResult.type === 'DUPLICATE' && <AlertTriangle className="w-5 h-5 text-amber-400 shrink-0" />}
                  {scanResult.type !== 'VALID' && scanResult.type !== 'DUPLICATE' && (
                    <XCircle className="w-5 h-5 text-rose-400 shrink-0" />
                  )}
                  <h3 className="text-sm font-bold">
                    {scanResult.type === 'VALID' && 'VALID TICKET - ADMIT ONE'}
                    {scanResult.type === 'DUPLICATE' && 'DUPLICATE SCANNED - ENTRY DENIED'}
                    {scanResult.type === 'CANCELLED' && 'CANCELLED BOOKING - ENTRY DENIED'}
                    {scanResult.type === 'INVALID' && 'INVALID / FORGED TICKET'}
                  </h3>
                </div>
                <button
                  type="button"
                  onClick={handleResetScanner}
                  className="p-1 rounded-lg text-slate-400 hover:text-white"
                >
                  <RotateCcw className="w-4 h-4" />
                </button>
              </div>

              <div className="mt-3 text-xs space-y-1 font-mono">
                <p>
                  <span className="text-slate-400 font-sans">Ticket:</span> {scanResult.ticketNumber}
                </p>
                {scanResult.bookingReference && (
                  <p>
                    <span className="text-slate-400 font-sans">Booking Ref:</span> {scanResult.bookingReference}
                  </p>
                )}
                {scanResult.data?.movieTitle && (
                  <p>
                    <span className="text-slate-400 font-sans">Movie:</span> {scanResult.data.movieTitle}
                  </p>
                )}
                {scanResult.data?.seatNumbers && (
                  <p>
                    <span className="text-slate-400 font-sans">Seats:</span> {scanResult.data.seatNumbers.join(', ')}
                  </p>
                )}
                {scanResult.message && <p className="text-[11px] text-rose-300 font-sans mt-2">{scanResult.message}</p>}
              </div>
            </div>
          )}

          {/* Gate Scan Audit Log Table */}
          <div className="space-y-2 pt-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-slate-400 uppercase tracking-wider">
                Gate Turnstile Scan History ({scanHistory.length})
              </span>
              {scanHistory.length > 0 && (
                <button
                  type="button"
                  onClick={handleClearHistory}
                  className="text-[11px] text-slate-500 hover:text-rose-400 transition-colors cursor-pointer"
                >
                  Clear History
                </button>
              )}
            </div>

            <div className="max-h-48 overflow-y-auto rounded-xl border border-white/5 divide-y divide-white/5 text-xs font-mono">
              {scanHistory.length === 0 ? (
                <p className="p-4 text-center text-slate-500 font-sans">No tickets scanned yet this session.</p>
              ) : (
                scanHistory.map((h) => (
                  <div key={h.id} className="p-2.5 flex items-center justify-between">
                    <div>
                      <p className="font-bold text-slate-200">{h.ticketNumber}</p>
                      <p className="text-[10px] text-slate-400 font-sans">
                        Ref: {h.bookingRef} &bull; Seats: {h.seats} &bull; {h.timestamp}
                      </p>
                    </div>
                    <span
                      className={`text-[10px] font-bold px-2 py-0.5 rounded ${
                        h.result.includes('VALID')
                          ? 'bg-emerald-500/15 text-emerald-400'
                          : h.result.includes('DUPLICATE')
                          ? 'bg-amber-500/15 text-amber-400'
                          : 'bg-rose-500/15 text-rose-400'
                      }`}
                    >
                      {h.result}
                    </span>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      </div>

      {/* Inspect Grid Modal for Selected Show */}
      {inspectingShow && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/85 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-3xl bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-4 max-h-[90vh] flex flex-col">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <div>
                <h3 className="text-base font-bold text-white flex items-center gap-2">
                  <Grid className="w-5 h-5 text-teal-400" />
                  <span>
                    Live Inventory Grid: {inspectingShow.movieTitle} ({inspectingShow.auditoriumName})
                  </span>
                </h3>
                <p className="text-xs text-slate-400 mt-0.5">
                  Show Date: {inspectingShow.showDate} at {inspectingShow.showStartTime}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setInspectingShow(null)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto space-y-4 py-2">
              {(() => {
                const inv = showInventories[inspectingShow.showId];
                if (!inv || !Array.isArray(inv.sections) || inv.sections.length === 0) {
                  return (
                    <div className="p-8 text-center text-slate-400">
                      No section inventory returned for this show.
                    </div>
                  );
                }

                return inv.sections.map((sec) => (
                  <div key={sec.sectionId} className="space-y-2 p-3 rounded-2xl bg-[#0A0D14] border border-white/5">
                    <div className="flex items-center justify-between text-xs font-bold text-slate-200">
                      <span>Section: {sec.sectionName}</span>
                      <span className="text-emerald-400 font-mono">Price: ₹{sec.price}</span>
                    </div>

                    <div className="flex flex-wrap gap-1.5 pt-1">
                      {(sec.seats || []).map((st) => {
                        const isBooked = st.status === 'BOOKED';
                        const isHeld = st.status === 'HELD';
                        const isMaint = st.status === 'INACTIVE' || st.status === 'BLOCKED' || st.status === 'MAINTENANCE';
                        return (
                          <div
                            key={st.seatId}
                            title={`Seat ${st.rowName}${st.seatPosition}: ${st.status}`}
                            className={`w-7 h-7 rounded-lg flex items-center justify-center text-[10px] font-bold border transition-colors ${
                              isBooked
                                ? 'bg-indigo-500/25 border-indigo-500/50 text-indigo-300'
                                : isHeld
                                ? 'bg-amber-500/25 border-amber-500/50 text-amber-300'
                                : isMaint
                                ? 'bg-slate-700/60 border-slate-600 text-slate-500 line-through'
                                : 'bg-emerald-500/20 border-emerald-500/40 text-emerald-300'
                            }`}
                          >
                            {st.seatPosition}
                          </div>
                        );
                      })}
                    </div>
                  </div>
                ));
              })()}
            </div>

            <div className="flex items-center justify-between pt-3 border-t border-white/10 text-xs text-slate-400">
              <div className="flex items-center gap-4">
                <span className="flex items-center gap-1.5">
                  <span className="w-3 h-3 rounded bg-emerald-500/20 border border-emerald-500/40" />
                  Available
                </span>
                <span className="flex items-center gap-1.5">
                  <span className="w-3 h-3 rounded bg-amber-500/25 border border-amber-500/50" />
                  Held
                </span>
                <span className="flex items-center gap-1.5">
                  <span className="w-3 h-3 rounded bg-indigo-500/25 border border-indigo-500/50" />
                  Booked
                </span>
                <span className="flex items-center gap-1.5">
                  <span className="w-3 h-3 rounded bg-slate-700/60 border border-slate-600" />
                  Maintenance
                </span>
              </div>
              <button
                type="button"
                onClick={() => setInspectingShow(null)}
                className="px-4 py-1.5 rounded-xl bg-white/10 hover:bg-white/15 text-white font-semibold"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
