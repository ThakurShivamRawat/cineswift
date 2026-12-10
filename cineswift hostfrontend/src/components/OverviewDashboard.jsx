import React, { useState, useEffect, useMemo, useCallback } from 'react';
import {
  TrendingUp,
  Ticket,
  Users,
  Search,
  ArrowUpDown,
  Tv,
  Film,
  Clock,
  ArrowRight,
  Building2,
  AlertCircle,
  Plus,
  RefreshCw,
} from 'lucide-react';
import { theatreHierarchyApi, hostScheduleApi, hostOccupancyApi } from '../services/api';

export default function OverviewDashboard({
  selectedVenueId,
  venues = [],
  venueStatus,
  onNavigateToScreens,
  onOpenAddVenueModal,
}) {
  const [selectedRange, setSelectedRange] = useState('today'); // 'today' | 'week' | 'month'
  const [movieSearchQuery, setMovieSearchQuery] = useState('');
  const [sortBy, setSortBy] = useState('revenue'); // 'revenue' | 'occupancy' | 'tickets'

  // Backend live state
  const [auditoriums, setAuditoriums] = useState([]);
  const [schedules, setSchedules] = useState([]);
  const [shows, setShows] = useState([]);
  const [showInventories, setShowInventories] = useState({}); // { [showId]: inventoryResponse }
  const [loading, setLoading] = useState(false);
  const [refreshing, setRefreshing] = useState(false);

  const currentVenue = useMemo(() => {
    if (!venues || venues.length === 0) return null;
    return venues.find((v) => String(v.id) === String(selectedVenueId)) || venues[0] || null;
  }, [venues, selectedVenueId]);

  // Fetch auditoriums, schedules, shows, and inventories for current theatre
  useEffect(() => {
    if (!currentVenue) {
      setAuditoriums([]);
      setSchedules([]);
      setShows([]);
      setShowInventories({});
      return;
    }

    const theatreId = currentVenue.theatreId || currentVenue.id;
    if (!theatreId || isNaN(Number(theatreId))) {
      setAuditoriums([]);
      setSchedules([]);
      setShows([]);
      setShowInventories({});
      return;
    }

    let isMounted = true;
    setLoading(true);

    async function loadData() {
      try {
        // 1. Fetch real auditoriums
        let auds = [];
        try {
          auds = await theatreHierarchyApi.getAuditoriumsByTheatre(theatreId);
        } catch {
          auds = [];
        }

        // 2. Fetch real schedules
        let scheds = [];
        try {
          scheds = await hostScheduleApi.getSchedulesByTheatre(theatreId);
        } catch {
          scheds = [];
        }

        // 3. For each schedule, fetch shows
        let allShows = [];
        if (Array.isArray(scheds) && scheds.length > 0) {
          const showPromises = scheds.map((sch) =>
            hostScheduleApi.getShowsBySchedule(sch.scheduleId).catch(() => [])
          );
          const showResults = await Promise.all(showPromises);
          allShows = showResults.flat().filter(Boolean);
        }

        // 4. For each show, fetch inventory
        const invMap = {};
        if (allShows.length > 0) {
          const invPromises = allShows.map(async (sh) => {
            try {
              const inv = await hostOccupancyApi.getShowInventory(sh.showId);
              if (inv) invMap[sh.showId] = inv;
            } catch {
              // Ignore individual show inventory error
            }
          });
          await Promise.all(invPromises);
        }

        if (isMounted) {
          setAuditoriums(Array.isArray(auds) ? auds : []);
          setSchedules(Array.isArray(scheds) ? scheds : []);
          setShows(allShows);
          setShowInventories(invMap);
          setLoading(false);
        }
      } catch (e) {
        if (isMounted) setLoading(false);
      }
    }

    loadData();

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
      let auds = [];
      try {
        auds = await theatreHierarchyApi.getAuditoriumsByTheatre(theatreId);
      } catch {
        auds = [];
      }

      let scheds = [];
      try {
        scheds = await hostScheduleApi.getSchedulesByTheatre(theatreId);
      } catch {
        scheds = [];
      }

      let allShows = [];
      if (Array.isArray(scheds) && scheds.length > 0) {
        const showPromises = scheds.map((sch) =>
          hostScheduleApi.getShowsBySchedule(sch.scheduleId).catch(() => [])
        );
        const showResults = await Promise.all(showPromises);
        allShows = showResults.flat().filter(Boolean);
      }

      const invMap = {};
      if (allShows.length > 0) {
        const invPromises = allShows.map(async (sh) => {
          try {
            const inv = await hostOccupancyApi.getShowInventory(sh.showId);
            if (inv) invMap[sh.showId] = inv;
          } catch {}
        });
        await Promise.all(invPromises);
      }

      setAuditoriums(Array.isArray(auds) ? auds : []);
      setSchedules(Array.isArray(scheds) ? scheds : []);
      setShows(allShows);
      setShowInventories(invMap);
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

  // Derived KPI calculations strictly from live backend inventory
  const kpiData = useMemo(() => {
    let grossRevenue = 0;
    let ticketsSold = 0;
    let totalCapacity = 0;
    let platBooked = 0, platTotal = 0;
    let goldBooked = 0, goldTotal = 0;
    let silvBooked = 0, silvTotal = 0;

    shows.forEach((sh) => {
      const inv = showInventories[sh.showId];
      if (!inv || !Array.isArray(inv.sections)) return;

      inv.sections.forEach((sec) => {
        const price = Number(sec.price) || 0;
        const seats = Array.isArray(sec.seats) ? sec.seats : [];
        const sName = (sec.sectionName || '').toUpperCase();

        seats.forEach((seat) => {
          totalCapacity++;
          if (sName.includes('PLATINUM') || sName.includes('RECLINER') || sName.includes('VIP')) {
            platTotal++;
          } else if (sName.includes('GOLD') || sName.includes('EXECUTIVE')) {
            goldTotal++;
          } else {
            silvTotal++;
          }

          if (seat.status === 'BOOKED') {
            ticketsSold++;
            grossRevenue += price;
            if (sName.includes('PLATINUM') || sName.includes('RECLINER') || sName.includes('VIP')) {
              platBooked++;
            } else if (sName.includes('GOLD') || sName.includes('EXECUTIVE')) {
              goldBooked++;
            } else {
              silvBooked++;
            }
          }
        });
      });
    });

    const avgOccupancy = totalCapacity > 0 ? Math.min(100, Math.round((ticketsSold / totalCapacity) * 100)) : 0;
    const platPct = platTotal > 0 ? Math.round((platBooked / platTotal) * 100) : 0;
    const goldPct = goldTotal > 0 ? Math.round((goldBooked / goldTotal) * 100) : 0;
    const silvPct = silvTotal > 0 ? Math.round((silvBooked / silvTotal) * 100) : 0;

    const totalConfiguredSeats = auditoriums.reduce(
      (acc, a) => acc + (Number(a.rows) || 0) * (Number(a.columns) || 0),
      0
    );

    return {
      revenue: grossRevenue,
      ticketsSold,
      totalCapacity,
      activeShows: shows.filter((s) => s.showStatus !== 'CANCELLED').length,
      avgOccupancy,
      tierOccupancy: {
        platinum: platPct,
        gold: goldPct,
        silver: silvPct,
      },
      configuredSeats: totalConfiguredSeats,
      screenCount: auditoriums.length,
    };
  }, [shows, showInventories, auditoriums]);

  // Derived Movie Box Office Performance grouped by Movie
  const displayedMovies = useMemo(() => {
    const movieMap = new Map();

    shows.forEach((sh) => {
      const mId = sh.movieId || sh.movieTitle;
      const mTitle = sh.movieTitle || 'Untitled Movie';
      const mFormat = sh.projectionName || '2D';
      const inv = showInventories[sh.showId];

      let showTickets = 0;
      let showCapacity = 0;
      let showRevenue = 0;

      if (inv && Array.isArray(inv.sections)) {
        inv.sections.forEach((sec) => {
          const price = Number(sec.price) || 0;
          const seats = Array.isArray(sec.seats) ? sec.seats : [];
          seats.forEach((seat) => {
            showCapacity++;
            if (seat.status === 'BOOKED') {
              showTickets++;
              showRevenue += price;
            }
          });
        });
      }

      if (!movieMap.has(mId)) {
        movieMap.set(mId, {
          id: mId,
          title: mTitle,
          format: mFormat,
          badgeColor: 'indigo',
          dailyShows: 1,
          ticketsSold: showTickets,
          totalCapacity: showCapacity,
          grossRevenue: showRevenue,
        });
      } else {
        const prev = movieMap.get(mId);
        prev.dailyShows += 1;
        prev.ticketsSold += showTickets;
        prev.totalCapacity += showCapacity;
        prev.grossRevenue += showRevenue;
      }
    });

    let list = Array.from(movieMap.values()).map((m) => ({
      ...m,
      occupancy: m.totalCapacity > 0 ? Math.round((m.ticketsSold / m.totalCapacity) * 100) : 0,
    }));

    if (movieSearchQuery.trim()) {
      const q = movieSearchQuery.toLowerCase().trim();
      list = list.filter(
        (m) => m.title.toLowerCase().includes(q) || m.format.toLowerCase().includes(q)
      );
    }

    if (sortBy === 'revenue') {
      list.sort((a, b) => b.grossRevenue - a.grossRevenue);
    } else if (sortBy === 'occupancy') {
      list.sort((a, b) => b.occupancy - a.occupancy);
    } else if (sortBy === 'tickets') {
      list.sort((a, b) => b.ticketsSold - a.ticketsSold);
    }

    return list;
  }, [shows, showInventories, movieSearchQuery, sortBy]);

  const formatCurrency = (val) => `₹${Number(val || 0).toLocaleString('en-IN')}`;

  if (!currentVenue) {
    return (
      <div className="p-12 text-center rounded-3xl bg-[#0F1420] border border-white/10 space-y-4">
        <Building2 className="w-16 h-16 text-slate-600 mx-auto" />
        <h2 className="text-xl font-bold text-white">No Theatre Facilities Registered</h2>
        <p className="text-sm text-slate-400 max-w-md mx-auto">
          You currently have zero onboarded cinema properties. Register your first multiplex facility to begin configuring auditoriums and showtimes.
        </p>
        <button
          type="button"
          onClick={onOpenAddVenueModal}
          className="px-5 py-2.5 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-white font-bold text-xs inline-flex items-center gap-2 shadow-lg shadow-emerald-500/20 transition-all cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          <span>+ Register Multiplex Property</span>
        </button>
      </div>
    );
  }

  const venueLocality = currentVenue.locality || currentVenue.addressLine || 'Main Road';
  const venueCity = currentVenue.city || 'Gwalior';
  const venueState = currentVenue.state || 'Madhya Pradesh';

  return (
    <div className="space-y-8 animate-in fade-in duration-300">
      {/* Top Header & Range Switcher */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <h1 className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">
              {currentVenue.theatreName || currentVenue.name}
            </h1>
            <span
              id="dashboard-theatre-status-badge"
              className={`px-2.5 py-0.5 rounded-full text-xs font-bold ${
                (venueStatus === 'ACTIVE' || currentVenue.theatreStatus === 'ACTIVE')
                  ? 'bg-emerald-500/15 text-emerald-400 border border-emerald-500/30'
                  : 'bg-amber-500/15 text-amber-400 border border-amber-500/30'
              }`}
            >
              {(venueStatus === 'INACTIVE' || currentVenue.theatreStatus === 'INACTIVE')
                ? 'THEATRE: INACTIVE'
                : 'THEATRE: ACTIVE'}
            </span>
          </div>
          <p id="dashboard-venue-subtitle" className="text-xs sm:text-sm text-slate-400 mt-1">
            {venueLocality} &bull; {venueCity}, {venueState} &bull; {auditoriums.length} Screens Configured
          </p>
        </div>

        {/* Controls: Register Multiplex & Time Period Switcher */}
        <div className="flex flex-wrap items-center gap-3">
          <button
            type="button"
            id="btn-refresh-live-data"
            onClick={handleRefresh}
            disabled={refreshing}
            className="px-3.5 py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 hover:border-white/20 text-slate-300 hover:text-white font-semibold text-xs flex items-center gap-1.5 transition-all cursor-pointer disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 text-indigo-400 ${refreshing ? 'animate-spin' : ''}`} />
            <span>{refreshing ? 'Refreshing...' : 'Refresh Live Data'}</span>
          </button>

          <button
            type="button"
            id="btn-onboard-venue-quick"
            onClick={onOpenAddVenueModal}
            className="px-3.5 py-2 rounded-xl bg-white/5 hover:bg-emerald-500/10 border border-white/10 hover:border-emerald-500/30 text-slate-300 hover:text-emerald-400 font-semibold text-xs flex items-center gap-1.5 transition-all cursor-pointer"
          >
            <Building2 className="w-4 h-4 text-emerald-400" />
            <span>+ Register Multiplex</span>
          </button>

          {/* Time Period Switcher */}
          <div className="inline-flex p-1 bg-[#0F1420] border border-white/10 rounded-2xl shadow-inner">
            {['today', 'week', 'month'].map((range) => (
              <button
                key={range}
                type="button"
                id={`range-btn-${range}`}
                onClick={() => setSelectedRange(range)}
                className={`px-4 py-2 rounded-xl text-xs font-semibold capitalize transition-all cursor-pointer ${
                  selectedRange === range
                    ? 'bg-gradient-to-r from-emerald-500 to-teal-600 text-white shadow-md shadow-emerald-500/20'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                {range === 'today' ? 'Today' : range === 'week' ? 'This Week' : 'This Month'}
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* 4 Box-Office KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* KPI 1: Gross Box Office Collection */}
        <div className="p-5 rounded-2xl bg-[#0F1420] border border-white/10 hover:border-emerald-500/30 transition-all shadow-xl group">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase tracking-wider">
              Gross Box Office Collection
            </span>
            <div className="w-9 h-9 rounded-xl bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400">
              <TrendingUp className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <p className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">
              {formatCurrency(kpiData.revenue)}
            </p>
            <div className="flex items-center gap-2 mt-2">
              <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-bold bg-emerald-500/15 text-emerald-400 border border-emerald-500/20">
                {shows.length > 0 ? 'Live Telemetry' : 'Zero Active Sales'}
              </span>
              <span className="text-[11px] text-slate-400">Net counter receipts</span>
            </div>
          </div>
        </div>

        {/* KPI 2: Total Admissions (Tickets Sold) */}
        <div className="p-5 rounded-2xl bg-[#0F1420] border border-white/10 hover:border-indigo-500/30 transition-all shadow-xl group">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase tracking-wider">
              Total Admissions (Tickets Sold)
            </span>
            <div className="w-9 h-9 rounded-xl bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-400">
              <Ticket className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <p className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">
              {kpiData.ticketsSold.toLocaleString('en-IN')}
            </p>
            <div className="flex items-center gap-2 mt-2">
              <span className="text-xs text-indigo-400 font-semibold">
                {kpiData.activeShows} Active Screenings
              </span>
              <span className="text-[11px] text-slate-400">
                / {kpiData.totalCapacity.toLocaleString('en-IN')} seats
              </span>
            </div>
          </div>
        </div>

        {/* KPI 3: Average Auditorium Occupancy % */}
        <div className="p-5 rounded-2xl bg-[#0F1420] border border-white/10 hover:border-teal-500/30 transition-all shadow-xl group">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase tracking-wider">
              Average Auditorium Occupancy %
            </span>
            <div className="w-9 h-9 rounded-xl bg-teal-500/10 border border-teal-500/20 flex items-center justify-center text-teal-400">
              <Users className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <div className="flex items-baseline gap-2">
              <p className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">
                {kpiData.avgOccupancy}%
              </p>
              <span className="text-xs text-teal-400 font-bold">Capacity Filled</span>
            </div>
            {/* Tier Split */}
            <div className="mt-2 pt-2 border-t border-white/5 flex items-center justify-between text-[11px] text-slate-400">
              <span>
                <strong className="text-slate-200">Platinum:</strong> {kpiData.tierOccupancy.platinum}%
              </span>
              <span>
                <strong className="text-slate-200">Gold:</strong> {kpiData.tierOccupancy.gold}%
              </span>
              <span>
                <strong className="text-slate-200">Silver:</strong> {kpiData.tierOccupancy.silver}%
              </span>
            </div>
          </div>
        </div>

        {/* KPI 4: Configured Auditoriums & Active Seats */}
        <div className="p-5 rounded-2xl bg-[#0F1420] border border-white/10 hover:border-indigo-500/30 transition-all shadow-xl group">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-400 uppercase tracking-wider">
              Auditoriums &amp; Active Seats
            </span>
            <div className="w-9 h-9 rounded-xl bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-400">
              <Tv className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <p className="text-2xl sm:text-3xl font-extrabold text-white tracking-tight">
              {kpiData.screenCount} Screens
            </p>
            <div className="flex items-center gap-2 mt-2">
              <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-bold bg-indigo-500/15 text-indigo-400 border border-indigo-500/20">
                {kpiData.configuredSeats} Total Seats
              </span>
              <span className="text-[11px] text-slate-400">Physical layout</span>
            </div>
          </div>
        </div>
      </div>

      {/* Auditorium Live Status Strip */}
      <div className="space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Tv className="w-5 h-5 text-emerald-400" />
            <h2 className="text-lg font-bold text-white">Auditorium Live Status Strip</h2>
            <span className="text-xs text-slate-400">({auditoriums.length} Screens Configured)</span>
          </div>
          <button
            type="button"
            onClick={onNavigateToScreens}
            className="text-xs font-semibold text-emerald-400 hover:text-emerald-300 flex items-center gap-1 transition-colors cursor-pointer"
          >
            <span>Manage All Screens</span>
            <ArrowRight className="w-3.5 h-3.5" />
          </button>
        </div>

        {auditoriums.length === 0 ? (
          <div className="p-8 text-center rounded-2xl bg-[#0F1420] border border-white/10 space-y-3">
            <Tv className="w-10 h-10 text-slate-600 mx-auto" />
            <p className="text-sm font-semibold text-slate-300">No auditoriums configured yet</p>
            <p className="text-xs text-slate-400">
              Configure your cinema screens in the Screens tab to begin scheduling showtimes.
            </p>
            <button
              type="button"
              onClick={onNavigateToScreens}
              className="px-4 py-2 rounded-xl bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-300 border border-emerald-500/30 text-xs font-bold transition-all"
            >
              + Configure Screens
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
            {auditoriums.map((audi) => {
              const audiShows = shows.filter(
                (s) => String(s.auditoriumId) === String(audi.auditoriumId)
              );
              const latestShow = audiShows[0] || null;
              const inv = latestShow ? showInventories[latestShow.showId] : null;

              let occupiedSeats = 0;
              let showCapacity = (Number(audi.rows) || 8) * (Number(audi.columns) || 12);

              if (inv && Array.isArray(inv.sections)) {
                let count = 0;
                let cap = 0;
                inv.sections.forEach((sec) => {
                  const seats = Array.isArray(sec.seats) ? sec.seats : [];
                  seats.forEach((st) => {
                    cap++;
                    if (st.status === 'BOOKED') count++;
                  });
                });
                occupiedSeats = count;
                if (cap > 0) showCapacity = cap;
              }

              const occupancyPct =
                showCapacity > 0 ? Math.min(100, Math.round((occupiedSeats / showCapacity) * 100)) : 0;

              return (
                <div
                  key={audi.auditoriumId}
                  className="p-4 rounded-2xl bg-[#0F1420] border border-white/10 hover:border-emerald-500/30 transition-all flex flex-col justify-between"
                >
                  <div>
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-bold text-white">{audi.auditoriumName}</span>
                      <span className="text-[10px] px-2 py-0.5 rounded-full bg-white/5 border border-white/10 text-slate-300">
                        {audi.rows} × {audi.columns} ({showCapacity} Seats)
                      </span>
                    </div>

                    <div className="mt-3">
                      <p className="text-[11px] text-slate-400 uppercase tracking-wider font-semibold">
                        Screening Now
                      </p>
                      <p className="text-sm font-bold text-slate-100 truncate mt-0.5">
                        {latestShow ? latestShow.movieTitle : 'No show scheduled'}
                      </p>
                    </div>

                    <div className="mt-2 flex items-center justify-between text-xs text-slate-400">
                      <span className="flex items-center gap-1">
                        <Clock className="w-3.5 h-3.5 text-slate-500" />
                        {latestShow ? latestShow.showStartTime : '—'}
                      </span>
                      <span className={latestShow ? 'text-emerald-400 font-semibold' : 'text-slate-500'}>
                        {latestShow ? (latestShow.showStatus || 'Scheduled') : 'Idle'}
                      </span>
                    </div>

                    {/* Seat Occupancy Progress Bar */}
                    <div className="mt-3">
                      <div className="flex items-center justify-between text-[11px] mb-1">
                        <span className="text-slate-400">Live Occupancy</span>
                        <span className="font-bold text-slate-200">
                          {occupiedSeats} / {showCapacity} ({occupancyPct}%)
                        </span>
                      </div>
                      <div className="w-full h-2 rounded-full bg-[#0A0D14] overflow-hidden border border-white/5">
                        <div
                          className={`h-full rounded-full transition-all duration-500 ${
                            occupancyPct > 85
                              ? 'bg-gradient-to-r from-emerald-500 to-teal-400'
                              : occupancyPct > 65
                              ? 'bg-gradient-to-r from-indigo-500 to-blue-400'
                              : 'bg-gradient-to-r from-amber-500 to-yellow-400'
                          }`}
                          style={{ width: `${occupancyPct}%` }}
                        />
                      </div>
                    </div>
                  </div>

                  <div className="mt-4 pt-3 border-t border-white/5">
                    <button
                      type="button"
                      id={`btn-configure-${audi.auditoriumId}`}
                      onClick={() => onNavigateToScreens && onNavigateToScreens(String(audi.auditoriumId))}
                      className="w-full py-2 px-3 rounded-xl bg-white/5 hover:bg-emerald-500/10 text-slate-300 hover:text-emerald-400 border border-white/5 hover:border-emerald-500/20 text-xs font-semibold flex items-center justify-center gap-1.5 transition-all cursor-pointer"
                    >
                      <span>Configure Screen &rarr;</span>
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* Movie-Wise Box Office Performance Table */}
      <div className="p-6 rounded-3xl bg-[#0F1420] border border-white/10 shadow-2xl">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 pb-6 border-b border-white/10">
          <div>
            <h2 className="text-lg font-bold text-white flex items-center gap-2">
              <Film className="w-5 h-5 text-indigo-400" />
              <span>Movie-Wise Box Office Performance</span>
            </h2>
            <p className="text-xs text-slate-400 mt-1">
              Active title telemetry, admission pacing, and gross counter collections for {currentVenue.theatreName || currentVenue.name}.
            </p>
          </div>

          {/* Search & Sort Controls */}
          <div className="flex flex-wrap items-center gap-3">
            <div className="relative min-w-[200px]">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                id="movie-search-input"
                value={movieSearchQuery}
                onChange={(e) => setMovieSearchQuery(e.target.value)}
                placeholder="Search movies by title..."
                className="w-full pl-9 pr-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-indigo-500 rounded-xl text-xs text-slate-100 placeholder-slate-500 focus:outline-none transition-colors"
              />
            </div>

            <div className="relative">
              <select
                id="movie-sort-select"
                value={sortBy}
                onChange={(e) => setSortBy(e.target.value)}
                className="pl-3 pr-8 py-2 bg-[#0A0D14] border border-white/10 focus:border-indigo-500 rounded-xl text-xs font-semibold text-slate-200 focus:outline-none appearance-none cursor-pointer"
              >
                <option value="revenue">Sort by Gross Revenue</option>
                <option value="occupancy">Sort by Occupancy %</option>
                <option value="tickets">Sort by Tickets Sold</option>
              </select>
              <ArrowUpDown className="w-3.5 h-3.5 text-slate-400 absolute right-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            </div>
          </div>
        </div>

        {/* Table */}
        <div className="overflow-x-auto mt-4">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-white/5 text-[11px] font-bold uppercase tracking-wider text-slate-400">
                <th className="py-3 px-4">Movie Title &amp; Format</th>
                <th className="py-3 px-4">Daily Shows</th>
                <th className="py-3 px-4">Tickets Sold / Capacity</th>
                <th className="py-3 px-4">Occupancy Pace</th>
                <th className="py-3 px-4 text-right">Gross Revenue</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/5 text-xs">
              {displayedMovies.length === 0 ? (
                <tr>
                  <td colSpan="5" className="py-8 text-center text-slate-400">
                    {shows.length === 0
                      ? 'No shows scheduled yet for this theatre'
                      : `No movies found matching "${movieSearchQuery}"`}
                  </td>
                </tr>
              ) : (
                displayedMovies.map((movie) => (
                  <tr key={movie.id} className="hover:bg-white/[0.02] transition-colors group">
                    <td className="py-4 px-4">
                      <div className="flex items-center gap-3">
                        <div className="w-8 h-8 rounded-lg bg-white/5 border border-white/10 flex items-center justify-center text-slate-300 group-hover:border-emerald-500/30 transition-colors">
                          <Film className="w-4 h-4" />
                        </div>
                        <div>
                          <p className="font-bold text-slate-100 text-sm">{movie.title}</p>
                          <span className="inline-block mt-1 px-2 py-0.5 rounded text-[10px] font-bold border bg-indigo-500/15 text-indigo-300 border-indigo-500/30">
                            {movie.format}
                          </span>
                        </div>
                      </div>
                    </td>

                    <td className="py-4 px-4 text-slate-300 font-semibold">
                      {movie.dailyShows} Shows
                    </td>

                    <td className="py-4 px-4">
                      <div className="text-slate-200 font-bold">
                        {movie.ticketsSold.toLocaleString('en-IN')}
                      </div>
                      <div className="text-[11px] text-slate-400">
                        of {movie.totalCapacity.toLocaleString('en-IN')} seats
                      </div>
                    </td>

                    <td className="py-4 px-4 min-w-[160px]">
                      <div className="flex items-center justify-between text-[11px] mb-1 font-semibold">
                        <span
                          className={
                            movie.occupancy >= 80
                              ? 'text-emerald-400'
                              : movie.occupancy >= 60
                              ? 'text-indigo-400'
                              : 'text-amber-400'
                          }
                        >
                          {movie.occupancy}%
                        </span>
                      </div>
                      <div className="w-full h-2 rounded-full bg-[#0A0D14] overflow-hidden border border-white/5">
                        <div
                          className={`h-full rounded-full transition-all duration-300 ${
                            movie.occupancy >= 80
                              ? 'bg-emerald-500'
                              : movie.occupancy >= 60
                              ? 'bg-indigo-500'
                              : 'bg-amber-500'
                          }`}
                          style={{ width: `${movie.occupancy}%` }}
                        />
                      </div>
                    </td>

                    <td className="py-4 px-4 text-right">
                      <span className="font-extrabold text-white text-sm">
                        {formatCurrency(movie.grossRevenue)}
                      </span>
                      <div className="text-[10px] text-emerald-400 font-semibold">Live Backend</div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
