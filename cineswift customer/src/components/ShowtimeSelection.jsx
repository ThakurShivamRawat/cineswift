import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  ArrowLeft,
  ChevronDown,
  Heart,
  Search,
  X,
  Clock,
  SlidersHorizontal,
  Sparkles,
  Check,
  MapPin,
  ShieldCheck,
  Smartphone,
  Armchair,
  RotateCcw,
  CalendarDays,
  Loader2,
} from 'lucide-react';
import api, { normalizeTheatre } from '../services/api';

const PRICE_FILTERS = [
  'All Prices',
  'Under ₹250',
  '₹250 - ₹450',
  'Premium / IMAX (₹450+)',
];

const TIME_FILTERS = [
  'All Times',
  'Morning (Before 12 PM)',
  'Afternoon (12 PM - 4 PM)',
  'Evening (4 PM - 8 PM)',
  'Night (After 8 PM)',
];

const AMENITY_ICONS = {
  'M-Ticket': Smartphone,
  'Laser 4K': Sparkles,
  'Dolby Atmos': Sparkles,
  Recliner: Armchair,
  'Cancellation Available': ShieldCheck,
};

const SLOT_STATUS_STYLES = {
  available: {
    label: 'AVAILABLE',
    shortLabel: 'Available',
    button:
      'border-emerald-500/45 bg-emerald-500/5 hover:bg-emerald-500/15 hover:border-emerald-400 text-emerald-300',
    dot: 'bg-emerald-400',
    badgeText: 'text-emerald-400',
  },
  filling: {
    label: 'FAST FILLING',
    shortLabel: 'Fast Filling',
    button:
      'border-amber-500/50 bg-amber-500/5 hover:bg-amber-500/15 hover:border-amber-400 text-amber-300',
    dot: 'bg-amber-400',
    badgeText: 'text-amber-400',
  },
  almost: {
    label: 'ALMOST FULL',
    shortLabel: 'Almost Full',
    button:
      'border-rose-500/50 bg-rose-500/5 hover:bg-rose-500/15 hover:border-rose-400 text-rose-300',
    dot: 'bg-rose-400',
    badgeText: 'text-rose-400',
  },
};

