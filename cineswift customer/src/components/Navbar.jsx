import React, { useState, useRef, useEffect } from 'react';
import {
  Ticket,
  MapPin,
  Search,
  X,
  User,
  LogOut,
  ChevronDown,
  Sparkles,
  Film,
  Building2,
  Check,
  TrendingUp,
} from 'lucide-react';
import {
  POPULAR_CITIES,
  ALL_CITIES,
} from '../constants/cities';

/**
 * BookMyShow-Style Consumer Header & Secondary Category Navigation Strip
 */
export default function Navbar({
  currentUser = null,
  selectedCity = 'Gwalior',
  searchQuery = '',
  activeCategory = 'Movies',
  movies = [],
  cinemas = [],
  userLocation = null,
  onLocationDetected,
  onClearLocation,
  onShowToast,
  onCategoryChange,
  onSearchChange,
  onSearchClear,
  onSelectMovie,
  onCitySelect,
  onLogoClick,
  onOpenAuth,
  onLogout,
  onOpenProfile,
  onMyTicketsClick,
  onQuickFormatSelect,
}) {
  const [isCityPickerOpen, setIsCityPickerOpen] = useState(false);
  const [citySearch, setCitySearch] = useState('');
  const [isSearchOpen, setIsSearchOpen] = useState(false);
  const [isLocating, setIsLocating] = useState(false);

  const cityPickerRef = useRef(null);
  const desktopSearchRef = useRef(null);
  const mobileSearchRef = useRef(null);

  // Reset city filter whenever the city picker closes
  useEffect(() => {
    if (!isCityPickerOpen) {
      setCitySearch('');
    }
  }, [isCityPickerOpen]);

  // Close popovers on outside click or Escape
  useEffect(() => {
    const handleClickOutside = (e) => {
      if (cityPickerRef.current && !cityPickerRef.current.contains(e.target)) {
        setIsCityPickerOpen(false);
      }
      const insideDesktop =
        desktopSearchRef.current && desktopSearchRef.current.contains(e.target);
      const insideMobile =
        mobileSearchRef.current && mobileSearchRef.current.contains(e.target);
      if (!insideDesktop && !insideMobile) {
        setIsSearchOpen(false);
      }
    };

    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        setIsCityPickerOpen(false);
        setIsSearchOpen(false);
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  // Brand logo click resets active search filters and returns to Movies view
  const handleLogoClick = (e) => {
    if (e) e.preventDefault();
    setIsCityPickerOpen(false);
    setIsSearchOpen(false);
    if (onLogoClick) {
      onLogoClick();
    }
  };

  // City selection updates state, persists in localStorage, closes picker
  const handleCitySelect = (cityName) => {
    setIsCityPickerOpen(false);
    setCitySearch('');
    if (onCitySelect) {
      onCitySelect(cityName);
    }
  };

  // Browser Geolocation: High-accuracy GPS detection
  const handleDetectLocation = () => {
    if (!navigator?.geolocation) {
      if (onShowToast) {
        onShowToast('Geolocation is not supported by your browser', 'error');
      }
      return;
    }
    setIsLocating(true);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setIsLocating(false);
        setIsCityPickerOpen(false);
        const coords = {
          latitude: pos.coords.latitude,
          longitude: pos.coords.longitude,
        };
        if (onLocationDetected) {
          onLocationDetected(coords);
        }
      },
      (err) => {
        setIsLocating(false);
        console.warn('Geolocation access error:', err);
        if (onShowToast) {
          onShowToast('Location access denied. Please select your city manually.', 'warning');
        }
      },
      { enableHighAccuracy: true, timeout: 10000, maximumAge: 60000 }
    );
  };

  const handleClearLocationClick = () => {
    setIsCityPickerOpen(false);
    if (onClearLocation) {
      onClearLocation();
    }
  };

  // Controlled search input handler
  const handleSearchChange = (e) => {
    const value = e.target.value;
    if (onSearchChange) {
      onSearchChange(value);
    }
    setIsSearchOpen(true);
  };

  // Reset search query
  const handleSearchClear = () => {
    if (onSearchClear) {
      onSearchClear();
    } else if (onSearchChange) {
      onSearchChange('');
    }
    setIsSearchOpen(false);
  };

  // Apply a Quick Format pill from empty-search trending dropdown
  const handleQuickFormatPick = (format) => {
    setIsSearchOpen(false);
    if (onQuickFormatSelect) {
      onQuickFormatSelect(format);
    }
  };

  // Select a movie from live search dropdown
  const handleSelectMovie = (movie) => {
    setIsSearchOpen(false);
    if (onSelectMovie) {
      onSelectMovie(movie);
    }
  };

  // User sign out handler
  const handleLogout = () => {
    if (onLogout) {
      onLogout();
    }
  };

  // Filter cities only when user types in city search input
  const normalizedCityQuery = citySearch.trim().toLowerCase();
  const filteredCities = normalizedCityQuery
    ? ALL_CITIES.filter(
        (c) =>
          c.name.toLowerCase().includes(normalizedCityQuery) ||
          c.state.toLowerCase().includes(normalizedCityQuery)
      )
    : [];

  const movieList = Array.isArray(movies) ? movies : [];

  // Live search matches across movies and formats
  const normalizedQuery = searchQuery.trim().toLowerCase();
  const matchingMovies = normalizedQuery
    ? movieList.filter((movie) => {
        return (
          movie.title?.toLowerCase().includes(normalizedQuery) ||
          movie.genres?.some((g) => g.toLowerCase().includes(normalizedQuery)) ||
          movie.formats?.some((f) => f.toLowerCase().includes(normalizedQuery)) ||
          movie.languages?.some((l) => l.toLowerCase().includes(normalizedQuery))
        );
      })
    : [];

  // Matching venues in selected city
  const cityCinemas = Array.isArray(cinemas)
    ? cinemas.filter((c) => (c.city || '').toLowerCase() === (selectedCity || '').toLowerCase())
    : [];

  const matchingCinemas = normalizedQuery
    ? cityCinemas.filter(
        (cinema) =>
          cinema.name?.toLowerCase().includes(normalizedQuery) ||
          cinema.address?.toLowerCase().includes(normalizedQuery) ||
          cinema.formats?.some((f) => f.toLowerCase().includes(normalizedQuery))
      )
    : [];

  // Consumer category tabs
  const leftTabs = [
    { key: 'Movies', label: 'Movies' },
    { key: 'Cinemas', label: `Cinemas in ${selectedCity}` },
    { key: 'IMAX & 4DX', label: 'IMAX & 4DX' },
    { key: 'Trailers', label: 'Trailers' },
    { key: 'Upcoming Releases', label: 'Upcoming Releases' },
  ];

  const userFullName =
    currentUser?.fullName ||
    currentUser?.email ||
    '';

  const userInitial = (
    currentUser?.fullName ||
    currentUser?.email ||
    'U'
  )
    .trim()
    .charAt(0)
    .toUpperCase();

  const quickFormats = Array.from(
    new Set(movieList.flatMap((m) => m.formats || []).filter(Boolean))
  ).slice(0, 5);
  const trendingMovies = movieList.filter((m) => !m.isUpcoming).slice(0, 4);

  // Reusable Search Dropdown Panel
  const renderSearchDropdown = () => {
    if (!isSearchOpen) return null;

    if (!normalizedQuery) {
      return (
        <div
          role="listbox"
          aria-label="Trending searches and quick format filters"
          className="absolute left-0 right-0 mt-2 rounded-2xl bg-[#0F1420] border border-white/15 shadow-2xl shadow-black/80 overflow-hidden z-50"
        >
          <div className="max-h-[440px] overflow-y-auto divide-y divide-white/5">
            {/* Quick Format Filters */}
            <div className="p-3.5 space-y-2.5">
              <div className="flex items-center gap-1.5 px-1 text-[11px] font-bold uppercase tracking-wider text-slate-400">
                <Sparkles className="w-3.5 h-3.5 text-rose-400" />
                <span>Quick Format Filters</span>
              </div>
              <div className="flex flex-wrap gap-2 px-1">
                {quickFormats.map((fmt) => (
                  <button
                    key={fmt}
                    type="button"
                    onClick={() => handleQuickFormatPick(fmt)}
                    className="px-3 py-1.5 rounded-full bg-rose-500/10 hover:bg-rose-500 text-rose-200 hover:text-white border border-rose-500/25 hover:border-rose-400 text-xs font-semibold transition-all cursor-pointer"
                  >
                    {fmt}
                  </button>
                ))}
              </div>
            </div>

            {/* Trending Movies in Selected City */}
            <div className="p-2.5 space-y-1">
              <div className="flex items-center gap-1.5 px-2.5 py-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-400">
                <TrendingUp className="w-3.5 h-3.5 text-amber-400" />
                <span>Trending Movies in {selectedCity}</span>
              </div>
              {trendingMovies.map((movie) => (
                <button
                  key={movie.id}
                  type="button"
                  role="option"
                  onClick={() => handleSelectMovie(movie)}
                  className="w-full text-left p-2.5 rounded-xl hover:bg-white/5 transition-colors flex items-center gap-3.5 group cursor-pointer"
                >
                  <img
                    src={movie.posterImage}
                    alt={movie.title}
                    className="w-10 h-14 rounded-lg object-cover border border-white/10 shrink-0 bg-[#161D2F]"
                  />
                  <div className="flex-1 min-w-0 space-y-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-sm font-bold text-slate-100 group-hover:text-rose-400 transition-colors truncate">
                        {movie.title}
                      </span>
                    </div>
                    <div className="flex flex-wrap items-center gap-1">
                      {movie.formats.slice(0, 3).map((fmt) => (
                        <span
                          key={fmt}
                          className="px-1.5 py-0.5 rounded bg-rose-500/10 border border-rose-500/20 text-rose-300 text-[10px] font-semibold"
                        >
                          {fmt}
                        </span>
                      ))}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          </div>
        </div>
      );
    }

    return (
      <div
        role="listbox"
        aria-label="Search suggestions"
        className="absolute left-0 right-0 mt-2 rounded-2xl bg-[#0F1420] border border-white/15 shadow-2xl shadow-black/80 overflow-hidden z-50"
      >
        <div className="max-h-[420px] overflow-y-auto divide-y divide-white/5">
          {matchingMovies.length > 0 ? (
            <div className="p-2 space-y-1">
              <div className="px-3 py-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-400">
                Movies
              </div>
              {matchingMovies.map((movie) => (
                <button
                  key={movie.id}
                  type="button"
                  role="option"
                  onClick={() => handleSelectMovie(movie)}
                  className="w-full text-left p-2.5 rounded-xl hover:bg-white/5 transition-colors flex items-center gap-3.5 group cursor-pointer"
                >
                  <img
                    src={movie.posterImage}
                    alt={movie.title}
                    className="w-11 h-16 rounded-lg object-cover border border-white/10 shrink-0 bg-[#161D2F]"
                  />
                  <div className="flex-1 min-w-0 space-y-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-sm font-bold text-slate-100 group-hover:text-rose-400 transition-colors truncate">
                        {movie.title}
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5 text-[11px] text-slate-400">
                      <span className="text-slate-300 font-medium">
                        {movie.year}
                      </span>
                      <span>•</span>
                      <span className="px-1.5 py-0.5 rounded bg-white/10 text-slate-200 font-semibold text-[10px]">
                        {movie.certification}
                      </span>
                      <span>•</span>
                      <span className="truncate">
                        {movie.languages.slice(0, 2).join(', ')}
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-1">
                      {movie.formats.slice(0, 3).map((fmt) => (
                        <span
                          key={fmt}
                          className="px-1.5 py-0.5 rounded bg-rose-500/10 border border-rose-500/20 text-rose-300 text-[10px] font-semibold"
                        >
                          {fmt}
                        </span>
                      ))}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          ) : null}

          {matchingCinemas.length > 0 && (
            <div className="p-2 space-y-1">
              <div className="px-3 py-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-400">
                Cinemas in {selectedCity}
              </div>
              {matchingCinemas.map((cinema) => (
                <button
                  key={cinema.id}
                  type="button"
                  onClick={() => {
                    setIsSearchOpen(false);
                    if (onSearchChange) onSearchChange(cinema.name);
                  }}
                  className="w-full text-left px-3 py-2.5 rounded-xl hover:bg-white/5 transition-colors flex items-center gap-3 cursor-pointer"
                >
                  <div className="w-8 h-8 rounded-lg bg-indigo-500/15 text-indigo-400 flex items-center justify-center shrink-0">
                    <Building2 className="w-4 h-4" />
                  </div>
                  <div className="min-w-0">
                    <div className="text-xs sm:text-sm font-semibold text-slate-200 truncate">
                      {cinema.name}
                    </div>
                    <div className="text-[11px] text-slate-400 truncate">
                      {cinema.address}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          )}

          {matchingMovies.length === 0 && matchingCinemas.length === 0 && (
            <div className="px-5 py-8 text-center space-y-1.5">
              <Film className="w-7 h-7 text-slate-500 mx-auto" />
              <p className="text-sm font-semibold text-slate-200">
                No movies or cinemas found for "{searchQuery}"
              </p>
              <p className="text-xs text-slate-400">
                Try searching for Avengers, Ramayana, Drishyam 3, IMAX 3D, or 4DX
              </p>
            </div>
          )}
        </div>
      </div>
    );
  };

  return (
    <div className="sticky top-0 z-40">
      {/* PRIMARY HEADER BAR */}
      <header className="bg-[#0F1420]/95 backdrop-blur-md border-b border-white/10">
        <div className="w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 h-16 sm:h-20 flex items-center justify-between gap-3 sm:gap-6">
          
          {/* Left: Brand Logo + City Picker */}
          <div className="flex items-center gap-3 sm:gap-6 shrink-0">
            {/* Brand Logo */}
            <button
              type="button"
              onClick={handleLogoClick}
              className="flex items-center gap-2.5 group cursor-pointer text-left focus:outline-none"
              aria-label="CineSwift Home"
            >
              <div className="w-9 h-9 sm:w-10 sm:h-10 rounded-xl bg-gradient-to-tr from-rose-500 via-pink-500 to-indigo-600 flex items-center justify-center text-white shadow-lg shadow-rose-500/25 group-hover:scale-105 transition-transform duration-200 shrink-0">
                <Ticket className="w-5 h-5 -rotate-12" />
              </div>
              <div className="flex flex-col">
                <span className="text-lg sm:text-xl font-black tracking-tight text-white leading-none">
                  Cine<span className="text-rose-500">Swift</span>
                </span>
                <span className="text-[9px] sm:text-[10px] tracking-wider text-rose-400 font-bold uppercase mt-0.5">
                  TICKETS • IMAX • 4DX
                </span>
              </div>
            </button>

            {/* City Selector Button & Popover */}
            <div className="relative" ref={cityPickerRef}>
              <button
                type="button"
                id="btn-city-picker"
                onClick={() => setIsCityPickerOpen((prev) => !prev)}
                aria-expanded={isCityPickerOpen}
                aria-haspopup="dialog"
                aria-label={`Selected city: ${selectedCity}. Change city`}
                className="flex items-center gap-1.5 text-xs sm:text-sm font-semibold text-slate-200 hover:text-white px-2.5 sm:px-3 py-1.5 sm:py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 transition-all cursor-pointer"
              >
                <MapPin className="w-3.5 h-3.5 sm:w-4 sm:h-4 text-rose-500 shrink-0" />
                <span className="max-w-[85px] sm:max-w-[120px] truncate">
                  {selectedCity}
                </span>
                <ChevronDown
                  className={`w-3.5 h-3.5 text-slate-400 transition-transform duration-200 ${
                    isCityPickerOpen ? 'rotate-180 text-rose-400' : ''
                  }`}
                />
              </button>

              {/* Consumer City Picker Popover (Zero Duplicate Lists) */}
              {isCityPickerOpen && (
                <div
                  role="dialog"
                  aria-label="Select your city"
                  className="fixed sm:absolute left-4 right-4 sm:left-0 sm:right-auto top-20 sm:top-full sm:mt-2 sm:w-80 md:w-96 rounded-2xl bg-[#0F1420] border border-white/15 shadow-2xl shadow-black/80 p-4 z-50"
                >
                  <div className="flex items-center justify-between pb-3 mb-3 border-b border-white/10">
                    <span className="text-xs font-bold text-white uppercase tracking-wider">
                      Select Your City
                    </span>
                    <button
                      type="button"
                      onClick={() => setIsCityPickerOpen(false)}
                      aria-label="Close city picker"
                      className="text-slate-400 hover:text-white p-1 rounded-lg hover:bg-white/10 cursor-pointer"
                    >
                      <X className="w-4 h-4" />
                    </button>
                  </div>

                  {/* Browser Geolocation CTA */}
                  <div className="space-y-2 mb-3.5">
                    <button
                      type="button"
                      onClick={handleDetectLocation}
                      disabled={isLocating}
                      id="btn-detect-gps"
                      data-testid="btn-detect-gps"
                      className="w-full px-3 py-2.5 rounded-xl bg-gradient-to-r from-rose-500/20 via-rose-500/10 to-indigo-500/20 hover:from-rose-500/30 hover:to-indigo-500/30 border border-rose-500/40 hover:border-rose-400 text-white text-xs font-bold flex items-center justify-center gap-2 transition-all cursor-pointer shadow-sm group"
                    >
                      <MapPin
                        className={`w-4 h-4 text-rose-400 group-hover:scale-110 transition-transform ${
                          isLocating ? 'animate-bounce text-rose-300' : ''
                        }`}
                      />
                      <span>
                        {isLocating
                          ? 'Detecting GPS Coordinates...'
                          : 'Detect My Location (Use GPS)'}
                      </span>
                    </button>

                    {userLocation && (
                      <div className="flex items-center justify-between px-3 py-1.5 rounded-lg bg-emerald-500/10 border border-emerald-500/25 text-[11px]">
                        <span className="text-emerald-300 font-medium flex items-center gap-1.5">
                          <Check className="w-3.5 h-3.5 text-emerald-400" />
                          GPS Active ({userLocation.latitude.toFixed(2)}, {userLocation.longitude.toFixed(2)})
                        </span>
                        <button
                          type="button"
                          onClick={handleClearLocationClick}
                          className="text-slate-400 hover:text-white text-[10px] underline ml-2 cursor-pointer"
                        >
                          Clear GPS
                        </button>
                      </div>
                    )}
                  </div>

                  {/* City Search Input */}
                  <div className="relative mb-3.5">
                    <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-3.5 h-3.5 text-slate-400" />
                    <input
                      type="text"
                      value={citySearch}
                      onChange={(e) => setCitySearch(e.target.value)}
                      placeholder="Search for your city..."
                      autoFocus
                      className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-9 pr-8 py-2 text-xs text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-rose-500"
                    />
                    {citySearch && (
                      <button
                        type="button"
                        onClick={() => setCitySearch('')}
                        aria-label="Clear city search"
                        className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-white cursor-pointer"
                      >
                        <X className="w-3.5 h-3.5" />
                      </button>
                    )}
                  </div>

                  {/* Single Popular Cities Grid when search is empty; Filtered list ONLY when typing */}
                  {!normalizedCityQuery ? (
                    <div className="space-y-2">
                      <div className="text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                        Popular Cities
                      </div>
                      <div className="grid grid-cols-2 gap-2">
                        {POPULAR_CITIES.map((cityObj) => {
                          const isSelected = selectedCity === cityObj.name;
                          return (
                            <button
                              key={cityObj.name}
                              type="button"
                              onClick={() => handleCitySelect(cityObj.name)}
                              className={`text-left px-3 py-2.5 rounded-xl border transition-all flex items-center justify-between gap-2 cursor-pointer ${
                                isSelected
                                  ? 'bg-rose-500/15 border-rose-500/50 text-white shadow-sm'
                                  : 'bg-[#161D2F]/80 border-white/5 hover:border-white/20 hover:bg-white/5 text-slate-200'
                              }`}
                            >
                              <div className="min-w-0">
                                <div className="text-xs font-bold truncate">
                                  {cityObj.name}
                                </div>
                                <div className="text-[10px] text-slate-400 truncate">
                                  {cityObj.state}
                                </div>
                              </div>
                              {isSelected && (
                                <Check className="w-4 h-4 text-rose-400 shrink-0" />
                              )}
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  ) : (
                    <div className="max-h-56 overflow-y-auto space-y-1 pr-1">
                      {filteredCities.length > 0 ? (
                        filteredCities.map((cityObj) => {
                          const isSelected = selectedCity === cityObj.name;
                          return (
                            <button
                              key={cityObj.name}
                              type="button"
                              onClick={() => handleCitySelect(cityObj.name)}
                              className={`w-full text-left px-3 py-2.5 rounded-xl text-xs flex items-center justify-between gap-2 transition-colors cursor-pointer ${
                                isSelected
                                  ? 'bg-rose-500/15 text-white font-bold border border-rose-500/40'
                                  : 'text-slate-300 hover:bg-white/5 hover:text-white'
                              }`}
                            >
                              <div>
                                <div className="font-semibold">{cityObj.name}</div>
                                <div className="text-[10px] text-slate-400">
                                  {cityObj.state}
                                </div>
                              </div>
                              {isSelected && (
                                <Check className="w-4 h-4 text-rose-400 shrink-0" />
                              )}
                            </button>
                          );
                        })
                      ) : (
                        <div className="py-5 text-center text-xs text-slate-400">
                          No cities matched "{citySearch}"
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}
            </div>
          </div>

          {/* Center: Desktop Live Movie Search Bar */}
          <div
            className="flex-1 max-w-xl hidden md:block relative"
            ref={desktopSearchRef}
          >
            <div className="relative group">
              <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400 group-focus-within:text-rose-500 transition-colors" />
              <input
                type="text"
                value={searchQuery}
                onChange={handleSearchChange}
                onFocus={() => setIsSearchOpen(true)}
                onClick={() => setIsSearchOpen(true)}
                placeholder="Search for Movies, Cinemas, Formats (IMAX, 4DX)..."
                aria-label="Search for Movies, Cinemas, Formats"
                className="w-full bg-[#161D2F]/80 border border-white/10 rounded-xl pl-10 pr-10 py-2.5 text-sm text-slate-100 placeholder:text-slate-400 focus:outline-none focus:border-rose-500/70 focus:ring-1 focus:ring-rose-500/40 transition-all"
              />
              {searchQuery && (
                <button
                  type="button"
                  onClick={handleSearchClear}
                  aria-label="Clear search"
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-white p-1 rounded-full hover:bg-white/10 transition-colors cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
            </div>

            {renderSearchDropdown()}
          </div>

          {/* Right: Consumer Auth Controls */}
          <div className="flex items-center gap-2 sm:gap-3 shrink-0">
            {currentUser ? (
              <div className="flex items-center gap-2 sm:gap-3">
                <button
                  type="button"
                  onClick={() => onOpenProfile && onOpenProfile()}
                  aria-label="Open customer profile"
                  title="Open Customer Profile"
                  className="flex items-center gap-2.5 px-2.5 sm:px-3 py-1.5 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 hover:border-rose-500/40 transition-all cursor-pointer group text-left"
                >
                  <div className="w-7 h-7 sm:w-8 sm:h-8 rounded-lg bg-gradient-to-tr from-rose-500 to-indigo-600 flex items-center justify-center text-white font-bold text-xs shadow-md shrink-0 group-hover:scale-105 transition-transform">
                    {userInitial}
                  </div>
                  <span className="hidden sm:inline text-xs sm:text-sm font-semibold text-slate-100 max-w-[140px] truncate group-hover:text-rose-300 transition-colors">
                    {userFullName}
                  </span>
                </button>

                <button
                  type="button"
                  onClick={handleLogout}
                  aria-label="Sign Out"
                  className="px-3 sm:px-3.5 py-2 rounded-xl text-xs sm:text-sm font-semibold text-rose-300 hover:text-white bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 transition-all flex items-center gap-1.5 cursor-pointer"
                >
                  <LogOut className="w-4 h-4 text-rose-400" />
                  <span className="hidden sm:inline">Sign Out</span>
                </button>
              </div>
            ) : (
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => onOpenAuth && onOpenAuth('signin')}
                  className="px-3 sm:px-4 py-2 rounded-xl text-xs sm:text-sm font-semibold text-slate-200 hover:text-white hover:bg-white/10 border border-white/10 transition-all flex items-center gap-1.5 cursor-pointer"
                >
                  <User className="w-3.5 h-3.5 sm:w-4 sm:h-4 text-slate-400" />
                  <span>Sign In</span>
                </button>

                <button
                  type="button"
                  onClick={() => onOpenAuth && onOpenAuth('register')}
                  className="px-3 sm:px-4 py-2 rounded-xl text-xs sm:text-sm font-bold text-white bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600 hover:opacity-95 shadow-lg shadow-rose-500/25 transition-all flex items-center gap-1.5 cursor-pointer"
                >
                  <Sparkles className="w-3.5 h-3.5" />
                  <span>Register</span>
                </button>
              </div>
            )}
          </div>
        </div>

        {/* Mobile Search Bar */}
        <div
          className="md:hidden px-4 pb-3 pt-0.5 relative"
          ref={mobileSearchRef}
        >
          <div className="relative">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
            <input
              type="text"
              value={searchQuery}
              onChange={handleSearchChange}
              onFocus={() => setIsSearchOpen(true)}
              onClick={() => setIsSearchOpen(true)}
              placeholder="Search for Movies, Cinemas, Formats..."
              aria-label="Mobile search for movies and cinemas"
              className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-9 pr-9 py-2 text-xs text-slate-100 placeholder:text-slate-400 focus:outline-none focus:border-rose-500"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={handleSearchClear}
                aria-label="Clear mobile search"
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-white p-1 cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
          {renderSearchDropdown()}
        </div>
      </header>

      {/* SECONDARY CONSUMER NAVIGATION STRIP (BookMyShow-Style) */}
      <nav
        aria-label="Browse Categories"
        className="bg-[#0A0D14]/95 backdrop-blur-md border-b border-white/5"
      >
        <div className="w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 h-11 flex items-center justify-between gap-4 overflow-x-auto no-scrollbar">
          {/* Left Category Tabs */}
          <div className="flex items-center gap-5 sm:gap-7 h-full shrink-0">
            {leftTabs.map((tab) => {
              const isActive = activeCategory === tab.key;
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => onCategoryChange && onCategoryChange(tab.key)}
                  className={`relative h-full flex items-center text-xs sm:text-[13px] font-medium whitespace-nowrap transition-colors cursor-pointer ${
                    isActive
                      ? 'text-white font-semibold'
                      : 'text-slate-400 hover:text-slate-200'
                  }`}
                >
                  <span>{tab.label}</span>
                  {isActive && (
                    <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-rose-500 rounded-full" />
                  )}
                </button>
              );
            })}
          </div>

          {/* Right Quick Links */}
          <div className="flex items-center gap-5 h-full shrink-0">
            {/* My Tickets Link (Auth-guarded by App.jsx) */}
            <button
              type="button"
              onClick={() => onMyTicketsClick && onMyTicketsClick()}
              className={`relative h-full flex items-center gap-1.5 text-xs font-medium whitespace-nowrap transition-colors cursor-pointer ${
                activeCategory === 'My Tickets'
                  ? 'text-rose-400 font-semibold'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              <Ticket className="w-3.5 h-3.5 text-rose-400" />
              <span>My Tickets</span>
              {activeCategory === 'My Tickets' && (
                <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-rose-500 rounded-full" />
              )}
            </button>
          </div>
        </div>
      </nav>
    </div>
  );
}
