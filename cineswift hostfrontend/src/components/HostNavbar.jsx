import React, { useState, useRef, useEffect, useMemo } from 'react';
import {
  Building2,
  ChevronDown,
  LogOut,
  Check,
  Plus,
  Edit3,
  Trash2,
  User,
  Power,
} from 'lucide-react';

export default function HostNavbar({
  currentHost,
  venues = [],
  selectedVenueId,
  onVenueSelect,
  onOpenAddVenueModal,
  onOpenEditVenueModal,
  onDeleteVenue,
  onOpenProfileModal,
  theatreStatus = 'ACTIVE',
  onToggleTheatreStatus,
  onSignOut,
}) {
  const [dropdownOpen, setDropdownOpen] = useState(false);
  const dropdownRef = useRef(null);

  const activeVenuesList = Array.isArray(venues) ? venues : [];
  const currentVenue =
    activeVenuesList.find((v) => v.id === selectedVenueId) || activeVenuesList[0] || null;

  const currentStatus = theatreStatus || currentVenue?.theatreStatus || 'ACTIVE';

  const screensCount = useMemo(() => {
    if (!currentVenue) return 0;
    try {
      const stored = localStorage.getItem('cineswift_host_screens');
      if (stored) {
        const map = JSON.parse(stored);
        if (map[selectedVenueId] && Array.isArray(map[selectedVenueId])) {
          return map[selectedVenueId].length;
        }
      }
    } catch {}
    return currentVenue.screens ? currentVenue.screens.length : 0;
  }, [selectedVenueId, currentVenue]);

  const venueLocality = useMemo(() => {
    if (!currentVenue) return 'No Location';
    const rawLocality = currentVenue.locality || '';
    const rawCity = currentVenue.city || '';
    if (rawLocality && rawLocality.toLowerCase() !== rawCity.toLowerCase()) {
      return rawLocality;
    }
    if (currentVenue.addressLine) {
      const parts = currentVenue.addressLine.split(',');
      if (parts[0] && parts[0].trim().toLowerCase() !== rawCity.toLowerCase()) {
        return parts[0].trim();
      }
    }
    return rawCity || 'Central';
  }, [currentVenue]);

  // Close dropdown on outside click
  useEffect(() => {
    function handleClickOutside(event) {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target)) {
        setDropdownOpen(false);
      }
    }
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const getInitial = (name) => {
    if (!name) return 'H';
    return name.trim().charAt(0).toUpperCase();
  };

  return (
    <header className="sticky top-0 z-40 w-full bg-[#0F1420]/90 backdrop-blur-md border-b border-white/10 px-4 sm:px-6 py-3">
      <div className="max-w-7xl mx-auto flex items-center justify-between gap-4">
        {/* Brand Identity */}
        <div className="flex items-center gap-3 shrink-0">
          <div className="w-10 h-10 rounded-xl bg-gradient-to-tr from-emerald-500 to-indigo-600 flex items-center justify-center shadow-lg shadow-emerald-500/20 text-white font-black text-xl">
            CS
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="font-extrabold text-base tracking-tight text-white">
                CineSwift <span className="text-emerald-400">HOST</span>
              </span>
              <span className="hidden sm:inline-flex px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 uppercase tracking-wider">
                Enterprise Partner
              </span>
            </div>
            <p className="text-[10px] font-semibold tracking-wider text-slate-400 uppercase">
              THEATER OPERATOR CONSOLE
            </p>
          </div>
        </div>

        {/* Center: Multiplex Property Switcher */}
        <div className="relative" ref={dropdownRef}>
          <button
            type="button"
            id="venue-selector-btn"
            onClick={() => setDropdownOpen(!dropdownOpen)}
            className="flex items-center gap-2.5 px-3.5 py-2 rounded-xl bg-[#0A0D14] border border-white/10 hover:border-emerald-500/40 text-left transition-all group cursor-pointer"
          >
            <div className="w-8 h-8 rounded-lg bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400 shrink-0">
              <Building2 className="w-4 h-4" />
            </div>
            <div className="hidden md:block">
              <div className="text-xs font-bold text-slate-100 flex items-center gap-1.5">
                <span>{currentVenue ? (currentVenue.theatreName || currentVenue.name) : 'No Theatre Registered'}</span>
              </div>
              <p id="navbar-venue-subtitle" className="text-[11px] text-slate-400 truncate max-w-[210px]">
                {currentVenue ? `${venueLocality} • ${currentVenue.city} • ${screensCount} Screens` : 'Click to register multiplex property'}
              </p>
            </div>
            <div className="block md:hidden">
              <div className="text-xs font-bold text-slate-100">
                {currentVenue ? (currentVenue.theatreName || currentVenue.name).replace('PVR INOX ', '').replace('Cinepolis ', '').replace('Gold Cinema ', '') : 'No Multiplex'}
              </div>
            </div>
            <ChevronDown
              className={`w-4 h-4 text-slate-400 group-hover:text-slate-200 transition-transform duration-200 ${
                dropdownOpen ? 'rotate-180' : ''
              }`}
            />
          </button>

          {/* Dropdown Menu */}
          {dropdownOpen && (
            <div
              id="venue-dropdown-menu"
              className="absolute left-0 sm:left-auto sm:right-0 mt-2 w-80 sm:w-96 rounded-2xl bg-[#0F1420] border border-white/10 shadow-2xl backdrop-blur-2xl p-2 z-50 animate-in fade-in slide-in-from-top-2"
            >
              <div className="px-3 py-2 text-[11px] font-bold text-slate-400 uppercase tracking-wider border-b border-white/5 flex items-center justify-between">
                <span>Select Multiplex Facility</span>
                <span className="text-emerald-400">{activeVenuesList.length} Active Venues</span>
              </div>

              {/* Quick Onboard Action Button */}
              <div className="p-1.5 border-b border-white/5">
                <button
                  type="button"
                  id="btn-register-new-venue"
                  onClick={() => {
                    setDropdownOpen(false);
                    if (onOpenAddVenueModal) onOpenAddVenueModal();
                  }}
                  className="w-full flex items-center justify-center gap-2 p-2.5 rounded-xl bg-gradient-to-r from-emerald-500/20 to-teal-500/20 hover:from-emerald-500/30 hover:to-teal-500/30 border border-emerald-500/30 text-emerald-300 font-bold text-xs transition-all cursor-pointer shadow-sm"
                >
                  <Plus className="w-4 h-4 text-emerald-400" />
                  <span>+ Register New Multiplex Property</span>
                </button>
              </div>

              <div className="py-1 space-y-1 max-h-72 overflow-y-auto">
                {activeVenuesList.map((venue) => {
                  const isSelected = venue.id === currentVenue.id;
                  const vStatus = venue.theatreStatus || 'ACTIVE';
                  return (
                    <button
                      key={venue.id}
                      type="button"
                      id={`venue-option-${venue.id}`}
                      onClick={() => {
                        onVenueSelect(venue.id);
                        setDropdownOpen(false);
                      }}
                      className={`w-full flex items-start gap-3 p-2.5 rounded-xl text-left transition-colors cursor-pointer ${
                        isSelected
                          ? 'bg-emerald-500/15 border border-emerald-500/30 text-white'
                          : 'hover:bg-white/5 text-slate-300 hover:text-white border border-transparent'
                      }`}
                    >
                      <div
                        className={`w-8 h-8 rounded-lg flex items-center justify-center shrink-0 mt-0.5 ${
                          isSelected
                            ? 'bg-emerald-500 text-white'
                            : 'bg-white/5 text-slate-400'
                        }`}
                      >
                        <Building2 className="w-4 h-4" />
                      </div>
                      <div className="flex-1 min-w-0">
                        <div className="flex items-center justify-between">
                          <p className="text-xs font-bold truncate text-slate-100">
                            {venue.theatreName || venue.name}
                          </p>
                          {isSelected && <Check className="w-4 h-4 text-emerald-400 shrink-0 ml-1" />}
                        </div>
                        <p className="text-[11px] text-slate-400 mt-0.5 line-clamp-1">
                          {venue.city} &bull; {venue.locality || venue.addressLine || venue.location}
                        </p>
                        <div className="flex items-center gap-2 mt-1">
                          <span className={`text-[10px] px-1.5 py-0.5 rounded font-bold ${
                            vStatus === 'ACTIVE'
                              ? 'bg-emerald-500/15 text-emerald-300'
                              : 'bg-amber-500/15 text-amber-300'
                          }`}>
                            {vStatus}
                          </span>
                          <span className="text-[10px] px-1.5 py-0.5 rounded bg-white/5 text-slate-300">
                            {venue.screensCount || venue.screens?.length || 4} Screens
                          </span>
                        </div>
                      </div>
                    </button>
                  );
                })}
              </div>
            </div>
          )}
        </div>

        {/* Right Section: Theatre Lifecycle, Profile & Sign Out */}
        <div className="flex items-center gap-2 sm:gap-3">
          {/* Theatre Lifecycle Controls */}
          {currentVenue && (
            <div className="hidden sm:flex items-center gap-1.5 bg-[#0A0D14] p-1 rounded-2xl border border-white/10">
              {/* Status Badge */}
              <span
                id="badge-theatre-status"
                className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-xl text-xs font-bold border ${
                  currentStatus === 'ACTIVE'
                    ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-400'
                    : 'bg-amber-500/10 border-amber-500/30 text-amber-400'
                }`}
              >
                <span
                  className={`w-2 h-2 rounded-full ${
                    currentStatus === 'ACTIVE' ? 'bg-emerald-400 animate-pulse' : 'bg-amber-400'
                  }`}
                />
                <span>THEATRE: {currentStatus}</span>
              </span>

              {/* Toggle Button: Deactivate / Reactivate */}
              <button
                type="button"
                id="btn-toggle-theatre-status"
                onClick={onToggleTheatreStatus}
                title={currentStatus === 'ACTIVE' ? 'Deactivate Theatre' : 'Reactivate Theatre'}
                className={`px-2.5 py-1 rounded-xl text-xs font-bold transition-all cursor-pointer ${
                  currentStatus === 'ACTIVE'
                    ? 'bg-amber-500/10 hover:bg-amber-500/20 text-amber-300 border border-amber-500/30'
                    : 'bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-300 border border-emerald-500/30'
                }`}
              >
                {currentStatus === 'ACTIVE' ? 'Deactivate Theatre' : 'Reactivate Theatre'}
              </button>

              {/* Edit Theatre */}
              <button
                type="button"
                id="btn-edit-theatre"
                onClick={onOpenEditVenueModal}
                title="Edit Theatre Details"
                className="p-1.5 rounded-xl hover:bg-white/10 text-slate-400 hover:text-white transition-colors cursor-pointer"
              >
                <Edit3 className="w-3.5 h-3.5" />
              </button>

              {/* Soft-Delete Theatre (when > 1 exists) */}
              {activeVenuesList.length > 1 && (
                <button
                  type="button"
                  id="btn-delete-theatre"
                  onClick={() => onDeleteVenue && onDeleteVenue(currentVenue.id)}
                  title="Soft-Delete Theatre"
                  className="p-1.5 rounded-xl hover:bg-rose-500/10 text-slate-400 hover:text-rose-400 transition-colors cursor-pointer"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          )}

          {/* Host Profile Pill (Clickable) */}
          <button
            type="button"
            id="btn-open-host-profile"
            onClick={onOpenProfileModal}
            title="View & Edit Host Profile"
            className="flex items-center gap-2 px-3 py-1.5 rounded-xl bg-[#0A0D14] border border-white/10 hover:border-emerald-500/40 transition-all cursor-pointer group text-left"
          >
            <div className="w-7 h-7 rounded-lg bg-gradient-to-br from-emerald-500 to-indigo-600 flex items-center justify-center text-white font-bold text-xs shadow group-hover:scale-105 transition-transform">
              {getInitial(currentHost?.fullName)}
            </div>
            <div className="hidden lg:block text-left">
              <p className="text-xs font-bold text-slate-100 truncate max-w-[130px] group-hover:text-emerald-300 transition-colors">
                {currentHost?.fullName || 'Host Partner'}
              </p>
              <p className="text-[10px] text-slate-400 truncate max-w-[130px]">
                {currentHost?.email || 'partner@cineswift.com'}
              </p>
            </div>
          </button>

          {/* Sign Out Button */}
          <button
            type="button"
            id="btn-sign-out"
            onClick={onSignOut}
            className="flex items-center gap-1.5 px-3 py-2 rounded-xl bg-white/5 hover:bg-rose-500/10 border border-white/10 hover:border-rose-500/30 text-slate-300 hover:text-rose-400 text-xs font-semibold transition-all cursor-pointer"
            title="Sign Out of Host Console"
          >
            <LogOut className="w-4 h-4" />
            <span className="hidden sm:inline">Sign Out</span>
          </button>
        </div>
      </div>
    </header>
  );
}
