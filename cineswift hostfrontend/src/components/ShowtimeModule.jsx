import React, { useState, useEffect, useMemo } from 'react';
import {
  CalendarDays,
  Clock,
  Plus,
  AlertCircle,
  X,
  Trash2,
  CheckCircle2,
  Filter,
  Film,
  Ban,
  Check,
  AlertTriangle,
  Layers,
  Power,
  RotateCcw,
} from 'lucide-react';
import { hostScheduleApi, theatreHierarchyApi, hostMetadataApi } from '../services/api';
import {
  formatLocalYMD,
  parseLocalYMD,
  snapToFriday,
  getFollowingThursday,
  getBookingStartDate,
  getScheduleSevenDays,
  getNextScheduleFriday,
} from '../utils/dateUtils';

// Parse "10:30 AM" or "15:00:00" into minutes from midnight
function parseTimeToMinutes(timeStr) {
  if (!timeStr) return 0;
  const clean = timeStr.trim().toUpperCase();
  if (clean.includes('AM') || clean.includes('PM')) {
    const isPM = clean.includes('PM');
    const isAM = clean.includes('AM');
    const timeOnly = clean.replace(/AM|PM/g, '').trim();
    const [hourStr, minStr] = timeOnly.split(':');
    let hours = parseInt(hourStr, 10) || 0;
    const minutes = parseInt(minStr, 10) || 0;
    if (isPM && hours < 12) hours += 12;
    if (isAM && hours === 12) hours = 0;
    return hours * 60 + minutes;
  }
  const parts = clean.split(':');
  const hours = parseInt(parts[0], 10) || 0;
  const minutes = parseInt(parts[1], 10) || 0;
  return hours * 60 + minutes;
}

function formatMinutesToTime(totalMins) {
  const m = totalMins % 60;
  let h = Math.floor(totalMins / 60) % 24;
  const ampm = h >= 12 ? 'PM' : 'AM';
  if (h > 12) h -= 12;
  if (h === 0) h = 12;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')} ${ampm}`;
}