export function buildDateStrip(startDateStr) {
  const days = [];
  let baseDate = new Date();
  if (startDateStr) {
    const parts = String(startDateStr).split('-');
    if (parts.length === 3) {
      baseDate = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
    }
  }
  const todayStr = new Date().toISOString().split('T')[0];
  const tomorrow = new Date();
  tomorrow.setDate(tomorrow.getDate() + 1);
  const tomorrowStr = tomorrow.toISOString().split('T')[0];

  for (let i = 0; i < 7; i += 1) {
    const d = new Date(baseDate);
    d.setDate(baseDate.getDate() + i);
    const dayName = d
      .toLocaleDateString('en-US', { weekday: 'short' })
      .toUpperCase();
    const dateNum = String(d.getDate()).padStart(2, '0');
    const monthName = d
      .toLocaleDateString('en-US', { month: 'short' })
      .toUpperCase();
    const isoDate = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${dateNum}`;
    const tag = isoDate === todayStr ? 'Today' : isoDate === tomorrowStr ? 'Tomorrow' : '';
    days.push({
      index: i,
      isoDate,
      dayName,
      dateNum,
      monthName,
      tag,
      label: tag
        ? `${dayName} ${dateNum} ${monthName} (${tag})`
        : `${dayName} ${dateNum} ${monthName}`,
    });
  }
  return days;
}

function parseShowtimeMinutes(timeStr) {
  const match = String(timeStr || '')
    .trim()
    .match(/^(\d{1,2}):(\d{2})\s*(AM|PM)$/i);
  if (!match) return 0;
  let hours = Number(match[1]);
  const minutes = Number(match[2]);
  const meridiem = match[3].toUpperCase();
  if (meridiem === 'PM' && hours !== 12) hours += 12;
  if (meridiem === 'AM' && hours === 12) hours = 0;
  return hours * 60 + minutes;
}

function matchesPriceFilter(slot, priceFilter) {
  if (slot.isPricingPending || !slot.tiers || slot.tiers.length === 0) {
    return priceFilter === 'All Prices';
  }
  const startingPrice = slot.tiers[0].price;
  switch (priceFilter) {
    case 'Under ₹250':
      return startingPrice < 250;
    case '₹250 - ₹450':
      return startingPrice >= 250 && startingPrice < 450;
    case 'Premium / IMAX (₹450+)':
      return startingPrice >= 450;
    default:
      return true;
  }
}

function matchesTimeFilter(slot, timeFilter) {
  switch (timeFilter) {
    case 'Morning (Before 12 PM)':
      return slot.hour24 < 12;
    case 'Afternoon (12 PM - 4 PM)':
      return slot.hour24 >= 12 && slot.hour24 < 16;
    case 'Evening (4 PM - 8 PM)':
      return slot.hour24 >= 16 && slot.hour24 < 20;
    case 'Night (After 8 PM)':
      return slot.hour24 >= 20;
    default:
      return true;
  }
}

/**
 * Adaptive transport illustration for 1-10 seat count selection
 */
function SeatTransportIllustration({ count }) {
  if (count === 1) {
    return (
      <svg
        viewBox="0 0 120 72"
        className="w-24 h-14 text-rose-400"
        fill="none"
        stroke="currentColor"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <circle cx="30" cy="52" r="13" />
        <circle cx="88" cy="52" r="13" />
        <path d="M30 52 L50 28 L72 28 L88 52" />
        <path d="M46 28 L60 52 L80 28" />
        <path d="M68 20 L78 20" />
      </svg>
    );
  }
  if (count === 2) {
    return (
      <svg
        viewBox="0 0 120 72"
        className="w-24 h-14 text-rose-400"
        fill="none"
        stroke="currentColor"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <circle cx="28" cy="52" r="11" />
        <circle cx="92" cy="52" r="11" />
        <path d="M24 44 C32 30 48 30 54 38 L78 38 C86 38 96 42 98 48" />
        <path d="M74 22 L84 22 L80 38" />
        <path d="M42 29 L58 29" />
      </svg>
    );
  }
  if (count <= 4) {
    return (
      <svg
        viewBox="0 0 140 72"
        className="w-28 h-14 text-rose-400"
        fill="none"
        stroke="currentColor"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <path d="M20 46 L26 26 C28 22 33 20 38 20 L88 20 C94 20 99 23 103 28 L116 36 C120 38 122 42 122 46 L122 50 L20 50 Z" />
        <path d="M42 20 L42 36 M78 20 L78 36 M24 36 L112 36" />
        <circle cx="40" cy="52" r="10" fill="#0F1420" />
        <circle cx="102" cy="52" r="10" fill="#0F1420" />
      </svg>
    );
  }
  if (count <= 7) {
    return (
      <svg
        viewBox="0 0 156 72"
        className="w-32 h-14 text-rose-400"
        fill="none"
        stroke="currentColor"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <rect x="14" y="18" width="124" height="32" rx="8" />
        <path d="M14 34 L138 34" />
        <path d="M40 18 L40 34 M72 18 L72 34 M104 18 L104 34" />
        <circle cx="38" cy="53" r="10" fill="#0F1420" />
        <circle cx="116" cy="53" r="10" fill="#0F1420" />
      </svg>
    );
  }
  return (
    <svg
      viewBox="0 0 168 72"
      className="w-36 h-14 text-rose-400"
      fill="none"
      stroke="currentColor"
      strokeWidth="3"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <rect x="10" y="14" width="146" height="38" rx="8" />
      <path d="M10 34 L156 34" />
      <path d="M36 14 L36 34 M64 14 L64 34 M92 14 L92 34 M120 14 L120 34" />
      <circle cx="36" cy="55" r="10" fill="#0F1420" />
      <circle cx="76" cy="55" r="10" fill="#0F1420" />
      <circle cx="130" cy="55" r="10" fill="#0F1420" />
    </svg>
  );
}

/**
 * CineSwift BookMyShow-style Theater & Showtime Matrix
 * Fully integrated with live Spring Boot backend & smart format/language auto-fallback
 */
export default function ShowtimeSelection({
  movie,
  initialLanguage,
  initialFormat,
  focusedCinemaId = null,
  selectedCity = 'Gwalior',
  cinemas = [],
  favoriteCinemas = [],
  userLocation = null,
  nearbyRadius = 'All',
  onRadiusChange,
  onClearLocation,
  onToggleFavoriteCinema,
  onBackToMovieDetails,
  onSelectSeatCountComplete,
  onShowToast,
}) {
  const [loading, setLoading] = useState(true);
  const [theatresList, setTheatresList] = useState(() =>
    Array.isArray(cinemas) && cinemas.length > 0 ? cinemas : []
  );

  const [availableShowDates, setAvailableShowDates] = useState([]);
  const [showsByCinemaAndDate, setShowsByCinemaAndDate] = useState({});
  const [availableFormats, setAvailableFormats] = useState([]);
  const [selectedDateIndex, setSelectedDateIndex] = useState(0);

  const [selectedLanguage, setSelectedLanguage] = useState(
    initialLanguage || movie?.languages?.[0] || 'Hindi'
  );
  const [selectedFormat, setSelectedFormat] = useState(() => {
    if (initialFormat && initialFormat !== 'All') return initialFormat;
    return 'All';
  });

  const [isLangFormatOpen, setIsLangFormatOpen] = useState(false);
  const [priceFilter, setPriceFilter] = useState('All Prices');
  const [timeFilter, setTimeFilter] = useState('All Times');
  const [cinemaQuery, setCinemaQuery] = useState('');
  const [showOnlyFocusedCinema, setShowOnlyFocusedCinema] = useState(
    Boolean(focusedCinemaId)
  );
  const [autoFallbackNotice, setAutoFallbackNotice] = useState(null);

  // Active slot for hover/focus tooltip & seat-count modal
  const [activeTooltipId, setActiveTooltipId] = useState(null);
  const [seatModalContext, setSeatModalContext] = useState(null);
  const [seatCount, setSeatCount] = useState(2);

  const langDropdownRef = useRef(null);

  // Sync initialLanguage and initialFormat if props update
  useEffect(() => {
    if (initialLanguage) setSelectedLanguage(initialLanguage);
    if (initialFormat) {
      setSelectedFormat(initialFormat);
      setAutoFallbackNotice(null);
    }
  }, [initialLanguage, initialFormat]);

  // Sync cinemas prop if changed
  useEffect(() => {
    if (Array.isArray(cinemas) && cinemas.length > 0) {
      setTheatresList(cinemas);
    }
  }, [cinemas]);

  useEffect(() => {
    setShowOnlyFocusedCinema(Boolean(focusedCinemaId));
  }, [focusedCinemaId]);

  // Escape key & click outside listeners
  useEffect(() => {
    const handleOutside = (e) => {
      if (
        langDropdownRef.current &&
        !langDropdownRef.current.contains(e.target)
      ) {
        setIsLangFormatOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape') {
        setIsLangFormatOpen(false);
        setSeatModalContext(null);
        setActiveTooltipId(null);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, []);

  // Filter cinemas for current city
  const allCityCinemas = useMemo(() => {
    const list = theatresList && theatresList.length > 0 ? theatresList : cinemas;
    if (!Array.isArray(list) || list.length === 0) return [];

    if (userLocation) {
      let filtered = list;
      if (nearbyRadius && nearbyRadius !== 'All') {
        const maxKm = parseFloat(nearbyRadius);
        if (!isNaN(maxKm)) {
          filtered = filtered.filter(
            (c) => c.distanceKm != null && c.distanceKm <= maxKm
          );
        }
      }
      return filtered;
    }

    const filtered = list.filter(
      (c) => (c.city || '').toLowerCase() === (selectedCity || '').toLowerCase()
    );
    return filtered.length > 0 ? filtered : list;
  }, [theatresList, cinemas, selectedCity, userLocation, nearbyRadius]);

  // 1. MASTER IMMEDIATE LOAD ON MOUNT: Fetch projections, releases, schedules, shows & pricing concurrently
  useEffect(() => {
    let isSubscribed = true;
    if (!movie) return;

    const loadData = async () => {
      setLoading(true);

      const movieId = movie.movieId || movie.id;
      const targetMovieId = String(movieId);
      const targetTitle = (movie.title || '').trim().toLowerCase();

      // Resolve Cinemas for current city if not already loaded
      let currentCinemas = allCityCinemas;
      if (currentCinemas.length === 0) {
        try {
          const rawTheatres = await api.theatres.getTheatres();
          if (Array.isArray(rawTheatres) && rawTheatres.length > 0) {
            const normalized = rawTheatres.map((t) => normalizeTheatre(t));
            currentCinemas = normalized.filter(
              (c) => (c.city || '').toLowerCase() === (selectedCity || '').toLowerCase()
            );
            if (currentCinemas.length === 0) currentCinemas = normalized;
            if (isSubscribed) setTheatresList(normalized);
          }
        } catch (e) {
          console.warn('Failed to fetch theatres directly:', e);
        }
      }

      // Fetch projections, movie releases, and schedules concurrently
      const [projsRes, relsRes, ...schedulesResults] = await Promise.allSettled([
        api.catalogue.getProjections(),
        movieId ? api.catalogue.getMovieReleases(movieId) : Promise.resolve([]),
        ...currentCinemas.map(async (c) => {
          const theatreId = c.theatreId || Number(c.id);
          if (!theatreId) return { cinemaId: c.id, schedules: [] };
          try {
            const scheds = await api.schedules.getSchedulesByTheatre(theatreId);
            return {
              cinemaId: c.id,
              schedules: Array.isArray(scheds)
                ? scheds.filter(
                    (s) =>
                      s.scheduleStatus === 'ACTIVE' || s.scheduleStatus === 'DRAFT'
                  )
                : [],
            };
          } catch {
            return { cinemaId: c.id, schedules: [] };
          }
        }),
      ]);

      if (!isSubscribed) return;

      // Build projection lookup
      const projectionLookup = {};
      if (projsRes.status === 'fulfilled' && Array.isArray(projsRes.value)) {
        projsRes.value.forEach((p) => {
          if (p.projectionId && p.projectionName) {
            projectionLookup[p.projectionId] = p.projectionName;
          }
        });
      }

      // Build release lookup
      const releaseLookup = {};
      if (relsRes.status === 'fulfilled' && Array.isArray(relsRes.value)) {
        relsRes.value.forEach((r) => {
          if (r.movieReleaseId) {
            releaseLookup[r.movieReleaseId] = {
              languageName:
                r.language?.languageName || r.languageName || 'Hindi',
              certificate:
                r.certificate?.certificateSymbol ||
                r.certificateSymbol ||
                'UA',
            };
          }
        });
      }

      // Collect all active schedules and query shows in parallel
      const showPromises = [];
      schedulesResults.forEach((res) => {
        if (res.status === 'fulfilled' && res.value) {
          const { cinemaId, schedules } = res.value;
          schedules.forEach((sched) => {
            showPromises.push(
              api.shows
                .getShows({ scheduleId: sched.scheduleId })
                .then((shows) => {
                  const list = Array.isArray(shows) ? shows : shows?.content || [];
                  return { cinemaId, schedule: sched, shows: list };
                })
                .catch(() => ({ cinemaId, schedule: sched, shows: [] }))
            );
          });
        }
      });

      const showResults = await Promise.all(showPromises);
      if (!isSubscribed) return;

      // Filter relevant shows for this movie & collect unique show IDs for pricing
      const datesSet = new Set();
      const uniqueShowIds = new Set();
      const formatsSet = new Set();
      const rawSlotsList = [];

      showResults.forEach(({ cinemaId, schedule, shows }) => {
        shows.forEach((sh) => {
          const movieMatches =
            String(sh.movieId) === targetMovieId ||
            (sh.movieTitle && sh.movieTitle.trim().toLowerCase() === targetTitle);

          if (movieMatches && sh.showStatus !== 'CANCELLED') {
            const dateIso = sh.showDate || schedule.fromDate;
            if (dateIso) datesSet.add(dateIso);
            uniqueShowIds.add(sh.showId);

            const projName =
              projectionLookup[sh.projectionId] ||
              sh.projectionName ||
              sh.projectionFormat ||
              '2D';
            formatsSet.add(projName);

            const langName =
              releaseLookup[sh.movieReleaseId]?.languageName ||
              sh.languageName ||
              movie.languages?.[0] ||
              'Hindi';

            rawSlotsList.push({
              cinemaId,
              dateIso,
              show: sh,
              projName,
              langName,
            });
          }
        });
      });

      // Fetch pricing for all unique shows concurrently
      const pricingMap = {};
      await Promise.allSettled(
        Array.from(uniqueShowIds).map(async (showId) => {
          try {
            const p = await api.shows.getShowPricing(showId);
            if (Array.isArray(p) && p.length > 0) {
              pricingMap[showId] = p;
            }
          } catch {}
        })
      );

      if (!isSubscribed) return;

      // Build the final slot objects grouped by [dateIso][cinemaId]
      const showMapByDate = {};
      rawSlotsList.forEach(
        ({ cinemaId, dateIso, show: sh, projName, langName }) => {
          let timeStr = '06:00 PM';
          let hour24 = 18;
          if (sh.showStartTime) {
            const parts = String(sh.showStartTime).split(':');
            if (parts.length >= 2) {
              hour24 = parseInt(parts[0], 10);
              const m = parts[1];
              const ampm = hour24 >= 12 ? 'PM' : 'AM';
              const h = hour24 % 12 || 12;
              timeStr = `${String(h).padStart(2, '0')}:${m} ${ampm}`;
            }
          }
          const minutes = parseShowtimeMinutes(timeStr);
          const period =
            minutes < 720
              ? 'Morning'
              : minutes < 960
                ? 'Afternoon'
                : minutes < 1200
                  ? 'Evening'
                  : 'Night';

          const pricing = pricingMap[sh.showId] || [];
          const isPricingPending = !pricing || pricing.length === 0;
          const tiers = !isPricingPending
            ? pricing.map((p) => ({
                name: p.sectionName || 'SEAT',
                price: Number(p.price) || 0,
                statusLabel: 'Available',
                sectionId: p.sectionId,
              }))
            : [];

          const minPrice =
            tiers.length > 0 ? Math.min(...tiers.map((t) => t.price)) : 0;

          const slot = {
            id: `slot-real-${sh.showId}`,
            showId: sh.showId,
            time: timeStr,
            hour24,
            period,
            format: projName,
            languageName: langName,
            auditoriumName: sh.auditoriumName || `Audi ${sh.auditoriumId}`,
            statusKey: 'available',
            seatsRemaining: 16,
            silver: minPrice,
            tiers,
            isPricingPending,
            cancellation: true,
            minutesFromMidnight: minutes,
          };

          if (!showMapByDate[dateIso]) {
            showMapByDate[dateIso] = {};
          }
          if (!showMapByDate[dateIso][cinemaId]) {
            showMapByDate[dateIso][cinemaId] = [];
          }
          showMapByDate[dateIso][cinemaId].push(slot);
        }
      );

      const sortedDates = Array.from(datesSet).sort();
      const discoveredFormats = Array.from(formatsSet);

      setShowsByCinemaAndDate(showMapByDate);
      setAvailableShowDates(sortedDates);
      setAvailableFormats(discoveredFormats);
      setSelectedDateIndex(0);

      // Smart Auto-Fallback: Check initial format match on earliest date
      const targetDate = sortedDates[0];
      if (targetDate) {
        const slotsOnDate = [];
        Object.values(showMapByDate[targetDate] || {}).forEach((cinemaSlots) => {
          slotsOnDate.push(...cinemaSlots);
        });

        const activeFmt =
          initialFormat && initialFormat !== 'All' ? initialFormat : selectedFormat;

        if (activeFmt !== 'All') {
          const matchingCount = slotsOnDate.filter(
            (s) => s.format === activeFmt
          ).length;
          if (slotsOnDate.length > 0 && matchingCount === 0) {
            setSelectedFormat('All');
            setAutoFallbackNotice('Showing all available formats for this movie');
            if (onShowToast) {
              onShowToast('Showing all available formats for this movie', 'info');
            }
          } else {
            setSelectedFormat(activeFmt);
          }
        }
      }

      setLoading(false);
    };

    loadData();

    return () => {
      isSubscribed = false;
    };
  }, [movie?.id, movie?.movieId, selectedCity]);

  // Compute 7-day date strip aligned to earliest available show date
  const dateStrip = useMemo(() => {
    const earliest = availableShowDates[0] || null;
    return buildDateStrip(earliest);
  }, [availableShowDates]);

  // Smart Auto-Fallback when switching dates
  useEffect(() => {
    const activeDate = dateStrip[selectedDateIndex] || dateStrip[0];
    const targetDate = activeDate?.isoDate;
    if (!targetDate || selectedFormat === 'All') return;

    const dateShows = showsByCinemaAndDate[targetDate] || {};
    let totalSlots = 0;
    let matchingSlots = 0;

    Object.values(dateShows).forEach((cinemaSlots) => {
      cinemaSlots.forEach((s) => {
        totalSlots += 1;
        if (s.format === selectedFormat) {
          matchingSlots += 1;
        }
      });
    });

    if (totalSlots > 0 && matchingSlots === 0) {
      setSelectedFormat('All');
      setAutoFallbackNotice(
        `Showing all available formats for ${activeDate.label}`
      );
    }
  }, [selectedDateIndex, dateStrip, showsByCinemaAndDate, selectedFormat]);

  const orderedCinemas = useMemo(() => {
    const query = cinemaQuery.trim().toLowerCase();
    let list = [...allCityCinemas];

    if (showOnlyFocusedCinema && focusedCinemaId) {
      const exactMatch = list.filter((c) => c.id === focusedCinemaId);
      if (exactMatch.length > 0) {
        list = exactMatch;
      }
    } else {
      // Pin favorites or focused cinema near top
      list.sort((a, b) => {
        if (focusedCinemaId && a.id === focusedCinemaId) return -1;
        if (focusedCinemaId && b.id === focusedCinemaId) return 1;
        const aFav = favoriteCinemas.includes(a.id) ? 1 : 0;
        const bFav = favoriteCinemas.includes(b.id) ? 1 : 0;
        return bFav - aFav;
      });
    }

    if (query) {
      list = list.filter(
        (c) =>
          c.name.toLowerCase().includes(query) ||
          c.address.toLowerCase().includes(query)
      );
    }

    return list;
  }, [
    allCityCinemas,
    cinemaQuery,
    favoriteCinemas,
    focusedCinemaId,
    showOnlyFocusedCinema,
  ]);

  // Resolve cinema rows for the active selected date
  const cinemaRows = useMemo(() => {
    if (!movie) return [];
    const activeDate = dateStrip[selectedDateIndex] || dateStrip[0];
    const targetDate = activeDate?.isoDate;
    if (!targetDate) return [];

    const dateShows = showsByCinemaAndDate[targetDate] || {};

    return orderedCinemas
      .map((cinema) => {
        const allSlots = dateShows[cinema.id] || [];
        const filteredSlots = allSlots
          .filter(
            (slot) =>
              (selectedFormat === 'All' || slot.format === selectedFormat) &&
              matchesPriceFilter(slot, priceFilter) &&
              matchesTimeFilter(slot, timeFilter)
          )
          .sort((a, b) => a.minutesFromMidnight - b.minutesFromMidnight);

        return { cinema, slots: filteredSlots };
      })
      .filter((row) => row.slots.length > 0);
  }, [
    orderedCinemas,
    movie,
    dateStrip,
    selectedDateIndex,
    showsByCinemaAndDate,
    selectedFormat,
    priceFilter,
    timeFilter,
  ]);

  const focusedCinemaObj = focusedCinemaId
    ? allCityCinemas.find((c) => c.id === focusedCinemaId)
    : null;

  const hasActiveFilters =
    priceFilter !== 'All Prices' ||
    timeFilter !== 'All Times' ||
    cinemaQuery.trim().length > 0 ||
    selectedFormat !== 'All' ||
    (showOnlyFocusedCinema && Boolean(focusedCinemaId));

  const handleResetFilters = () => {
    setPriceFilter('All Prices');
    setTimeFilter('All Times');
    setCinemaQuery('');
    setSelectedFormat('All');
    setShowOnlyFocusedCinema(false);
    setAutoFallbackNotice(null);
  };

  const handleOpenSeatModal = (cinema, slot) => {
    setActiveTooltipId(null);
    setSeatCount(2);
    setSeatModalContext({ cinema, slot });
  };

  const handleConfirmSeatCount = () => {
    if (!seatModalContext || !movie) return;
    const { cinema, slot } = seatModalContext;
    const activeDate = dateStrip[selectedDateIndex] || dateStrip[0];
    setSeatModalContext(null);
    if (onSelectSeatCountComplete) {
      onSelectSeatCountComplete({
        movie,
        cinema,
        date: activeDate,
        showtime: slot,
        language: slot.languageName || selectedLanguage,
        format: slot.format,
        seatCount,
      });
    }
  };

  if (!movie) return null;

  return (
    <div className="w-full min-h-[75vh] bg-[#0B0F19] pb-16">
      {/* Sticky Movie Summary & Language/Format Header */}
      <div className="bg-[#0F1420] border-b border-white/10">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 py-5 space-y-4">
          <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4">
            <div className="space-y-2">
              <button
                type="button"
                onClick={() =>
                  onBackToMovieDetails && onBackToMovieDetails(movie)
                }
                className="inline-flex items-center gap-2 text-xs sm:text-sm font-semibold text-slate-300 hover:text-rose-400 transition-colors cursor-pointer"
              >
                <ArrowLeft className="w-4 h-4" />
                <span>Back to {movie.title}</span>
              </button>

              <div className="flex flex-wrap items-center gap-2.5 sm:gap-3">
                <h1 className="text-xl sm:text-2xl lg:text-3xl font-extrabold text-white tracking-tight">
                  {movie.title}
                </h1>
                <span className="px-2 py-0.5 rounded-md border border-white/25 bg-white/5 text-[11px] font-bold text-slate-200">
                  {movie.certification}
                </span>
                <span className="inline-flex items-center gap-1 text-xs text-slate-400">
                  <Clock className="w-3.5 h-3.5 text-slate-400" />
                  {movie.duration}
                </span>
              </div>

              <div className="flex flex-wrap items-center gap-1.5">
                {movie.genres?.map((genre) => (
                  <span
                    key={genre}
                    className="px-2.5 py-0.5 rounded-full bg-white/5 border border-white/10 text-[11px] font-medium text-slate-300"
                  >
                    {genre}
                  </span>
                ))}
              </div>
            </div>

            {/* Inline Language & Format Switcher */}
            <div className="relative shrink-0" ref={langDropdownRef}>
              <button
                type="button"
                onClick={() => setIsLangFormatOpen((prev) => !prev)}
                aria-expanded={isLangFormatOpen}
                aria-label="Switch language and screen format"
                className="inline-flex items-center gap-2.5 px-4 py-2.5 rounded-xl bg-[#161D2F] hover:bg-[#1E263D] border border-white/15 text-sm font-bold text-white transition-all shadow-lg cursor-pointer"
              >
                <span className="text-rose-400">{selectedLanguage}</span>
                <span className="text-slate-500">•</span>
                <span>
                  {selectedFormat === 'All' ? 'All Formats' : selectedFormat}
                </span>
                <ChevronDown
                  className={`w-4 h-4 text-slate-400 transition-transform ${
                    isLangFormatOpen ? 'rotate-180' : ''
                  }`}
                />
              </button>

              {isLangFormatOpen && (
                <div className="absolute right-0 mt-2 w-80 rounded-2xl bg-[#0F1420] border border-white/15 shadow-2xl shadow-black/80 p-4 space-y-4 z-30">
                  <div className="space-y-2">
                    <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                      Audio Language
                    </div>
                    <div className="flex flex-wrap gap-2">
                      {movie.languages?.map((lang) => {
                        const active = lang === selectedLanguage;
                        return (
                          <button
                            key={lang}
                            type="button"
                            onClick={() => setSelectedLanguage(lang)}
                            className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 cursor-pointer ${
                              active
                                ? 'bg-rose-500 text-white shadow-md shadow-rose-500/25'
                                : 'bg-white/5 text-slate-300 hover:bg-white/10 border border-white/10'
                            }`}
                          >
                            {active && <Check className="w-3 h-3" />}
                            <span>{lang}</span>
                          </button>
                        );
                      })}
                    </div>
                  </div>

                  <div className="space-y-2 border-t border-white/10 pt-3">
                    <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                      Screen Format
                    </div>
                    <div className="flex flex-wrap gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          setSelectedFormat('All');
                          setAutoFallbackNotice(null);
                          setIsLangFormatOpen(false);
                        }}
                        className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 cursor-pointer ${
                          selectedFormat === 'All'
                            ? 'bg-indigo-500 text-white shadow-md shadow-indigo-500/25'
                            : 'bg-white/5 text-slate-300 hover:bg-white/10 border border-white/10'
                        }`}
                      >
                        {selectedFormat === 'All' && (
                          <Check className="w-3 h-3" />
                        )}
                        <span>All Formats</span>
                      </button>

                      {availableFormats.map((fmt) => {
                        const active = fmt === selectedFormat;
                        return (
                          <button
                            key={fmt}
                            type="button"
                            onClick={() => {
                              setSelectedFormat(fmt);
                              setAutoFallbackNotice(null);
                              setIsLangFormatOpen(false);
                            }}
                            className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-all flex items-center gap-1.5 cursor-pointer ${
                              active
                                ? 'bg-indigo-500 text-white shadow-md shadow-indigo-500/25'
                                : 'bg-white/5 text-slate-300 hover:bg-white/10 border border-white/10'
                            }`}
                          >
                            {active && <Check className="w-3 h-3" />}
                            <span>{fmt}</span>
                          </button>
                        );
                      })}
                    </div>
                  </div>
                </div>
              )}
            </div>
          </div>

          {/* 7-Day Date Carousel */}
          <div className="pt-2 flex items-center gap-2.5 overflow-x-auto pb-1 no-scrollbar">
            <div className="hidden sm:flex items-center gap-1.5 text-xs font-semibold text-slate-400 pr-2 shrink-0">
              <CalendarDays className="w-4 h-4 text-rose-400" />
              <span>Select Date</span>
            </div>
            {dateStrip.map((d) => {
              const isSelected = d.index === selectedDateIndex;
              const hasShows = availableShowDates.includes(d.isoDate);

              return (
                <button
                  key={d.isoDate}
                  type="button"
                  onClick={() => {
                    setSelectedDateIndex(d.index);
                    setAutoFallbackNotice(null);
                  }}
                  aria-pressed={isSelected}
                  className={`min-w-[82px] px-3.5 py-2.5 rounded-xl border text-center transition-all shrink-0 cursor-pointer ${
                    isSelected
                      ? 'bg-gradient-to-br from-rose-500 to-rose-600 border-rose-400 text-white shadow-lg shadow-rose-500/25'
                      : hasShows
                        ? 'bg-[#161D2F] border-white/20 text-slate-200 hover:border-white/40 hover:text-white'
                        : 'bg-[#161D2F]/50 border-white/5 text-slate-400 hover:border-white/15'
                  }`}
                >
                  <div
                    className={`text-[10px] font-bold tracking-wider ${
                      isSelected ? 'text-rose-100' : 'text-slate-400'
                    }`}
                  >
                    {d.dayName}
                  </div>
                  <div className="text-base sm:text-lg font-extrabold leading-tight">
                    {d.dateNum}
                  </div>
                  <div
                    className={`text-[10px] font-semibold ${
                      isSelected ? 'text-rose-100' : 'text-slate-400'
                    }`}
                  >
                    {d.monthName}
                  </div>
                  {d.tag && (
                    <div
                      className={`mt-0.5 text-[9px] font-bold uppercase tracking-wider ${
                        isSelected ? 'text-white' : 'text-rose-400'
                      }`}
                    >
                      ({d.tag})
                    </div>
                  )}
                  {hasShows && !isSelected && (
                    <div className="mt-1 w-1.5 h-1.5 rounded-full bg-emerald-400 mx-auto" />
                  )}
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* Showtime Filter Bar + Availability Legend */}
      <div className="bg-[#121826]/95 border-b border-white/10 sticky top-[68px] sm:top-[76px] z-20 backdrop-blur-md">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 py-3.5 flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3.5">
          <div className="flex flex-wrap items-center gap-2.5">
            {/* Cinema Venue Search */}
            <div className="relative min-w-[200px] sm:min-w-[230px]">
              <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={cinemaQuery}
                onChange={(e) => setCinemaQuery(e.target.value)}
                placeholder={`Filter cinemas in ${selectedCity}...`}
                aria-label={`Filter cinemas in ${selectedCity}`}
                className="w-full bg-[#0B0F19] border border-white/10 rounded-xl pl-8 pr-7 py-2 text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-rose-500"
              />
              {cinemaQuery && (
                <button
                  type="button"
                  onClick={() => setCinemaQuery('')}
                  aria-label="Clear cinema search"
                  className="absolute right-2 top-1/2 -translate-y-1/2 text-slate-400 hover:text-white cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
            </div>

            {/* Screen Format Dropdown Filter */}
            <div className="flex items-center gap-1.5 bg-[#0B0F19] border border-white/10 rounded-xl px-3 py-1.5">
              <Sparkles className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
              <select
                value={selectedFormat}
                onChange={(e) => {
                  setSelectedFormat(e.target.value);
                  setAutoFallbackNotice(null);
                }}
                aria-label="Filter by projection format"
                className="bg-transparent text-xs font-semibold text-slate-200 focus:outline-none cursor-pointer pr-1"
              >
                <option value="All" className="bg-[#0F1420] text-white">
                  All Formats
                </option>
                {availableFormats.map((fmt) => (
                  <option
                    key={fmt}
                    value={fmt}
                    className="bg-[#0F1420] text-white"
                  >
                    {fmt}
                  </option>
                ))}
              </select>
            </div>

            {/* Price Tier Dropdown */}
            <div className="flex items-center gap-1.5 bg-[#0B0F19] border border-white/10 rounded-xl px-3 py-1.5">
              <SlidersHorizontal className="w-3.5 h-3.5 text-rose-400 shrink-0" />
              <select
                value={priceFilter}
                onChange={(e) => setPriceFilter(e.target.value)}
                aria-label="Filter by price range"
                className="bg-transparent text-xs font-semibold text-slate-200 focus:outline-none cursor-pointer pr-1"
              >
                {PRICE_FILTERS.map((opt) => (
                  <option
                    key={opt}
                    value={opt}
                    className="bg-[#0F1420] text-white"
                  >
                    {opt}
                  </option>
                ))}
              </select>
            </div>

            {/* Showtime Period Dropdown */}
            <div className="flex items-center gap-1.5 bg-[#0B0F19] border border-white/10 rounded-xl px-3 py-1.5">
              <Clock className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
              <select
                value={timeFilter}
                onChange={(e) => setTimeFilter(e.target.value)}
                aria-label="Filter by preferred showtime"
                className="bg-transparent text-xs font-semibold text-slate-200 focus:outline-none cursor-pointer pr-1"
              >
                {TIME_FILTERS.map((opt) => (
                  <option
                    key={opt}
                    value={opt}
                    className="bg-[#0F1420] text-white"
                  >
                    {opt}
                  </option>
                ))}
              </select>
            </div>

            {selectedFormat !== 'All' && (
              <button
                type="button"
                onClick={() => {
                  setSelectedFormat('All');
                  setAutoFallbackNotice(null);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-indigo-500/15 hover:bg-indigo-500 text-indigo-200 hover:text-white border border-indigo-500/35 text-xs font-bold transition-all cursor-pointer"
              >
                <Sparkles className="w-3 h-3" />
                <span>Show All Formats</span>
              </button>
            )}

            {hasActiveFilters && (
              <button
                type="button"
                onClick={handleResetFilters}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-xs font-semibold text-slate-300 hover:text-white transition-colors cursor-pointer"
              >
                <RotateCcw className="w-3 h-3" />
                <span>Reset</span>
              </button>
            )}
          </div>

          {/* Availability Status Legend */}
          <div className="flex flex-wrap items-center gap-4 text-[11px] font-bold tracking-wider text-slate-400">
            <span className="inline-flex items-center gap-1.5">
              <span className="w-2.5 h-2.5 rounded-full bg-emerald-400" />
              <span>AVAILABLE</span>
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="w-2.5 h-2.5 rounded-full bg-amber-400" />
              <span>FAST FILLING</span>
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="w-2.5 h-2.5 rounded-full bg-rose-400" />
              <span>ALMOST FULL</span>
            </span>
          </div>
        </div>
      </div>

      {/* Auto-Fallback Pill Notice */}
      {autoFallbackNotice && (
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 pt-4">
          <div className="rounded-2xl bg-indigo-500/10 border border-indigo-500/30 px-4 py-3 flex items-center justify-between gap-3 text-xs sm:text-sm text-indigo-200">
            <div className="flex items-center gap-2">
              <Sparkles className="w-4 h-4 text-indigo-400 shrink-0" />
              <span>{autoFallbackNotice}</span>
            </div>
            <button
              type="button"
              onClick={() => setAutoFallbackNotice(null)}
              className="text-slate-400 hover:text-white cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* Focused Cinema Banner when entered directly from Cinemas tab */}
      {showOnlyFocusedCinema && focusedCinemaObj && (
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 pt-5">
          <div className="rounded-2xl bg-indigo-500/10 border border-indigo-500/30 px-4 py-3 flex flex-wrap items-center justify-between gap-3">
            <div className="text-xs sm:text-sm text-indigo-200">
              Showing schedule for{' '}
              <span className="font-bold text-white">
                {focusedCinemaObj.name}
              </span>
            </div>
            <button
              type="button"
              onClick={() => setShowOnlyFocusedCinema(false)}
              className="px-3 py-1.5 rounded-xl bg-indigo-500 hover:bg-indigo-600 text-white text-xs font-bold transition-colors cursor-pointer"
            >
              Show all {allCityCinemas.length} venues in {selectedCity}
            </button>
          </div>
        </div>
      )}

      {/* Nearby Radius Bar when GPS location is active */}
      {userLocation && (
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 pt-4">
          <div className="flex flex-wrap items-center justify-between gap-3 p-3 rounded-2xl bg-indigo-500/10 border border-indigo-500/20 text-xs">
            <div className="flex items-center gap-2 text-indigo-200">
              <MapPin className="w-4 h-4 text-rose-400" />
              <span className="font-semibold text-white">Cinemas near GPS:</span>
              <span className="text-slate-300">Filter radius:</span>
              <div className="flex items-center gap-1.5">
                {['All', '5 km', '10 km', '25 km'].map((rad) => {
                  const isActive = (nearbyRadius || 'All') === rad;
                  return (
                    <button
                      key={rad}
                      type="button"
                      onClick={() => onRadiusChange && onRadiusChange(rad)}
                      className={`px-2.5 py-1 rounded-lg font-bold text-[11px] transition-all cursor-pointer ${
                        isActive
                          ? 'bg-rose-500 text-white shadow-sm'
                          : 'bg-white/5 hover:bg-white/10 text-slate-300'
                      }`}
                    >
                      {rad}
                    </button>
                  );
                })}
              </div>
            </div>

            {onClearLocation && (
              <button
                type="button"
                onClick={onClearLocation}
                className="text-slate-400 hover:text-white underline text-[11px] cursor-pointer"
              >
                Clear Location
              </button>
            )}
          </div>
        </div>
      )}

      {/* Cinemas & Showtime Slot Matrix */}
      <div className="max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 pt-6 space-y-4">
        {loading ? (
          <div className="rounded-3xl bg-[#131926] border border-white/10 p-12 text-center space-y-3">
            <Loader2 className="w-8 h-8 text-rose-500 animate-spin mx-auto" />
            <p className="text-sm font-semibold text-slate-300">
              Loading live showtimes for {movie.title}...
            </p>
          </div>
        ) : cinemaRows.length > 0 ? (
          cinemaRows.map(({ cinema, slots }) => {
            const isFav = favoriteCinemas.includes(cinema.id);
            return (
              <div
                key={cinema.id}
                data-cinema-id={cinema.id}
                className="rounded-2xl bg-[#131926] border border-white/10 p-5 sm:p-6 transition-colors hover:border-white/20 overflow-visible"
              >
                <div className="flex flex-col lg:flex-row lg:items-start gap-6">
                  {/* Left Venue Column */}
                  <div className="lg:w-[32%] shrink-0 space-y-2.5">
                    <div className="flex items-start justify-between gap-3">
                      <div className="space-y-1">
                        <div className="flex items-center gap-2 flex-wrap">
                          <h2 className="text-base sm:text-lg font-bold text-white leading-snug">
                            {cinema.name}
                          </h2>
                          {cinema.distanceKm != null && (
                            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-bold bg-indigo-500/15 border border-indigo-500/30 text-indigo-300">
                              <MapPin className="w-3 h-3 text-indigo-400" />
                              {cinema.distanceKm} km away
                            </span>
                          )}
                        </div>
                        <p className="text-xs text-slate-400 flex items-center gap-1.5">
                          <MapPin className="w-3.5 h-3.5 text-rose-400 shrink-0" />
                          <span>{cinema.address}</span>
                        </p>
                      </div>

                      <button
                        type="button"
                        onClick={() =>
                          onToggleFavoriteCinema &&
                          onToggleFavoriteCinema(cinema)
                        }
                        aria-label={
                          isFav
                            ? `Remove ${cinema.name} from favorites`
                            : `Add ${cinema.name} to favorites`
                        }
                        aria-pressed={isFav}
                        className={`p-2 rounded-xl border transition-all shrink-0 cursor-pointer ${
                          isFav
                            ? 'bg-rose-500/15 border-rose-500/40 text-rose-400'
                            : 'bg-white/5 border-white/10 text-slate-400 hover:text-rose-400 hover:border-rose-500/30'
                        }`}
                      >
                        <Heart
                          className={`w-4 h-4 ${
                            isFav ? 'fill-rose-500 text-rose-500' : ''
                          }`}
                        />
                      </button>
                    </div>

                    {/* Venue Amenity Badges */}
                    <div className="flex flex-wrap items-center gap-2 pt-1">
                      {(cinema.amenities || ['M-Ticket', 'Laser 4K']).map(
                        (amenity) => {
                          const Icon = AMENITY_ICONS[amenity] || Sparkles;
                          return (
                            <span
                              key={amenity}
                              className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-white/5 border border-white/5 text-[11px] font-medium text-slate-300"
                            >
                              <Icon className="w-3 h-3 text-emerald-400" />
                              <span>{amenity}</span>
                            </span>
                          );
                        }
                      )}
                    </div>
                  </div>

                  {/* Right Showtime Slots Grid */}
                  <div className="flex-1 flex flex-wrap gap-3 items-start">
                    {slots.map((slot) => {
                      const statusStyle =
                        SLOT_STATUS_STYLES[slot.statusKey] ||
                        SLOT_STATUS_STYLES.available;
                      const isTooltipVisible = activeTooltipId === slot.id;

                      return (
                        <div
                          key={slot.id}
                          className="relative group"
                          onMouseEnter={() => setActiveTooltipId(slot.id)}
                          onMouseLeave={() =>
                            setActiveTooltipId((curr) =>
                              curr === slot.id ? null : curr
                            )
                          }
                        >
                          <button
                            type="button"
                            disabled={slot.isPricingPending}
                            onFocus={() => setActiveTooltipId(slot.id)}
                            onBlur={() =>
                              setActiveTooltipId((curr) =>
                                curr === slot.id ? null : curr
                              )
                            }
                            onClick={() =>
                              !slot.isPricingPending &&
                              handleOpenSeatModal(cinema, slot)
                            }
                            className={`min-w-[122px] px-3.5 py-2.5 rounded-xl border text-center transition-all ${
                              slot.isPricingPending
                                ? 'bg-white/5 border-white/10 text-slate-500 cursor-not-allowed opacity-60'
                                : `cursor-pointer ${statusStyle.button}`
                            }`}
                          >
                            <div className="text-xs sm:text-sm font-extrabold tracking-tight">
                              {slot.time}
                            </div>
                            <div className="mt-0.5 flex items-center justify-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide opacity-90">
                              <span>{slot.format}</span>
                              <span>•</span>
                              <span>
                                {slot.isPricingPending
                                  ? 'Pricing Pending'
                                  : `₹${slot.tiers[0]?.price ?? 0}`}
                              </span>
                            </div>
                          </button>

                          {slot.cancellation && (
                            <div className="mt-1 text-[10px] text-center text-slate-400 font-medium">
                              Cancellation available
                            </div>
                          )}

                          {/* Tier Breakdown Hover/Focus Tooltip */}
                          {isTooltipVisible && (
                            <div
                              role="tooltip"
                              className="hidden sm:block absolute bottom-full left-1/2 -translate-x-1/2 mb-2.5 w-64 rounded-xl bg-[#0B0F19] border border-white/15 shadow-2xl shadow-black/90 p-3 z-40 pointer-events-none"
                            >
                              <div className="flex items-center justify-between text-[11px] font-bold pb-2 border-b border-white/10">
                                <span className={statusStyle.badgeText}>
                                  {statusStyle.label}
                                </span>
                                <span className="text-slate-300">
                                  {slot.isPricingPending
                                    ? 'Pricing Pending'
                                    : `${slot.seatsRemaining} seats left`}
                                </span>
                              </div>
                              <div className="pt-2 space-y-1.5">
                                {slot.isPricingPending ? (
                                  <p className="text-xs text-amber-400 font-semibold py-1 text-center">
                                    Pricing Pending
                                  </p>
                                ) : (
                                  slot.tiers.map((tier) => (
                                    <div
                                      key={tier.name}
                                      className="flex items-center justify-between text-xs"
                                    >
                                      <span className="font-semibold text-slate-200">
                                        {tier.name}
                                      </span>
                                      <div className="text-right">
                                        <span className="font-bold text-white mr-2">
                                          ₹{tier.price}
                                        </span>
                                        <span
                                          className={`text-[10px] font-semibold ${
                                            tier.statusLabel === 'Almost Full'
                                              ? 'text-rose-400'
                                              : tier.statusLabel === 'Filling Fast'
                                                ? 'text-amber-400'
                                                : 'text-emerald-400'
                                          }`}
                                        >
                                          {tier.statusLabel}
                                        </span>
                                      </div>
                                    </div>
                                  ))
                                )}
                              </div>
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                </div>
              </div>
            );
          })
        ) : (
          <div className="rounded-3xl bg-[#131926] border border-white/10 p-10 text-center space-y-4">
            <SlidersHorizontal className="w-9 h-9 text-slate-500 mx-auto" />
            <div className="space-y-1">
              <h3 className="text-lg font-bold text-white">
                No matching showtimes found
              </h3>
              <p className="text-sm text-slate-400 max-w-md mx-auto">
                No shows in {selectedCity} matched your selected price range,
                preferred time slot, or venue filter.
              </p>
            </div>
            <div className="flex flex-wrap items-center justify-center gap-3">
              <button
                type="button"
                onClick={handleResetFilters}
                className="px-5 py-2.5 rounded-xl bg-rose-500 hover:bg-rose-600 text-white text-sm font-bold transition-colors cursor-pointer"
              >
                Reset Showtime Filters
              </button>
              {userLocation && nearbyRadius !== 'All' && onRadiusChange && (
                <button
                  type="button"
                  onClick={() => onRadiusChange('All')}
                  id="btn-expand-all-cinemas"
                  className="px-5 py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-sm font-bold transition-colors cursor-pointer"
                >
                  Expand to All Cinemas
                </button>
              )}
            </div>
          </div>
        )}
      </div>

      {/* "How Many Seats?" Consumer Selection Modal */}
      {seatModalContext && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-sm"
          role="dialog"
          aria-modal="true"
          aria-label="How Many Seats?"
          onClick={() => setSeatModalContext(null)}
        >
          <div
            className="w-full max-w-lg rounded-3xl bg-[#0F1420] border border-white/15 shadow-2xl shadow-black overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            {/* Modal Header */}
            <div className="px-6 py-4 border-b border-white/10 flex items-center justify-between">
              <div>
                <h2 className="text-lg font-extrabold text-white">
                  How Many Seats?
                </h2>
                <p className="text-xs text-slate-400 mt-0.5 truncate max-w-[340px]">
                  {movie.title} • {seatModalContext.cinema.name} •{' '}
                  {seatModalContext.slot.time}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSeatModalContext(null)}
                aria-label="Close seat count modal"
                className="p-2 rounded-full text-slate-400 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {/* Modal Body */}
            <div className="p-6 space-y-6">
              {/* Dynamic Vehicle Illustration */}
              <div className="flex flex-col items-center justify-center py-2">
                <SeatTransportIllustration count={seatCount} />
                <span className="mt-2 text-xs font-semibold text-slate-300">
                  {seatCount} {seatCount === 1 ? 'Ticket' : 'Tickets'} •{' '}
                  {seatModalContext.slot.languageName || selectedLanguage} (
                  {seatModalContext.slot.format})
                </span>
              </div>

              {/* 1-10 Seat Count Selector */}
              <div className="grid grid-cols-5 sm:grid-cols-10 gap-2">
                {Array.from({ length: 10 }, (_, idx) => idx + 1).map((num) => {
                  const selected = num === seatCount;
                  return (
                    <button
                      key={num}
                      type="button"
                      onClick={() => setSeatCount(num)}
                      aria-pressed={selected}
                      aria-label={`Select ${num} ${num === 1 ? 'seat' : 'seats'}`}
                      className={`h-10 rounded-xl text-sm font-bold transition-all cursor-pointer ${
                        selected
                          ? 'bg-rose-500 text-white shadow-lg shadow-rose-500/30 scale-105'
                          : 'bg-white/5 hover:bg-white/10 text-slate-300 border border-white/10'
                      }`}
                    >
                      {num}
                    </button>
                  );
                })}
              </div>

              {/* Tier Pricing Overview */}
              <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5 pt-2 border-t border-white/10">
                {seatModalContext.slot.tiers.map((tier) => (
                  <div
                    key={tier.name}
                    className="rounded-xl bg-[#161D2F] border border-white/10 p-3 text-center space-y-1"
                  >
                    <div className="text-[10px] font-bold tracking-wider text-slate-400">
                      {tier.name}
                    </div>
                    <div className="text-sm font-extrabold text-white">
                      ₹{tier.price}
                    </div>
                    <div
                      className={`text-[10px] font-semibold ${
                        tier.statusLabel === 'Almost Full'
                          ? 'text-rose-400'
                          : tier.statusLabel === 'Filling Fast'
                            ? 'text-amber-400'
                            : 'text-emerald-400'
                      }`}
                    >
                      {tier.statusLabel}
                    </div>
                  </div>
                ))}
              </div>

              {/* Confirm CTA */}
              <button
                type="button"
                onClick={handleConfirmSeatCount}
                className="w-full py-3.5 rounded-2xl bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600 hover:opacity-95 text-white font-bold text-sm shadow-xl shadow-rose-500/25 transition-all cursor-pointer"
              >
                Select Seats
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