export default function ShowtimeModule({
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

  // Auditoriums & Projections
  const [auditoriums, setAuditoriums] = useState([]);
  const [projections, setProjections] = useState([]);

  // Schedules state
  const [schedules, setSchedules] = useState([]);
  const [selectedScheduleId, setSelectedScheduleId] = useState(null);

  // Available real releases in system
  const [allAvailableReleases, setAllAvailableReleases] = useState([]);
  const [rawLinkedReleases, setRawLinkedReleases] = useState([]);

  // Shows on currently active schedule
  const [rawShows, setRawShows] = useState([]);
  const [loading, setLoading] = useState(false);

  // Active schedule object
  const activeSchedule = useMemo(() => {
    return schedules.find((s) => String(s.scheduleId) === String(selectedScheduleId)) || schedules[0] || null;
  }, [schedules, selectedScheduleId]);

  // Derived enriched linked releases
  const linkedReleases = useMemo(() => {
    return rawLinkedReleases.map((ref) => {
      const match = allAvailableReleases.find(
        (a) => String(a.movieReleaseId) === String(ref.movieReleaseId) && String(a.movieId) === String(ref.movieId)
      ) || allAvailableReleases.find(
        (a) => String(a.movieReleaseId) === String(ref.movieReleaseId)
      );
      if (match) return match;
      return {
        movieId: ref.movieId,
        movieReleaseId: ref.movieReleaseId,
        movieTitle: `Movie #${ref.movieId}`,
        languageName: `Release #${ref.movieReleaseId}`,
        certificateSymbol: 'UA',
        movieDuration: 150,
        displayName: `Movie #${ref.movieId} — Release #${ref.movieReleaseId}`,
      };
    });
  }, [rawLinkedReleases, allAvailableReleases]);

  // Derived enriched shows with title, format, auditorium names
  const shows = useMemo(() => {
    return rawShows.map((sh) => {
      const rel = allAvailableReleases.find(
        (r) => String(r.movieReleaseId) === String(sh.movieReleaseId)
      );
      const audi = auditoriums.find(
        (a) => String(a.auditoriumId) === String(sh.auditoriumId)
      );
      const proj = projections.find(
        (p) => String(p.projectionId) === String(sh.projectionId)
      );
      return {
        ...sh,
        movieTitle: rel?.movieTitle || `Movie #${sh.movieId}`,
        languageName: rel?.languageName || 'Hindi',
        projectionName: proj?.projectionName || '2D',
        auditoriumName: audi?.auditoriumName || `Audi ${sh.auditoriumId}`,
      };
    });
  }, [rawShows, allAvailableReleases, auditoriums, projections]);

  // Default dates
  const defaultFriday = useMemo(() => snapToFriday(new Date()), []);
  const defaultThursday = useMemo(() => getFollowingThursday(defaultFriday), [defaultFriday]);
  const defaultBookingStart = useMemo(() => getBookingStartDate(defaultFriday), [defaultFriday]);

  // 7-day strip derived from active schedule
  const scheduleSevenDays = useMemo(() => {
    if (activeSchedule?.fromDate) {
      return getScheduleSevenDays(activeSchedule.fromDate);
    }
    return getScheduleSevenDays(defaultFriday);
  }, [activeSchedule, defaultFriday]);

  const [selectedDate, setSelectedDate] = useState(() => scheduleSevenDays[0]?.isoDate || defaultFriday);

  useEffect(() => {
    if (scheduleSevenDays.length > 0 && !scheduleSevenDays.some((d) => d.isoDate === selectedDate)) {
      setSelectedDate(scheduleSevenDays[0].isoDate);
    }
  }, [scheduleSevenDays]);

  // 1. Fetch Auditoriums, Projections & Global Active Movies/Releases
  useEffect(() => {
    if (!currentVenue) return;
    const theatreId = currentVenue.theatreId || currentVenue.id;
    if (!theatreId || isNaN(Number(theatreId))) return;

    // Load Auditoriums
    theatreHierarchyApi.getAuditoriumsByTheatre(theatreId)
      .then((auds) => setAuditoriums(Array.isArray(auds) ? auds : []))
      .catch(() => setAuditoriums([]));

    // Load Projections
    hostMetadataApi.getProjections()
      .then((projs) => {
        const list = Array.isArray(projs)
          ? projs.filter((p) => (p.projectionStatus || p.status) === 'ACTIVE')
          : [];
        setProjections(list);
      })
      .catch(() => setProjections([]));

    // Load Active Movies and their Releases
    hostMetadataApi.getMovies({ page: 0, size: 50 })
      .then(async (pageData) => {
        const moviesList = pageData?.content || (Array.isArray(pageData) ? pageData : []);
        const activeMovies = moviesList.filter((m) => (m.movieStatus || m.status) === 'ACTIVE');

        const releasePromises = activeMovies.map(async (m) => {
          try {
            const rels = await hostMetadataApi.getMovieReleases(m.movieId);
            return (Array.isArray(rels) ? rels : [])
              .filter((r) => (r.releaseStatus || r.status) === 'ACTIVE')
              .map((r) => {
                const lang = r.language?.languageName || r.languageName || 'Hindi';
                const cert = r.certificate?.certificateDescription || r.certificate?.certificateSymbol || r.certificateSymbol || 'UA';
                const dur = r.movieDuration || m.durationMinutes || 150;
                return {
                  movieReleaseId: r.movieReleaseId,
                  movieId: m.movieId,
                  movieTitle: m.movieTitle || r.movieTitle,
                  languageName: lang,
                  certificateSymbol: cert,
                  movieDuration: dur,
                  releaseDate: r.releaseDate || '2026-05-01',
                  displayName: `${m.movieTitle} — ${lang} (${cert} • ${dur}m)`,
                };
              });
          } catch {
            return [];
          }
        });

        const releaseResults = await Promise.all(releasePromises);
        setAllAvailableReleases(releaseResults.flat());
      })
      .catch(() => setAllAvailableReleases([]));
  }, [currentVenue]);

  // 2. Fetch Schedules for current venue
  const loadSchedules = async () => {
    if (!currentVenue) return;
    const theatreId = currentVenue.theatreId || currentVenue.id;
    if (!theatreId || isNaN(Number(theatreId))) return;

    try {
      const backendScheds = await hostScheduleApi.getSchedulesByTheatre(theatreId);
      const list = Array.isArray(backendScheds) ? backendScheds : [];
      setSchedules(list);
      if (list.length > 0) {
        if (!selectedScheduleId || !list.some((s) => String(s.scheduleId) === String(selectedScheduleId))) {
          setSelectedScheduleId(String(list[0].scheduleId));
          setSelectedDate(list[0].fromDate);
        }
      } else {
        setSelectedScheduleId(null);
      }
    } catch {
      setSchedules([]);
      setSelectedScheduleId(null);
    }
  };

  useEffect(() => {
    loadSchedules();
  }, [currentVenue]);

  // 3. Fetch Linked Releases & Shows for Active Schedule
  const loadScheduleDetails = async () => {
    if (!activeSchedule?.scheduleId) {
      setRawLinkedReleases([]);
      setRawShows([]);
      return;
    }

    try {
      // Linked Releases
      const rels = await hostScheduleApi.getScheduleReleases(activeSchedule.scheduleId);
      setRawLinkedReleases(Array.isArray(rels) ? rels : []);

      // Shows
      const showList = await hostScheduleApi.getShowsBySchedule(activeSchedule.scheduleId);
      setRawShows(Array.isArray(showList) ? showList : []);
    } catch (err) {
      console.warn('Error fetching schedule details:', err);
    }
  };

  useEffect(() => {
    loadScheduleDetails();
  }, [activeSchedule?.scheduleId]);

  // Filter shows for selected date
  const [selectedScreenFilter, setSelectedScreenFilter] = useState('ALL');

  const displayedShows = useMemo(() => {
    return shows.filter((s) => {
      const matchesDate = !selectedDate || s.showDate === selectedDate;
      if (!matchesDate) return false;
      if (selectedScreenFilter === 'ALL') return true;
      return String(s.auditoriumId) === String(selectedScreenFilter);
    });
  }, [shows, selectedDate, selectedScreenFilter]);

  // ----------------------------------------------------
  // SCHEDULE ACTIONS
  // ----------------------------------------------------
  const handlePublishSchedule = async () => {
    if (!activeSchedule) return;
    try {
      await hostScheduleApi.publishSchedule(activeSchedule.scheduleId);
      showToast(`Schedule "${activeSchedule.scheduleId}" is now ACTIVE`, 'success');
      loadSchedules();
    } catch (err) {
      showToast(err.message || 'Failed to publish schedule', 'error');
    }
  };

  const handleReactivateSchedule = async () => {
    if (!activeSchedule) return;
    try {
      await hostScheduleApi.reactivateSchedule(activeSchedule.scheduleId);
      showToast(`Schedule reactivated to ACTIVE`, 'success');
      loadSchedules();
    } catch (err) {
      showToast(err.message || 'Failed to reactivate schedule', 'error');
    }
  };

  const handleDeleteSchedule = async () => {
    if (!activeSchedule) return;
    try {
      await hostScheduleApi.deleteSchedule(activeSchedule.scheduleId);
      showToast(`Schedule removed successfully`, 'info');
      loadSchedules();
    } catch (err) {
      showToast(err.message || 'Failed to delete schedule', 'error');
    }
  };

  // Deactivate Schedule Modal State
  const [isDeactivateModalOpen, setIsDeactivateModalOpen] = useState(false);
  const [deactivateMode, setDeactivateMode] = useState('MAINTENANCE');
  const [scheduleCancelReason, setScheduleCancelReason] = useState('');

  const handleConfirmDeactivateSchedule = async (e) => {
    e.preventDefault();
    if (!activeSchedule) return;

    try {
      await hostScheduleApi.deactivateSchedule(activeSchedule.scheduleId, {
        mode: deactivateMode,
        cancellationReason: scheduleCancelReason || null,
      });
      showToast(`Schedule set to INACTIVE`, 'warning');
      setIsDeactivateModalOpen(false);
      setScheduleCancelReason('');
      loadSchedules();
    } catch (err) {
      showToast(err.message || 'Failed to deactivate schedule', 'error');
    }
  };

  // Create Weekly Schedule Modal State
  const [isCreateScheduleModalOpen, setIsCreateScheduleModalOpen] = useState(false);
  const [scheduleDateError, setScheduleDateError] = useState('');
  const [newScheduleData, setNewScheduleData] = useState({
    fromDate: defaultFriday,
    toDate: defaultThursday,
    bookingStartDate: defaultBookingStart,
  });

  const handleOpenCreateScheduleModal = () => {
    const nextFri = getNextScheduleFriday(schedules);
    const nextThu = getFollowingThursday(nextFri);
    const nextBooking = getBookingStartDate(nextFri);
    setScheduleDateError('');
    setNewScheduleData({
      fromDate: nextFri,
      toDate: nextThu,
      bookingStartDate: nextBooking,
    });
    setIsCreateScheduleModalOpen(true);
  };

  const handleFromDateChange = (val) => {
    if (!val) {
      setScheduleDateError('From Date is required.');
      return;
    }
    const d = parseLocalYMD(val);
    const dayOfWeek = d.getDay();
    const thu = getFollowingThursday(val);
    const bDate = getBookingStartDate(val);

    if (dayOfWeek !== 5) {
      const dayName = d.toLocaleDateString('en-US', { weekday: 'long' });
      setScheduleDateError(`Selected date is a ${dayName}. Weekly schedules must start on a Friday.`);
      setNewScheduleData((prev) => ({ ...prev, fromDate: val, toDate: thu }));
      return;
    }

    setScheduleDateError('');
    setNewScheduleData((prev) => ({
      ...prev,
      fromDate: val,
      toDate: thu,
      bookingStartDate: bDate,
    }));
  };

  const handleCreateWeeklySchedule = async (e) => {
    e.preventDefault();
    const theatreId = currentVenue?.theatreId || currentVenue?.id;
    if (!theatreId) return;

    try {
      const created = await hostScheduleApi.createSchedule({
        theatreId: Number(theatreId),
        fromDate: newScheduleData.fromDate,
        toDate: newScheduleData.toDate,
        bookingStartDate: newScheduleData.bookingStartDate,
      });

      setIsCreateScheduleModalOpen(false);
      showToast(`Weekly schedule created (${newScheduleData.fromDate} – ${newScheduleData.toDate})`, 'success');
      await loadSchedules();
      if (created?.scheduleId) {
        setSelectedScheduleId(String(created.scheduleId));
        setSelectedDate(newScheduleData.fromDate);
      }
    } catch (err) {
      showToast(err.message || 'Failed to create schedule', 'error');
    }
  };

  // ----------------------------------------------------
  // LINKED RELEASES MODAL
  // ----------------------------------------------------
  const [isLinkedReleasesModalOpen, setIsLinkedReleasesModalOpen] = useState(false);

  const handleToggleLinkRelease = async (rel) => {
    if (!activeSchedule) return;
    const exists = linkedReleases.some(
      (r) => String(r.movieReleaseId) === String(rel.movieReleaseId)
    );

    try {
      if (exists) {
        await hostScheduleApi.removeReleaseFromSchedule(
          activeSchedule.scheduleId,
          rel.movieId,
          rel.movieReleaseId
        );
        showToast(`Unlinked ${rel.movieTitle || rel.displayName} from schedule`, 'info');
      } else {
        await hostScheduleApi.addReleaseToSchedule(activeSchedule.scheduleId, {
          movieId: rel.movieId,
          movieReleaseId: rel.movieReleaseId,
        });
        showToast(`Linked ${rel.displayName || rel.movieTitle} to schedule`, 'success');
      }
      loadScheduleDetails();
    } catch (err) {
      showToast(err.message || 'Failed to update linked release', 'error');
    }
  };

  // ----------------------------------------------------
  // SCHEDULE NEW SHOWTIME MODAL
  // ----------------------------------------------------
  const [showModal, setShowModal] = useState(false);
  const [conflictError, setConflictError] = useState(null);
  const [movieSupportedProjections, setMovieSupportedProjections] = useState([]);

  const [newShowForm, setNewShowForm] = useState({
    releaseKey: '',
    movieReleaseId: '',
    auditoriumId: '',
    projectionId: '',
    showStartTime: '15:00',
  });
  const [modalSections, setModalSections] = useState([]);
  const [modalSectionPrices, setModalSectionPrices] = useState({});
  const [loadingModalSections, setLoadingModalSections] = useState(false);

  // Fetch sections when auditoriumId changes in create show modal
  useEffect(() => {
    if (newShowForm.auditoriumId) {
      setLoadingModalSections(true);
      theatreHierarchyApi
        .getSectionsByAuditorium(newShowForm.auditoriumId)
        .then((secs) => {
          const activeSecs = Array.isArray(secs)
            ? secs.filter((s) => (s.sectionStatus || s.status) !== 'DELETED')
            : [];
          setModalSections(activeSecs);
          const initial = {};
          activeSecs.forEach((s) => {
            initial[s.sectionId] = '';
          });
          setModalSectionPrices(initial);
        })
        .catch((err) => {
          console.error('Failed to load auditorium sections:', err);
          setModalSections([]);
        })
        .finally(() => setLoadingModalSections(false));
    } else {
      setModalSections([]);
    }
  }, [newShowForm.auditoriumId]);

  // Section Prices Modal State
  const [pricingModalShow, setPricingModalShow] = useState(null);
  const [pricingSections, setPricingSections] = useState([]);
  const [editPrices, setEditPrices] = useState({});
  const [loadingPricing, setLoadingPricing] = useState(false);
  const [savingPricing, setSavingPricing] = useState(false);

  const handleOpenPricingModal = async (sh) => {
    setPricingModalShow(sh);
    setLoadingPricing(true);
    setEditPrices({});
    try {
      const [secs, currentPrices] = await Promise.all([
        theatreHierarchyApi.getSectionsByAuditorium(sh.auditoriumId),
        hostScheduleApi.getShowPricing(sh.showId).catch(() => []),
      ]);
      const activeSecs = Array.isArray(secs)
        ? secs.filter((s) => (s.sectionStatus || s.status) !== 'DELETED')
        : [];
      setPricingSections(activeSecs);

      const priceMap = {};
      if (Array.isArray(currentPrices)) {
        currentPrices.forEach((cp) => {
          priceMap[cp.sectionId] = cp.price;
        });
      }
      setEditPrices(priceMap);
    } catch (err) {
      showToast(err.message || 'Failed to load pricing data', 'error');
    } finally {
      setLoadingPricing(false);
    }
  };

  const handleSavePricing = async (e) => {
    e.preventDefault();
    if (!pricingModalShow) return;
    setSavingPricing(true);
    try {
      const payload = pricingSections.map((s) => ({
        sectionId: s.sectionId,
        price: Number(editPrices[s.sectionId] || 0),
      }));
      await hostScheduleApi.saveShowPricing(pricingModalShow.showId, payload);
      showToast('Section prices updated successfully', 'success');
      setPricingModalShow(null);
      loadScheduleDetails();
    } catch (err) {
      showToast(err.message || 'Failed to update section prices', 'error');
    } finally {
      setSavingPricing(false);
    }
  };

  // Fetch movie-supported projections dynamically when release changes
  useEffect(() => {
    const candidateRel =
      (linkedReleases.length > 0 ? linkedReleases : allAvailableReleases).find(
        (r) => `${r.movieId}_${r.movieReleaseId}` === newShowForm.releaseKey
      ) ||
      (linkedReleases.length > 0 ? linkedReleases : allAvailableReleases).find(
        (r) => String(r.movieReleaseId) === String(newShowForm.movieReleaseId)
      ) ||
      linkedReleases[0] ||
      allAvailableReleases[0];

    if (!candidateRel) {
      setMovieSupportedProjections(projections);
      return;
    }

    if (candidateRel.movieId) {
      hostMetadataApi
        .getProjectionsForMovie(candidateRel.movieId)
        .then((mProjs) => {
          const valid = Array.isArray(mProjs)
            ? mProjs.filter((p) => (p.projectionStatus || p.status) === 'ACTIVE')
            : [];
          if (valid.length > 0) {
            setMovieSupportedProjections(valid);
            if (!valid.some((p) => String(p.projectionId) === String(newShowForm.projectionId))) {
              setNewShowForm((prev) => ({ ...prev, projectionId: String(valid[0].projectionId) }));
            }
          } else {
            setMovieSupportedProjections(projections);
          }
        })
        .catch(() => setMovieSupportedProjections(projections));
    }
  }, [newShowForm.releaseKey, newShowForm.movieReleaseId, linkedReleases, allAvailableReleases, projections]);

  // Reset form when modal opens
  useEffect(() => {
    if (showModal) {
      setConflictError(null);
      const availableOptions = linkedReleases.length > 0 ? linkedReleases : allAvailableReleases;
      const firstRel = availableOptions[0];
      const firstAudi = auditoriums[0];
      const defaultProj = movieSupportedProjections[0] || projections[0];

      const initialKey = firstRel ? `${firstRel.movieId}_${firstRel.movieReleaseId}` : '';
      setNewShowForm({
        releaseKey: initialKey,
        movieReleaseId: firstRel ? String(firstRel.movieReleaseId) : '',
        auditoriumId: firstAudi ? String(firstAudi.auditoriumId) : '',
        projectionId: defaultProj ? String(defaultProj.projectionId) : '',
        showStartTime: '15:00',
      });
    }
  }, [showModal, linkedReleases, allAvailableReleases, auditoriums, projections]);

  const handleCreateShowtime = async (e) => {
    e.preventDefault();
    setConflictError(null);

    if (!activeSchedule) {
      showToast('No active schedule selected', 'error');
      return;
    }

    // Resolve selected release by releaseKey or movieReleaseId
    const selectedRel =
      (linkedReleases.length > 0 ? linkedReleases : allAvailableReleases).find(
        (r) => `${r.movieId}_${r.movieReleaseId}` === newShowForm.releaseKey
      ) ||
      linkedReleases.find((r) => String(r.movieReleaseId) === String(newShowForm.movieReleaseId)) ||
      allAvailableReleases.find((r) => String(r.movieReleaseId) === String(newShowForm.movieReleaseId));

    if (!selectedRel) {
      setConflictError('Please select a movie release.');
      return;
    }
    if (!newShowForm.auditoriumId) {
      setConflictError('Please select an auditorium.');
      return;
    }

    // Ensure release is linked to schedule
    const isAlreadyLinked = linkedReleases.some(
      (r) => String(r.movieId) === String(selectedRel.movieId) && String(r.movieReleaseId) === String(selectedRel.movieReleaseId)
    );
    if (!isAlreadyLinked) {
      try {
        await hostScheduleApi.addReleaseToSchedule(activeSchedule.scheduleId, {
          movieId: selectedRel.movieId,
          movieReleaseId: selectedRel.movieReleaseId,
        });
      } catch {
        // Continue if already linked
      }
    }

    // If schedule is in DRAFT status, automatically publish it so shows can be scheduled
    if (activeSchedule.scheduleStatus === 'DRAFT') {
      try {
        await hostScheduleApi.publishSchedule(activeSchedule.scheduleId);
        await loadSchedules();
      } catch (pubErr) {
        console.warn('Auto-publish schedule before show creation:', pubErr);
      }
    }

    // Format start time as HH:mm:ss
    let cleanTime = newShowForm.showStartTime;
    if (cleanTime.length === 5) {
      cleanTime = `${cleanTime}:00`;
    }

    const targetProjId =
      newShowForm.projectionId ||
      (movieSupportedProjections[0]?.projectionId ? String(movieSupportedProjections[0].projectionId) : null) ||
      (projections[0]?.projectionId ? String(projections[0].projectionId) : '');

    try {
      const created = await hostScheduleApi.createShow({
        scheduleId: Number(activeSchedule.scheduleId),
        movieId: Number(selectedRel.movieId),
        movieReleaseId: Number(selectedRel.movieReleaseId),
        auditoriumId: Number(newShowForm.auditoriumId),
        projectionId: Number(targetProjId),
        showDate: selectedDate,
        showStartTime: cleanTime,
      });

      // Save initial section pricing if provided
      if (created?.showId) {
        const pricingList = modalSections
          .filter((s) => modalSectionPrices[s.sectionId] !== undefined && modalSectionPrices[s.sectionId] !== '')
          .map((s) => ({
            sectionId: Number(s.sectionId),
            price: Number(modalSectionPrices[s.sectionId]),
          }));
        if (pricingList.length > 0) {
          try {
            await hostScheduleApi.saveShowPricing(created.showId, pricingList);
          } catch (pErr) {
            console.warn('Failed to save initial show pricing:', pErr);
          }
        }
      }

      setShowModal(false);
      showToast(`Scheduled show on ${selectedDate} at ${cleanTime}`, 'success');
      loadScheduleDetails();
    } catch (err) {
      setConflictError(err.message || 'Failed to create showtime');
    }
  };

  // Cancel Show
  const [cancelModalShow, setCancelModalShow] = useState(null);
  const [showCancellationReason, setShowCancellationReason] = useState('');

  const handleConfirmCancelShow = async () => {
    if (!cancelModalShow) return;
    try {
      await hostScheduleApi.cancelShow(cancelModalShow.showId, showCancellationReason || 'Host operational adjustment');
      showToast(`Show cancelled successfully`, 'warning');
      setCancelModalShow(null);
      setShowCancellationReason('');
      loadScheduleDetails();
    } catch (err) {
      showToast(err.message || 'Failed to cancel show', 'error');
    }
  };

  if (!currentVenue) {
    return (
      <div className="p-12 text-center rounded-3xl bg-[#0F1420] border border-white/10 space-y-4">
        <Film className="w-16 h-16 text-slate-600 mx-auto" />
        <h2 className="text-xl font-bold text-white">No Theatre Facility Selected</h2>
        <p className="text-sm text-slate-400">
          Please select or register a cinema facility to manage weekly schedules and showtimes.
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
            <Film className="w-6 h-6 text-indigo-400" />
            <span>Showtimes &amp; Weekly Schedules</span>
          </h1>
          <p className="text-xs text-slate-400 mt-1">
            Publish weekly programs and link language-specific releases for{' '}
            <strong className="text-slate-200">{currentVenue.theatreName || currentVenue.name}</strong>.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            id="btn-create-schedule"
            onClick={handleOpenCreateScheduleModal}
            className="px-3.5 py-2.5 rounded-xl bg-white/10 hover:bg-white/15 text-white text-xs font-semibold border border-white/10 flex items-center gap-1.5 transition-all cursor-pointer"
          >
            <CalendarDays className="w-4 h-4 text-emerald-400" />
            <span>+ Create Weekly Schedule</span>
          </button>

          <button
            type="button"
            id="btn-link-releases"
            onClick={() => setIsLinkedReleasesModalOpen(true)}
            className="px-3.5 py-2.5 rounded-xl bg-white/10 hover:bg-white/15 text-white text-xs font-semibold border border-white/10 flex items-center gap-1.5 transition-all cursor-pointer"
          >
            <Layers className="w-4 h-4 text-indigo-400" />
            <span>Link Movie Releases ({linkedReleases.length})</span>
          </button>

          <button
            type="button"
            id="btn-add-showtime"
            onClick={() => setShowModal(true)}
            className="px-4 py-2.5 rounded-xl bg-gradient-to-r from-emerald-500 to-teal-600 hover:from-emerald-400 hover:to-teal-500 text-white text-xs font-semibold shadow-lg shadow-emerald-500/20 flex items-center gap-1.5 transition-all cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>+ Schedule New Showtime</span>
          </button>
        </div>
      </div>

      {/* Schedule Selector Strip */}
      {schedules.length === 0 ? (
        <div className="p-8 text-center rounded-2xl bg-[#0F1420] border border-white/10 space-y-3">
          <CalendarDays className="w-10 h-10 text-slate-600 mx-auto" />
          <p className="text-sm font-semibold text-slate-300">No Weekly Schedules Found</p>
          <p className="text-xs text-slate-400">
            Create your first weekly schedule (Friday to Thursday) to begin programming showtimes.
          </p>
          <button
            type="button"
            onClick={handleOpenCreateScheduleModal}
            className="px-4 py-2 rounded-xl bg-emerald-500 text-white text-xs font-bold inline-flex items-center gap-1.5"
          >
            <Plus className="w-4 h-4" />
            <span>+ Create Weekly Schedule</span>
          </button>
        </div>
      ) : (
        <div className="p-4 rounded-2xl bg-[#0F1420] border border-white/10 flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <span className="text-xs font-bold text-slate-400 uppercase tracking-wider">Active Schedule:</span>
            <select
              id="select-active-schedule"
              value={selectedScheduleId || ''}
              onChange={(e) => {
                setSelectedScheduleId(e.target.value);
                const match = schedules.find((s) => String(s.scheduleId) === e.target.value);
                if (match) setSelectedDate(match.fromDate);
              }}
              className="px-3 py-1.5 bg-[#0A0D14] border border-white/10 rounded-xl text-xs font-bold text-white focus:outline-none focus:border-indigo-500 cursor-pointer"
            >
              {schedules.map((s) => (
                <option key={s.scheduleId} value={s.scheduleId}>
                  {s.fromDate} to {s.toDate} [{s.scheduleStatus || 'ACTIVE'}]
                </option>
              ))}
            </select>

            <span
              className={`text-xs px-2.5 py-0.5 rounded-full font-bold border ${
                activeSchedule?.scheduleStatus === 'ACTIVE'
                  ? 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30'
                  : 'bg-amber-500/15 text-amber-300 border-amber-500/30'
              }`}
            >
              {activeSchedule?.scheduleStatus || 'ACTIVE'}
            </span>
          </div>

          <div className="flex items-center gap-2">
            {activeSchedule?.scheduleStatus === 'DRAFT' && (
              <button
                type="button"
                id="btn-publish-schedule"
                onClick={handlePublishSchedule}
                className="px-3 py-1.5 rounded-xl bg-emerald-500/20 text-emerald-300 border border-emerald-500/40 text-xs font-bold hover:bg-emerald-500/30 transition-all cursor-pointer"
              >
                Publish Schedule
              </button>
            )}

            {activeSchedule?.scheduleStatus === 'ACTIVE' && (
              <button
                type="button"
                id="btn-deactivate-schedule"
                onClick={() => setIsDeactivateModalOpen(true)}
                className="px-3 py-1.5 rounded-xl bg-amber-500/20 text-amber-300 border border-amber-500/40 text-xs font-bold hover:bg-amber-500/30 transition-all cursor-pointer"
              >
                Deactivate Schedule
              </button>
            )}

            {activeSchedule?.scheduleStatus === 'INACTIVE' && (
              <button
                type="button"
                id="btn-reactivate-schedule"
                onClick={handleReactivateSchedule}
                className="px-3 py-1.5 rounded-xl bg-emerald-500/20 text-emerald-300 border border-emerald-500/40 text-xs font-bold hover:bg-emerald-500/30 transition-all cursor-pointer"
              >
                Reactivate Schedule
              </button>
            )}

            <button
              type="button"
              id="btn-delete-schedule"
              onClick={handleDeleteSchedule}
              className="p-1.5 rounded-xl text-slate-500 hover:text-rose-400 hover:bg-rose-500/10 transition-colors cursor-pointer"
              title="Delete Schedule"
            >
              <Trash2 className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/* 7-Day Date Strip */}
      {schedules.length > 0 && (
        <div className="flex items-center gap-2 overflow-x-auto pb-1">
          {scheduleSevenDays.map((d) => {
            const isSelected = d.isoDate === selectedDate;
            const dayShows = shows.filter((s) => s.showDate === d.isoDate);
            return (
              <button
                key={d.isoDate}
                type="button"
                id={`date-tab-${d.isoDate}`}
                onClick={() => setSelectedDate(d.isoDate)}
                className={`flex-1 min-w-[110px] p-3 rounded-2xl border text-center transition-all cursor-pointer ${
                  isSelected
                    ? 'bg-gradient-to-b from-indigo-500/20 to-teal-500/10 border-indigo-500/50 shadow-lg shadow-indigo-500/10'
                    : 'bg-[#0F1420] border-white/5 hover:border-white/15 text-slate-400'
                }`}
              >
                <p className="text-[10px] font-bold uppercase tracking-wider text-slate-400">{d.dayName}</p>
                <p className={`text-base font-extrabold mt-0.5 ${isSelected ? 'text-white' : 'text-slate-200'}`}>
                  {d.displayDate}
                </p>
                <span className="inline-block mt-1 text-[10px] px-1.5 py-0.2 rounded bg-white/5 font-semibold text-slate-300">
                  {dayShows.length} Shows
                </span>
              </button>
            );
          })}
        </div>
      )}

      {/* Screen Filter Strip */}
      {schedules.length > 0 && auditoriums.length > 0 && (
        <div className="flex items-center justify-between text-xs pb-1">
          <div className="flex items-center gap-2">
            <Filter className="w-3.5 h-3.5 text-slate-400" />
            <span className="text-slate-400 font-semibold">Filter by Screen:</span>
            <button
              type="button"
              onClick={() => setSelectedScreenFilter('ALL')}
              className={`px-2.5 py-1 rounded-lg font-bold transition-all ${
                selectedScreenFilter === 'ALL'
                  ? 'bg-indigo-500/20 text-indigo-300 border border-indigo-500/40'
                  : 'bg-white/5 text-slate-400 hover:text-white'
              }`}
            >
              All Screens ({shows.filter((s) => s.showDate === selectedDate).length})
            </button>
            {auditoriums.map((audi) => {
              const count = shows.filter(
                (s) => s.showDate === selectedDate && String(s.auditoriumId) === String(audi.auditoriumId)
              ).length;
              return (
                <button
                  key={audi.auditoriumId}
                  type="button"
                  onClick={() => setSelectedScreenFilter(String(audi.auditoriumId))}
                  className={`px-2.5 py-1 rounded-lg font-bold transition-all ${
                    String(selectedScreenFilter) === String(audi.auditoriumId)
                      ? 'bg-indigo-500/20 text-indigo-300 border border-indigo-500/40'
                      : 'bg-white/5 text-slate-400 hover:text-white'
                  }`}
                >
                  {audi.auditoriumName} ({count})
                </button>
              );
            })}
          </div>
        </div>
      )}

      {/* Shows Display Grid */}
      {schedules.length > 0 && (
        <div className="space-y-4">
          {displayedShows.length === 0 ? (
            <div className="p-12 text-center rounded-3xl bg-[#0F1420] border border-white/10 space-y-3">
              <Clock className="w-12 h-12 text-slate-600 mx-auto" />
              <h3 className="text-base font-bold text-slate-300">No Showtimes Scheduled for this Date</h3>
              <p className="text-xs text-slate-400 max-w-sm mx-auto">
                No screenings programmed for {selectedDate}. Click &ldquo;+ Schedule New Showtime&rdquo; to schedule a movie release.
              </p>
              <button
                type="button"
                onClick={() => setShowModal(true)}
                className="px-4 py-2 rounded-xl bg-emerald-500/20 hover:bg-emerald-500/30 text-emerald-300 border border-emerald-500/40 text-xs font-bold inline-flex items-center gap-1.5 transition-all"
              >
                <Plus className="w-4 h-4" />
                <span>+ Schedule Showtime</span>
              </button>
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
              {displayedShows.map((sh) => {
                const isCancelled = sh.showStatus === 'CANCELLED';
                return (
                  <div
                    key={sh.showId}
                    id={`show-card-${sh.showId}`}
                    className={`p-5 rounded-2xl border transition-all flex flex-col justify-between ${
                      isCancelled
                        ? 'bg-rose-950/20 border-rose-500/30 opacity-70'
                        : 'bg-[#0F1420] border-white/10 hover:border-indigo-500/30 shadow-xl'
                    }`}
                  >
                    <div>
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-bold text-indigo-400 bg-indigo-500/10 px-2 py-0.5 rounded-lg border border-indigo-500/20">
                          {sh.auditoriumName || `Audi ${sh.auditoriumId}`}
                        </span>
                        <span
                          className={`text-[10px] px-2 py-0.5 rounded font-bold border ${
                            isCancelled
                              ? 'bg-rose-500/20 text-rose-300 border-rose-500/40'
                              : 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30'
                          }`}
                        >
                          {sh.showStatus || 'SCHEDULED'}
                        </span>
                      </div>

                      <div className="mt-3">
                        <h3 className="text-sm font-bold text-white leading-tight">
                          {sh.movieTitle}
                        </h3>
                        <div className="flex items-center gap-2 mt-1 text-[11px] text-slate-400">
                          <span>{sh.languageName || 'Hindi'}</span>
                          <span>&bull;</span>
                          <span>{sh.projectionName || '2D'}</span>
                        </div>
                      </div>

                      <div className="mt-4 flex items-center justify-between text-xs">
                        <span className="flex items-center gap-1.5 text-slate-200 font-bold">
                          <Clock className="w-3.5 h-3.5 text-indigo-400" />
                          <span>{sh.showStartTime}</span>
                        </span>
                        <span className="text-slate-400 text-[11px]">Date: {sh.showDate}</span>
                      </div>

                      {isCancelled && sh.cancellationReason && (
                        <p className="mt-3 text-[11px] text-rose-300 bg-rose-500/10 p-2 rounded-lg border border-rose-500/20">
                          Reason: {sh.cancellationReason}
                        </p>
                      )}
                    </div>

                    {!isCancelled && (
                      <div className="mt-4 pt-3 border-t border-white/5 flex items-center justify-end gap-2">
                        <button
                          type="button"
                          id={`btn-pricing-show-${sh.showId}`}
                          onClick={() => handleOpenPricingModal(sh)}
                          className="px-3 py-1 rounded-lg bg-indigo-500/15 hover:bg-indigo-500/25 text-indigo-300 text-xs font-semibold border border-indigo-500/30 transition-colors cursor-pointer"
                        >
                          Section Prices
                        </button>
                        <button
                          type="button"
                          onClick={() => setCancelModalShow(sh)}
                          className="px-3 py-1 rounded-lg text-rose-400 hover:bg-rose-500/10 text-xs font-semibold transition-colors cursor-pointer"
                        >
                          Cancel Show
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Modal: Schedule New Showtime */}
      {showModal && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-md bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <Plus className="w-5 h-5 text-emerald-400" />
                <span>Schedule New Showtime</span>
              </h3>
              <button
                type="button"
                onClick={() => setShowModal(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {conflictError && (
              <div className="p-3 rounded-xl bg-rose-500/15 border border-rose-500/30 text-rose-300 text-xs flex items-start gap-2">
                <AlertCircle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
                <span>{conflictError}</span>
              </div>
            )}

            <form onSubmit={handleCreateShowtime} className="space-y-3.5 text-xs">
              {/* Language-Specific Movie Release Dropdown */}
              <div>
                <label className="text-slate-300 font-semibold block mb-1">
                  Movie Release (Language-Specific) <span className="text-rose-400">*</span>
                </label>
                <select
                  id="select-show-release"
                  required
                  value={newShowForm.releaseKey || newShowForm.movieReleaseId}
                  onChange={(e) => {
                    const val = e.target.value;
                    const parts = val.split('_');
                    setNewShowForm({
                      ...newShowForm,
                      releaseKey: val,
                      movieReleaseId: parts[1] || val,
                    });
                  }}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 font-semibold cursor-pointer"
                >
                  {(linkedReleases.length > 0 ? linkedReleases : allAvailableReleases).map((r) => {
                    const key = `${r.movieId}_${r.movieReleaseId}`;
                    return (
                      <option key={key} value={key}>
                        {r.displayName || `${r.movieTitle} — ${r.languageName} (${r.certificateSymbol || 'UA'} • ${r.movieDuration || 150}m)`}
                      </option>
                    );
                  })}
                </select>
                {linkedReleases.length === 0 && (
                  <p className="text-[10px] text-amber-400 mt-1">
                    Showing all catalog releases. Release will be automatically linked to this schedule.
                  </p>
                )}
              </div>

              {/* Auditorium Dropdown */}
              <div>
                <label className="text-slate-300 font-semibold block mb-1">
                  Auditorium <span className="text-rose-400">*</span>
                </label>
                <select
                  id="select-show-auditorium"
                  required
                  value={newShowForm.auditoriumId}
                  onChange={(e) => setNewShowForm({ ...newShowForm, auditoriumId: e.target.value })}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 cursor-pointer"
                >
                  {auditoriums.map((audi) => (
                    <option key={audi.auditoriumId} value={audi.auditoriumId}>
                      {audi.auditoriumName} ({audi.rows * audi.columns} Seats)
                    </option>
                  ))}
                </select>
              </div>

              {/* Section Pricing Configuration */}
              <div>
                <label className="text-slate-300 font-semibold block mb-1">
                  Section Pricing (₹)
                </label>
                {loadingModalSections ? (
                  <p className="text-[11px] text-slate-400">Loading auditorium sections...</p>
                ) : modalSections.length === 0 ? (
                  <p className="text-[11px] text-slate-500 italic">No sections configured for this auditorium.</p>
                ) : (
                  <div className="space-y-2 p-3 rounded-xl bg-[#0A0D14] border border-white/10">
                    {modalSections.map((sec) => (
                      <div key={sec.sectionId} className="flex items-center justify-between gap-3">
                        <span className="text-xs font-medium text-slate-300">{sec.sectionName}</span>
                        <div className="relative w-28">
                          <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400 text-xs">₹</span>
                          <input
                            type="number"
                            min="0"
                            step="10"
                            placeholder="Price"
                            value={modalSectionPrices[sec.sectionId] || ''}
                            onChange={(e) =>
                              setModalSectionPrices((prev) => ({
                                ...prev,
                                [sec.sectionId]: e.target.value,
                              }))
                            }
                            className="w-full pl-6 pr-2 py-1.5 bg-white/5 border border-white/10 rounded-lg text-white text-xs font-mono focus:outline-none focus:border-emerald-500"
                          />
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              {/* Projection Format Dropdown */}
              <div>
                <label className="text-slate-300 font-semibold block mb-1">
                  Projection Format
                </label>
                <select
                  id="select-show-projection"
                  value={newShowForm.projectionId}
                  onChange={(e) => setNewShowForm({ ...newShowForm, projectionId: e.target.value })}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500 cursor-pointer"
                >
                  {(movieSupportedProjections.length > 0 ? movieSupportedProjections : projections).map((p) => (
                    <option key={p.projectionId} value={p.projectionId}>
                      {p.projectionName}
                    </option>
                  ))}
                </select>
              </div>

              {/* Show Date & Start Time */}
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-slate-300 font-semibold block mb-1">Show Date</label>
                  <input
                    type="text"
                    disabled
                    value={selectedDate}
                    className="w-full px-3 py-2 bg-white/5 border border-white/10 rounded-xl text-slate-400 font-mono"
                  />
                </div>

                <div>
                  <label className="text-slate-300 font-semibold block mb-1">Start Time</label>
                  <input
                    type="time"
                    required
                    id="input-show-start-time"
                    value={newShowForm.showStartTime}
                    onChange={(e) => setNewShowForm({ ...newShowForm, showStartTime: e.target.value })}
                    className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500"
                  />
                </div>
              </div>

              <div className="flex items-center justify-end gap-2.5 pt-3">
                <button
                  type="button"
                  onClick={() => setShowModal(false)}
                  className="px-4 py-2 rounded-xl text-slate-400 hover:text-white"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  id="btn-confirm-schedule-show"
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-emerald-500 to-teal-600 hover:from-emerald-400 hover:to-teal-500 text-white font-bold cursor-pointer"
                >
                  Schedule Show
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: Link Movie Releases to Schedule */}
      {isLinkedReleasesModalOpen && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-lg bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <Layers className="w-5 h-5 text-indigo-400" />
                <span>Link Movie Releases to Weekly Schedule</span>
              </h3>
              <button
                type="button"
                onClick={() => setIsLinkedReleasesModalOpen(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <p className="text-xs text-slate-400">
              Select which language-specific releases to license and schedule during the week of{' '}
              <strong className="text-white">{activeSchedule?.fromDate} to {activeSchedule?.toDate}</strong>.
            </p>

            <div className="max-h-72 overflow-y-auto space-y-2 pr-1 text-xs">
              {allAvailableReleases.length === 0 ? (
                <p className="text-center text-slate-500 py-6">No active releases available in database.</p>
              ) : (
                allAvailableReleases.map((rel) => {
                  const key = `${rel.movieId}_${rel.movieReleaseId}`;
                  const isLinked = linkedReleases.some(
                    (r) => String(r.movieId) === String(rel.movieId) && String(r.movieReleaseId) === String(rel.movieReleaseId)
                  );
                  return (
                    <div
                      key={key}
                      className="p-3 rounded-xl bg-[#0A0D14] border border-white/5 flex items-center justify-between gap-3 hover:border-white/10"
                    >
                      <div>
                        <p className="font-bold text-white text-xs">{rel.movieTitle}</p>
                        <p className="text-[11px] text-slate-400 mt-0.5">
                          Language: <strong className="text-indigo-300">{rel.languageName}</strong> &bull; {rel.certificateSymbol || 'UA'} &bull; {rel.movieDuration || 150}m
                        </p>
                      </div>

                      <button
                        type="button"
                        onClick={() => handleToggleLinkRelease(rel)}
                        className={`px-3 py-1.5 rounded-xl text-xs font-bold transition-all cursor-pointer ${
                          isLinked
                            ? 'bg-rose-500/20 text-rose-300 border border-rose-500/40 hover:bg-rose-500/30'
                            : 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40 hover:bg-emerald-500/30'
                        }`}
                      >
                        {isLinked ? 'Unlink' : 'Link to Schedule'}
                      </button>
                    </div>
                  );
                })
              )}
            </div>

            <div className="flex justify-end pt-2">
              <button
                type="button"
                onClick={() => setIsLinkedReleasesModalOpen(false)}
                className="px-4 py-2 rounded-xl bg-white/10 hover:bg-white/15 text-white text-xs font-semibold"
              >
                Done
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Modal: Create Weekly Schedule */}
      {isCreateScheduleModalOpen && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-md bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <CalendarDays className="w-5 h-5 text-emerald-400" />
                <span>Create Weekly Schedule (Friday–Thursday)</span>
              </h3>
              <button
                type="button"
                onClick={() => setIsCreateScheduleModalOpen(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {scheduleDateError && (
              <div className="p-3 rounded-xl bg-rose-500/15 border border-rose-500/30 text-rose-300 text-xs">
                {scheduleDateError}
              </div>
            )}

            <form onSubmit={handleCreateWeeklySchedule} className="space-y-3.5 text-xs">
              <div>
                <label className="text-slate-300 font-semibold block mb-1">
                  Schedule Start Date (Must be a Friday) <span className="text-rose-400">*</span>
                </label>
                <input
                  type="date"
                  required
                  id="input-schedule-from-date"
                  value={newScheduleData.fromDate}
                  onChange={(e) => handleFromDateChange(e.target.value)}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500"
                />
              </div>

              <div>
                <label className="text-slate-300 font-semibold block mb-1">Schedule End Date (Following Thursday)</label>
                <input
                  type="date"
                  disabled
                  value={newScheduleData.toDate}
                  className="w-full px-3 py-2 bg-white/5 border border-white/10 rounded-xl text-slate-400 font-mono"
                />
              </div>

              <div>
                <label className="text-slate-300 font-semibold block mb-1">Booking Opening Date</label>
                <input
                  type="date"
                  required
                  id="input-schedule-booking-start"
                  value={newScheduleData.bookingStartDate}
                  onChange={(e) => setNewScheduleData({ ...newScheduleData, bookingStartDate: e.target.value })}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-emerald-500"
                />
              </div>

              <div className="flex items-center justify-end gap-2.5 pt-3">
                <button
                  type="button"
                  onClick={() => setIsCreateScheduleModalOpen(false)}
                  className="px-4 py-2 rounded-xl text-slate-400 hover:text-white"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  id="btn-confirm-create-schedule"
                  className="px-4 py-2 rounded-xl bg-gradient-to-r from-emerald-500 to-teal-600 text-white font-bold cursor-pointer"
                >
                  Create Schedule
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: Deactivate Schedule */}
      {isDeactivateModalOpen && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-md bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <Power className="w-5 h-5 text-amber-400" />
                <span>Deactivate Schedule</span>
              </h3>
              <button
                type="button"
                onClick={() => setIsDeactivateModalOpen(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleConfirmDeactivateSchedule} className="space-y-3.5 text-xs">
              <div>
                <label className="text-slate-300 font-semibold block mb-1">Deactivation Mode</label>
                <select
                  value={deactivateMode}
                  onChange={(e) => setDeactivateMode(e.target.value)}
                  className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-amber-500 cursor-pointer"
                >
                  <option value="MAINTENANCE">MAINTENANCE (Pause booking, keep shows)</option>
                  <option value="CANCEL_ALL_SHOWS">CANCEL_ALL_SHOWS (Cancel all active showtimes)</option>
                </select>
              </div>

              {deactivateMode === 'CANCEL_ALL_SHOWS' && (
                <div>
                  <label className="text-slate-300 font-semibold block mb-1">
                    Cancellation Reason <span className="text-rose-400">*</span>
                  </label>
                  <textarea
                    required
                    value={scheduleCancelReason}
                    onChange={(e) => setScheduleCancelReason(e.target.value)}
                    placeholder="Provide reason for show cancellations (e.g. Auditorium renovation)..."
                    className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white focus:outline-none focus:border-rose-500 h-20"
                  />
                </div>
              )}

              <div className="flex items-center justify-end gap-2.5 pt-2">
                <button
                  type="button"
                  onClick={() => setIsDeactivateModalOpen(false)}
                  className="px-4 py-2 rounded-xl text-slate-400 hover:text-white"
                >
                  Close
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-amber-500 hover:bg-amber-400 text-white font-bold cursor-pointer"
                >
                  Confirm Deactivate
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: Cancel Single Show */}
      {cancelModalShow && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-sm bg-[#0F1420] border border-white/15 rounded-3xl p-5 shadow-2xl space-y-4">
            <h3 className="text-sm font-bold text-white flex items-center gap-2">
              <Ban className="w-4 h-4 text-rose-400" />
              <span>Cancel Show</span>
            </h3>
            <p className="text-xs text-slate-300">
              Are you sure you want to cancel the screening of <strong>{cancelModalShow.movieTitle}</strong> at{' '}
              {cancelModalShow.showStartTime} on {cancelModalShow.showDate}?
            </p>
            <div>
              <label className="text-slate-300 font-semibold block mb-1 text-xs">Cancellation Reason</label>
              <input
                type="text"
                value={showCancellationReason}
                onChange={(e) => setShowCancellationReason(e.target.value)}
                placeholder="e.g. Projector lamp maintenance"
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 rounded-xl text-white text-xs focus:outline-none focus:border-rose-500"
              />
            </div>
            <div className="flex items-center justify-end gap-2 pt-2 text-xs">
              <button
                type="button"
                onClick={() => setCancelModalShow(null)}
                className="px-3 py-1.5 rounded-xl text-slate-400 hover:text-white"
              >
                Keep Show
              </button>
              <button
                type="button"
                onClick={handleConfirmCancelShow}
                className="px-4 py-1.5 rounded-xl bg-rose-500 hover:bg-rose-400 text-white font-bold cursor-pointer"
              >
                Confirm Cancellation
              </button>
            </div>
          </div>
        </div>
      )}
      {/* Modal: Edit Section Prices */}
      {pricingModalShow && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
          <div className="w-full max-w-md bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between border-b border-white/10 pb-3">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <Film className="w-5 h-5 text-indigo-400" />
                <span>Configure Section Prices</span>
              </h3>
              <button
                type="button"
                onClick={() => setPricingModalShow(null)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div>
              <p className="text-xs font-bold text-white">{pricingModalShow.movieTitle}</p>
              <p className="text-[11px] text-slate-400 mt-0.5">
                {pricingModalShow.auditoriumName} &bull; {pricingModalShow.showDate} at {pricingModalShow.showStartTime}
              </p>
            </div>

            {loadingPricing ? (
              <p className="text-center text-slate-400 text-xs py-4">Loading section pricing...</p>
            ) : pricingSections.length === 0 ? (
              <p className="text-center text-slate-500 text-xs py-4">No sections found for this auditorium.</p>
            ) : (
              <form onSubmit={handleSavePricing} className="space-y-4 text-xs">
                <div className="space-y-2.5 p-3 rounded-xl bg-[#0A0D14] border border-white/10">
                  {pricingSections.map((sec) => (
                    <div key={sec.sectionId} className="flex items-center justify-between gap-3">
                      <div>
                        <span className="font-semibold text-slate-200">{sec.sectionName}</span>
                        {sec.seatCount !== undefined && (
                          <span className="text-[10px] text-slate-400 block">{sec.seatCount} seats</span>
                        )}
                      </div>
                      <div className="relative w-32">
                        <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400 text-xs">₹</span>
                        <input
                          type="number"
                          required
                          min="0"
                          step="10"
                          id={`input-section-price-${sec.sectionId}`}
                          placeholder="Price"
                          value={editPrices[sec.sectionId] !== undefined ? editPrices[sec.sectionId] : ''}
                          onChange={(e) =>
                            setEditPrices((prev) => ({
                              ...prev,
                              [sec.sectionId]: e.target.value,
                            }))
                          }
                          className="w-full pl-6 pr-2.5 py-1.5 bg-white/5 border border-white/10 rounded-lg text-white font-mono text-xs focus:outline-none focus:border-indigo-500"
                        />
                      </div>
                    </div>
                  ))}
                </div>

                <div className="flex items-center justify-end gap-2.5 pt-2">
                  <button
                    type="button"
                    onClick={() => setPricingModalShow(null)}
                    className="px-4 py-2 rounded-xl text-slate-400 hover:text-white"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    id="btn-save-section-prices"
                    disabled={savingPricing}
                    className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white font-bold cursor-pointer disabled:opacity-50"
                  >
                    {savingPricing ? 'Saving...' : 'Save Prices'}
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
