import React, { useState, useEffect, useRef, useMemo } from 'react';
import Navbar from './components/Navbar';
import HeroBanner from './components/HeroBanner';
import FilterBar from './components/FilterBar';
import MovieGrid from './components/MovieGrid';
import MovieDetails from './components/MovieDetails';
import ShowtimeSelection from './components/ShowtimeSelection';
import SeatLayoutModal from './components/SeatLayoutModal';
import CheckoutModal from './components/CheckoutModal';
import TicketModal from './components/TicketModal';
import TrailerModal from './components/TrailerModal';
import AuthModal from './components/AuthModal';
import CustomerProfileModal from './components/CustomerProfileModal';
import CancelBookingModal from './components/CancelBookingModal';
import Toast from './components/Toast';
import api, {
  normalizeMovie,
  normalizeTheatre,
  normalizeBooking,
} from './services/api';
import {
  getShowtimeSeatKey,
  parseDurationMinutes,
} from './constants/cities';
import {
  Ticket,
  Play,
  MapPin,
  X,
  ChevronRight,
  Building2,
  Bell,
  Check,
  Calendar,
  Clock,
  ThumbsUp,
  QrCode,
  XCircle,
} from 'lucide-react';

/**
 * CineSwift Customer Storefront Portal
 * Pure B2C Consumer Movie Ticketing Storefront (BookMyShow / PVR INOX Style)
 */
export default function App() {
  // Persisted City State (Defaults to "Gwalior")
  const [selectedCity, setSelectedCity] = useState(() => {
    try {
      return localStorage.getItem('cineswift_city') || 'Gwalior';
    } catch {
      return 'Gwalior';
    }
  });

  // Search & Category Navigation States
  const [searchQuery, setSearchQuery] = useState('');
  const [activeCategory, setActiveCategory] = useState('Movies');

  // Browser Geolocation State ({ latitude, longitude })
  const [userLocation, setUserLocation] = useState(() => {
    try {
      const saved = sessionStorage.getItem('cineswift_user_location');
      return saved ? JSON.parse(saved) : null;
    } catch {
      return null;
    }
  });
  const [nearbyRadius, setNearbyRadius] = useState('All'); // 'All' | '5 km' | '10 km' | '25 km'

  // Step 4 Showtime Matrix, Favorite Cinemas, Step 5 Seat Layout & Step 6 Checkout/Tickets States
  const [showtimeContext, setShowtimeContext] = useState(null);
  const [seatLayoutContext, setSeatLayoutContext] = useState(null);
  const [isCheckoutOpen, setIsCheckoutOpen] = useState(() => {
    try {
      return Boolean(sessionStorage.getItem('cineswift_checkout_draft'));
    } catch {
      return false;
    }
  });
  const [pendingCheckoutAfterAuth, setPendingCheckoutAfterAuth] = useState(false);
  const [activeTicketBooking, setActiveTicketBooking] = useState(null);
  const [isProfileOpen, setIsProfileOpen] = useState(false);
  const [cancellationTargetBooking, setCancellationTargetBooking] = useState(null);

  // Live in-memory seat map and user bookings (zero dead mock storage)
  const [bookedSeatsMap, setBookedSeatsMap] = useState({});
  const [bookings, setBookings] = useState([]);

  // Live catalogue state from Spring Boot Backend
  const [backendMovies, setBackendMovies] = useState(null);
  const [backendTheatres, setBackendTheatres] = useState(null);
  const [activeMetadata, setActiveMetadata] = useState({
    languages: [],
    formats: [],
    genres: [],
  });
  const [checkoutDraft, setCheckoutDraft] = useState(() => {
    try {
      const saved = sessionStorage.getItem('cineswift_checkout_draft');
      return saved ? JSON.parse(saved) : null;
    } catch {
      return null;
    }
  });
  const [favoriteCinemas, setFavoriteCinemas] = useState(() => {
    try {
      const saved = localStorage.getItem('cineswift_favorite_cinemas');
      return saved ? JSON.parse(saved) : [];
    } catch {
      return [];
    }
  });
  const [seatBookingSession, setSeatBookingSession] = useState(() => {
    try {
      const saved = sessionStorage.getItem('cineswift_seat_session');
      return saved ? JSON.parse(saved) : null;
    } catch {
      return null;
    }
  });

  useEffect(() => {
    try {
      localStorage.setItem(
        'cineswift_favorite_cinemas',
        JSON.stringify(favoriteCinemas)
      );
    } catch {
      // Ignore storage errors
    }
  }, [favoriteCinemas]);

  // FilterBar States
  const [selectedLanguage, setSelectedLanguage] = useState('All');
  const [selectedFormat, setSelectedFormat] = useState('All');
  const [selectedGenre, setSelectedGenre] = useState('All');
  const [sortBy, setSortBy] = useState('popularity');

  // Persisted User Session State
  const [currentUser, setCurrentUser] = useState(() => {
    try {
      const saved = localStorage.getItem('cineswift_user');
      return saved ? JSON.parse(saved) : null;
    } catch {
      return null;
    }
  });

  // Persisted Upcoming Movie Interest State
  const [interestedMovies, setInterestedMovies] = useState(() => {
    try {
      const saved = localStorage.getItem('cineswift_interested_movies');
      return saved ? JSON.parse(saved) : [];
    } catch {
      return [];
    }
  });

  // Movie Details & Booking Context
  const [selectedMovieForDetails, setSelectedMovieForDetails] = useState(null);
  const [bookingSelection, setBookingSelection] = useState(null);

  // Modal & Notification States
  const [isAuthOpen, setIsAuthOpen] = useState(false);
  const [authInitialTab, setAuthInitialTab] = useState('signin');
  const [toast, setToast] = useState(null);
  const [trailerMovie, setTrailerMovie] = useState(null);

  const catalogSectionRef = useRef(null);

  // Strip dead mock storage on mount & validate real backend session
  useEffect(() => {
    try {
      localStorage.removeItem('cineswift_registered_users');
      localStorage.removeItem('cineswift_bookings');
      localStorage.removeItem('cineswift_booked_seats_map');
    } catch {
      // Ignore storage errors
    }

    // Restore authenticated session via GET /api/users/me if token exists
    const token = api.getToken();
    if (token) {
      api.users
        .getUserMe()
        .then((userData) => {
          if (userData) {
            setCurrentUser(userData);
            api.setUser(userData);
          }
        })
        .catch((err) => {
          if (err.status === 401) {
            api.clearAuth();
            setCurrentUser(null);
          }
        });
    }

    // Subscribe to 401 Unauthorized globally
    const unsubscribeUnauthorized = api.onUnauthorized(() => {
      setCurrentUser(null);
      showToast('Session expired. Please sign in again.', 'info');
    });

    // Fetch active movies from Spring Boot Backend enriched with parallel releases and projections
    api.catalogue
      .getMovies({ status: 'ACTIVE', page: 0, size: 50 })
      .then(async (res) => {
        const list = Array.isArray(res) ? res : res?.content || [];
        if (list.length > 0) {
          const enriched = await Promise.all(
            list.map(async (m) => {
              try {
                const [relsRes, projsRes] = await Promise.allSettled([
                  api.catalogue.getMovieReleases(m.movieId),
                  api.catalogue.getMovieProjections(m.movieId),
                ]);
                const releases = relsRes.status === 'fulfilled' && Array.isArray(relsRes.value) ? relsRes.value : [];
                const projections = projsRes.status === 'fulfilled' && Array.isArray(projsRes.value) ? projsRes.value : [];
                return normalizeMovie(m, releases, projections);
              } catch {
                return normalizeMovie(m, [], []);
              }
            })
          );
          setBackendMovies(enriched);
        }
      })
      .catch((err) => {
        console.warn('Could not fetch active movies from backend:', err);
      });

    // Fetch active metadata filter options strictly from live backend records
    Promise.allSettled([
      api.catalogue.getLanguages(),
      api.catalogue.getProjections(),
      api.catalogue.getGenres(),
    ]).then(([langRes, projRes, genreRes]) => {
      const activeLangs =
        langRes.status === 'fulfilled' && Array.isArray(langRes.value)
          ? langRes.value
              .filter((l) => (l.languageStatus || l.status || 'ACTIVE') === 'ACTIVE')
              .map((l) => l.languageName || l.name)
              .filter(Boolean)
          : [];
      const activeProjs =
        projRes.status === 'fulfilled' && Array.isArray(projRes.value)
          ? projRes.value
              .filter((p) => (p.projectionStatus || p.status || 'ACTIVE') === 'ACTIVE')
              .map((p) => p.projectionName || p.formatName || p.name)
              .filter(Boolean)
          : [];
      const activeGenres =
        genreRes.status === 'fulfilled' && Array.isArray(genreRes.value)
          ? genreRes.value
              .filter((g) => (g.genreStatus || g.status || 'ACTIVE') === 'ACTIVE')
              .map((g) => g.genreName || g.name)
              .filter(Boolean)
          : [];

      setActiveMetadata({
        languages: activeLangs,
        formats: activeProjs,
        genres: activeGenres,
      });
    });

    // Fetch theatres from Spring Boot Backend
    api.theatres
      .getTheatres()
      .then((res) => {
        const list = Array.isArray(res) ? res : [];
        if (list.length > 0) {
          const normalized = list.map((t) => normalizeTheatre(t));
          setBackendTheatres(normalized);
        }
      })
      .catch(() => {
        // Fallback gracefully
      });

    return () => {
      unsubscribeUnauthorized();
    };
  }, []);

  // Fetch real authenticated customer bookings on mount and whenever currentUser changes
  useEffect(() => {
    if (currentUser) {
      api.bookings
        .getMyBookings()
        .then((res) => {
          const list = Array.isArray(res) ? res : [];
          setBookings(list.map((b) => normalizeBooking(b)));
        })
        .catch(() => {
          // Graceful handling
        });
    } else {
      setBookings([]);
    }
  }, [currentUser?.email]);

  // Sync selectedCity to localStorage
  useEffect(() => {
    try {
      localStorage.setItem('cineswift_city', selectedCity);
    } catch {
      // Ignore storage errors
    }
  }, [selectedCity]);

  // Sync currentUser to localStorage
  useEffect(() => {
    try {
      if (currentUser) {
        api.setUser(currentUser);
      } else {
        api.clearUser();
      }
    } catch {
      // Ignore storage errors
    }
  }, [currentUser]);

  // Sync interestedMovies to localStorage
  useEffect(() => {
    try {
      localStorage.setItem(
        'cineswift_interested_movies',
        JSON.stringify(interestedMovies)
      );
    } catch {
      // Ignore storage errors
    }
  }, [interestedMovies]);

  const showToast = (message, type = 'success') => {
    setToast({ message, type });
  };

  const scrollToMainSection = () => {
    requestAnimationFrame(() => {
      const el =
        catalogSectionRef.current ||
        document.getElementById('main-content-section');
      if (el) {
        el.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }
    });
  };

  // Open Movie Details View and smooth scroll to top (re-fetching fresh releases & projections)
  const handleOpenMovieDetails = async (movie) => {
    if (!movie) return;
    setTrailerMovie(null);
    setActiveTicketBooking(null);
    setIsCheckoutOpen(false);
    setPendingCheckoutAfterAuth(false);
    setSeatLayoutContext(null);
    setShowtimeContext(null);
    setSelectedMovieForDetails(movie);
    window.scrollTo({ top: 0, behavior: 'smooth' });

    const movieId = movie.movieId || movie.id;
    if (movieId) {
      try {
        const [relsRes, projsRes] = await Promise.allSettled([
          api.catalogue.getMovieReleases(movieId),
          api.catalogue.getMovieProjections(movieId),
        ]);
        const releases = relsRes.status === 'fulfilled' && Array.isArray(relsRes.value) ? relsRes.value : [];
        const projections = projsRes.status === 'fulfilled' && Array.isArray(projsRes.value) ? projsRes.value : [];
        const freshMovie = normalizeMovie(movie, releases, projections);
        setSelectedMovieForDetails((curr) => {
          if (!curr || (curr.movieId !== movieId && curr.id !== String(movieId))) return curr;
          return { ...curr, ...freshMovie };
        });
      } catch (err) {
        console.warn('Failed to refresh movie releases/projections:', err);
      }
    }
  };

  // Switch Movie inside MovieDetails recommendations
  const handleSwitchMovieDetails = async (movie) => {
    if (!movie) return;
    setActiveTicketBooking(null);
    setIsCheckoutOpen(false);
    setPendingCheckoutAfterAuth(false);
    setSeatLayoutContext(null);
    setShowtimeContext(null);
    setSelectedMovieForDetails(movie);
    window.scrollTo({ top: 0, behavior: 'smooth' });

    const movieId = movie.movieId || movie.id;
    if (movieId) {
      try {
        const [relsRes, projsRes] = await Promise.allSettled([
          api.catalogue.getMovieReleases(movieId),
          api.catalogue.getMovieProjections(movieId),
        ]);
        const releases = relsRes.status === 'fulfilled' && Array.isArray(relsRes.value) ? relsRes.value : [];
        const projections = projsRes.status === 'fulfilled' && Array.isArray(projsRes.value) ? projsRes.value : [];
        const freshMovie = normalizeMovie(movie, releases, projections);
        setSelectedMovieForDetails((curr) => {
          if (!curr || (curr.movieId !== movieId && curr.id !== String(movieId))) return curr;
          return { ...curr, ...freshMovie };
        });
      } catch (err) {
        console.warn('Failed to refresh movie releases/projections:', err);
      }
    }
  };

  // Return to Main Movie Storefront
  const handleBackToMovies = () => {
    setActiveTicketBooking(null);
    setIsCheckoutOpen(false);
    setPendingCheckoutAfterAuth(false);
    setSeatLayoutContext(null);
    setShowtimeContext(null);
    setSelectedMovieForDetails(null);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Brand Logo reset
  const handleLogoClick = () => {
    setActiveTicketBooking(null);
    setIsCheckoutOpen(false);
    setPendingCheckoutAfterAuth(false);
    setSeatLayoutContext(null);
    setShowtimeContext(null);
    setSelectedMovieForDetails(null);
    setSearchQuery('');
    setSelectedLanguage('All');
    setSelectedFormat('All');
    setSelectedGenre('All');
    setSortBy('popularity');
    setActiveCategory('Movies');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // City selection handler
  const handleCitySelect = (cityName) => {
    setSelectedCity(cityName);
    setShowtimeContext((prev) =>
      prev ? { ...prev, focusedCinemaId: null } : null
    );
    showToast(`Location updated to ${cityName}`, 'info');
  };

  // Browser Geolocation Handlers
  const handleLocationDetected = (coords) => {
    setUserLocation(coords);
    try {
      sessionStorage.setItem('cineswift_user_location', JSON.stringify(coords));
    } catch {
      // Ignore storage errors
    }

    // Auto-select city if nearest theatre is within 50 km
    if (backendTheatres && backendTheatres.length > 0) {
      let nearestDist = Infinity;
      let nearestCity = null;
      for (const t of backendTheatres) {
        if (t.theatreLatitude && t.theatreLongitude) {
          const d = api.computeHaversineDistanceKm(
            coords.latitude,
            coords.longitude,
            t.theatreLatitude,
            t.theatreLongitude
          );
          if (d !== null && d < nearestDist) {
            nearestDist = d;
            nearestCity = t.city;
          }
        }
      }
      if (nearestCity && nearestDist <= 50) {
        setSelectedCity(nearestCity);
      }
    }
    showToast('Location detected! Showing cinemas sorted by distance.', 'success');
  };

  const handleClearLocation = () => {
    setUserLocation(null);
    try {
      sessionStorage.removeItem('cineswift_user_location');
    } catch {
      // Ignore storage errors
    }
    showToast('Location filter cleared.', 'info');
  };

  // Search handlers
  const handleSearchChange = (value) => {
    setSearchQuery(value);
  };

  const handleSearchClear = () => {
    setSearchQuery('');
  };

  const handleSelectMovie = (movie) => {
    setSearchQuery('');
    handleOpenMovieDetails(movie);
  };

  // Reset all FilterBar & search criteria
  const handleResetFilters = () => {
    setSelectedLanguage('All');
    setSelectedFormat('All');
    setSelectedGenre('All');
    setSearchQuery('');
    if (activeCategory === 'IMAX & 4DX') {
      setActiveCategory('Movies');
    }
  };

  // Sync Format selection cleanly with "IMAX & 4DX" tab
  const handleFormatChange = (format) => {
    setSelectedFormat(format);
    if (
      activeCategory === 'IMAX & 4DX' &&
      format !== 'All' &&
      format !== 'IMAX 3D' &&
      format !== 'IMAX 2D' &&
      format !== '4DX'
    ) {
      setActiveCategory('Movies');
    }
  };

  // Secondary Navigation Tab handler (hides HeroBanner & Showtime Matrix, scrolls cleanly to top)
  const handleCategoryChange = (category) => {
    setShowtimeContext(null);
    setSelectedMovieForDetails(null);
    setSearchQuery('');
    if (category === 'IMAX & 4DX' || category === 'Movies') {
      setSelectedFormat('All');
    }
    setActiveCategory(category);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Auth-guarded "My Tickets" handler (never alters activeCategory if guest)
  const handleMyTicketsClick = () => {
    if (!currentUser) {
      setAuthInitialTab('signin');
      setIsAuthOpen(true);
      showToast('Please sign in to view your booked tickets', 'info');
      return;
    }
    setShowtimeContext(null);
    setSelectedMovieForDetails(null);
    setSearchQuery('');
    setActiveCategory('My Tickets');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Quick Format pill click from Navbar empty-search Trending dropdown
  const handleQuickFormatSelect = (format) => {
    setShowtimeContext(null);
    setSelectedMovieForDetails(null);
    setSearchQuery('');
    setActiveCategory('Movies');
    setSelectedFormat(format);
    scrollToMainSection();
  };

  // Toggle Interested / Notify Me for Upcoming Movies
  const handleToggleInterested = (movieId, movieTitle) => {
    setInterestedMovies((prev) => {
      const exists = prev.includes(movieId);
      const next = exists
        ? prev.filter((id) => id !== movieId)
        : [...prev, movieId];

      showToast(
        exists
          ? `Removed release alert for ${movieTitle}`
          : `You'll be notified when ${movieTitle} tickets open!`,
        exists ? 'info' : 'success'
      );
      return next;
    });
  };

  // Book Tickets entry handler -> Opens MovieDetails
  const handleBookTickets = (movie) => {
    handleOpenMovieDetails(movie);
  };

  // Toggle persistent favorite cinema venue
  const handleToggleFavoriteCinema = (cinema) => {
    if (!cinema?.id) return;
    const exists = favoriteCinemas.includes(cinema.id);
    setFavoriteCinemas((prev) =>
      prev.includes(cinema.id)
        ? prev.filter((id) => id !== cinema.id)
        : [cinema.id, ...prev]
    );
    showToast(
      exists
        ? `Removed ${cinema.name} from favorite cinemas`
        : `Added ${cinema.name} to favorite cinemas`,
      'info'
    );
  };

  // Persist Step 4 seat-count selection & immediately launch Step 5 Interactive Seat Layout
  const handleSelectSeatCountComplete = ({
    movie,
    cinema,
    date,
    showtime,
    language,
    format,
    seatCount,
  }) => {
    const payload = {
      movieId: movie.id,
      movieTitle: movie.title,
      cinemaId: cinema.id,
      cinemaName: cinema.name,
      dateIso: date.isoDate,
      dateLabel: date.label,
      showtimeTime: showtime.time,
      showtimeFormat: showtime.format,
      language,
      format,
      seatCount,
      city: selectedCity,
    };
    setSeatBookingSession(payload);
    try {
      sessionStorage.setItem('cineswift_seat_session', JSON.stringify(payload));
    } catch {
      // Ignore storage errors
    }
    setSeatLayoutContext({
      movie,
      cinema,
      date,
      showtime,
      language,
      format,
      seatCount,
    });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Persist locked seat map draft & enforce Auth Guard before Step 6 Checkout
  const handleProceedToCheckout = (bookingDraft) => {
    if (!bookingDraft) return;
    setCheckoutDraft(bookingDraft);
    try {
      sessionStorage.setItem(
        'cineswift_checkout_draft',
        JSON.stringify(bookingDraft)
      );
    } catch {
      // Ignore storage errors
    }

    if (!currentUser) {
      setPendingCheckoutAfterAuth(true);
      setAuthInitialTab('signin');
      setIsAuthOpen(true);
      showToast('Please sign in to complete your ticket booking', 'info');
      return;
    }

    setSeatLayoutContext(null);
    setIsCheckoutOpen(true);
  };

  // Complete atomic payment: persist booking, mark seats BOOKED in localStorage, open M-Ticket
  const handleConfirmPaymentComplete = (bookingRecord) => {
    if (!bookingRecord) return;
    const showKey = getShowtimeSeatKey({
      movieId: bookingRecord.movieId,
      cinemaId: bookingRecord.cinemaId,
      dateIso: bookingRecord.dateIso,
      showtimeTime: bookingRecord.showtimeTime,
    });

    setBookedSeatsMap((prev) => {
      const updated = new Set(prev[showKey] || []);
      (bookingRecord.seatIds || []).forEach((id) => updated.add(id));
      return { ...prev, [showKey]: Array.from(updated) };
    });

    setBookings((prev) => [bookingRecord, ...prev]);
    setIsCheckoutOpen(false);
    setSeatLayoutContext(null);
    setCheckoutDraft(null);
    try {
      sessionStorage.removeItem('cineswift_checkout_draft');
      sessionStorage.removeItem('cineswift_seat_session');
    } catch {
      // Ignore storage errors
    }

    setActiveTicketBooking(bookingRecord);
    showToast(
      `Booking confirmed! M-Ticket ${bookingRecord.bookingReference || bookingRecord.id} is ready.`,
      'success'
    );
  };

  // Authoritative manual hold release handler
  const handleReleaseHold = () => {
    setIsCheckoutOpen(false);
    setCheckoutDraft(null);
    try {
      sessionStorage.removeItem('cineswift_checkout_draft');
      sessionStorage.removeItem('cineswift_seat_session');
    } catch {
      // Ignore storage errors
    }
    setSeatLayoutContext(null);
    showToast('Seat hold released.', 'info');
  };

  // Authoritative session lock expiry handler
  const handleLockExpired = () => {
    setIsCheckoutOpen(false);
    setCheckoutDraft(null);
    try {
      sessionStorage.removeItem('cineswift_checkout_draft');
      sessionStorage.removeItem('cineswift_seat_session');
    } catch {
      // Ignore storage errors
    }
    setSeatLayoutContext(null);
    showToast(
      'Reservation expired! Seats have been released back to general availability.',
      'error'
    );
  };

  // Confirm cancellation and release seats back to AVAILABLE
  const handleConfirmCancelBooking = async (bookingId, cancellationReason) => {
    const reason = cancellationReason || 'Customer requested refund';
    const cancelledBooking = await api.bookings.cancelBooking(bookingId, reason);
    const resolvedStatus = cancelledBooking?.bookingStatus || 'CANCELLED';
    const resolvedRefund = cancelledBooking?.refundStatus || 'COMPLETED';
    const resolvedPayment = cancelledBooking?.paymentStatus || 'SUCCEEDED';
    const resolvedReason = cancelledBooking?.cancellationReason || reason;

    setBookings((prev) =>
      prev.map((b) =>
        b.id === bookingId || b.bookingReference === bookingId || String(b.bookingId) === String(bookingId)
          ? {
              ...b,
              status: resolvedStatus,
              bookingStatus: resolvedStatus,
              ticketStatus: 'CANCELLED',
              paymentStatus: resolvedPayment,
              refundStatus: resolvedRefund,
              cancellationReason: resolvedReason,
              cancelledAt: new Date().toISOString(),
            }
          : b
      )
    );

    setActiveTicketBooking((prev) =>
      prev && (prev.id === bookingId || prev.bookingReference === bookingId || String(prev.bookingId) === String(bookingId))
        ? {
            ...prev,
            status: resolvedStatus,
            bookingStatus: resolvedStatus,
            ticketStatus: 'CANCELLED',
            paymentStatus: resolvedPayment,
            refundStatus: resolvedRefund,
            cancellationReason: resolvedReason,
            cancelledAt: new Date().toISOString(),
          }
        : prev
    );

    showToast('Booking cancelled. Full refund initiated!', 'info');
  };

  // Customer Profile Handlers wired directly to Spring Boot backend
  const handleUpdatePhone = async (newPhone) => {
    if (!currentUser) return;
    try {
      const updated = await api.users.updatePhoneNumber(newPhone);
      const nextUser = { ...currentUser, phoneNumber: newPhone, ...(updated || {}) };
      setCurrentUser(nextUser);
      api.setUser(nextUser);
      showToast('Phone number updated successfully!', 'success');
    } catch (err) {
      showToast(err.message || 'Failed to update phone number', 'error');
    }
  };

  const handleChangePassword = async (currentPassword, newPassword) => {
    if (!currentUser) return false;
    try {
      await api.auth.changePassword({ currentPassword, newPassword });
      api.clearAuth();
      setCurrentUser(null);
      setBookings([]);
      setIsProfileOpen(false);
      setAuthInitialTab('signin');
      setIsAuthOpen(true);
      showToast(
        'Password changed successfully! Please sign in with your new password.',
        'success'
      );
      return true;
    } catch (err) {
      showToast(err.message || 'Failed to change password', 'error');
      return false;
    }
  };

  const handleDeactivateAccount = async () => {
    if (!currentUser) return;
    try {
      await api.users.deactivateMyAccount();
    } catch {
      // Proceed with local logout regardless
    }
    api.clearAuth();
    setCurrentUser(null);
    setBookings([]);
    setIsProfileOpen(false);
    showToast('Account deactivated successfully.', 'info');
  };

  // Language & Format selection inside MovieDetails -> Opens Step 4 Showtime Matrix
  const handleSelectLanguageFormat = ({
    movie,
    selectedLanguage: lang,
    selectedFormat: fmt,
  }) => {
    const context = {
      movie,
      selectedLanguage: lang,
      selectedFormat: fmt,
      city: selectedCity,
    };
    setBookingSelection(context);
    try {
      sessionStorage.setItem(
        'cineswift_booking_selection',
        JSON.stringify({
          movieId: movie.id,
          movieTitle: movie.title,
          selectedLanguage: lang,
          selectedFormat: fmt,
          city: selectedCity,
        })
      );
    } catch {
      // Ignore storage errors
    }
    setSelectedMovieForDetails(null);
    setShowtimeContext({
      movie,
      selectedLanguage: lang,
      selectedFormat: fmt,
      focusedCinemaId: null,
    });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Auth handlers
  const handleOpenAuth = (tab = 'signin') => {
    setAuthInitialTab(tab);
    setIsAuthOpen(true);
  };

  const handleCloseAuth = () => {
    setIsAuthOpen(false);
    setPendingCheckoutAfterAuth(false);
  };

  const handleLoginSuccess = (userObj, message) => {
    setCurrentUser(userObj);
    api.setUser(userObj);
    setIsAuthOpen(false);

    // Refresh bookings for logged in customer
    api.bookings
      .getMyBookings()
      .then((list) => {
        const items = Array.isArray(list) ? list : [];
        setBookings(items.map((b) => normalizeBooking(b)));
      })
      .catch(() => {});

    if (pendingCheckoutAfterAuth && checkoutDraft) {
      setPendingCheckoutAfterAuth(false);
      setSeatLayoutContext(null);
      setIsCheckoutOpen(true);
      showToast(
        message || `Signed in! Resuming checkout for ${checkoutDraft.movieTitle}.`,
        'success'
      );
      return;
    }
    const displayName =
      userObj?.fullName ||
      userObj?.email ||
      'Member';
    showToast(message || `Welcome, ${displayName}!`, 'success');
  };

  const handleLogout = () => {
    api.clearAuth();
    setCurrentUser(null);
    setBookings([]);
    if (activeCategory === 'My Tickets') {
      setActiveCategory('Movies');
    }
    showToast('You have been signed out.', 'info');
  };

  // Format interested counts (e.g., 42849 -> "42.8K", 42850 -> "42.9K")
  const formatInterestedCount = (base, isInterested) => {
    const count = (base || 35049) + (isInterested ? 1 : 0);
    return `${(count / 1000).toFixed(1)}K Interested`;
  };

  // Derived Catalog Slices from live backend with robust graceful fallback
  const allMovies = useMemo(() => {
    if (backendMovies && backendMovies.length > 0) return backendMovies;
    return [];
  }, [backendMovies]);

  const allTheatres = useMemo(() => {
    if (backendTheatres && backendTheatres.length > 0) return backendTheatres;
    return [];
  }, [backendTheatres]);

  const cityCinemas = useMemo(() => {
    let list = allTheatres;
    if (userLocation && list.length > 0) {
      list = list.map((t) => {
        const dist =
          t.theatreLatitude && t.theatreLongitude
            ? api.computeHaversineDistanceKm(
                userLocation.latitude,
                userLocation.longitude,
                t.theatreLatitude,
                t.theatreLongitude
              )
            : null;
        return { ...t, distanceKm: dist };
      });

      if (nearbyRadius !== 'All') {
        const maxKm = parseFloat(nearbyRadius);
        list = list.filter((t) => t.distanceKm !== null && t.distanceKm <= maxKm);
      }

      return [...list].sort((a, b) => {
        if (a.distanceKm === null) return 1;
        if (b.distanceKm === null) return -1;
        return a.distanceKm - b.distanceKm;
      });
    }

    if (list.length > 0) {
      const filtered = list.filter(
        (t) => (t.city || '').toLowerCase() === (selectedCity || '').toLowerCase()
      );
      if (filtered.length > 0) return filtered;
    }
    return [];
  }, [allTheatres, selectedCity, userLocation, nearbyRadius]);

  const upcomingMovies = useMemo(
    () => allMovies.filter((m) => m.isUpcoming),
    [allMovies]
  );
  const nowShowingMovies = useMemo(
    () => allMovies.filter((m) => !m.isUpcoming),
    [allMovies]
  );

  const filterLanguages = useMemo(() => {
    return ['All', ...activeMetadata.languages];
  }, [activeMetadata.languages]);

  const filterFormats = useMemo(() => {
    return ['All', ...activeMetadata.formats];
  }, [activeMetadata.formats]);

  const filterGenres = useMemo(() => {
    return ['All', ...activeMetadata.genres];
  }, [activeMetadata.genres]);

  const normalizedSearch = searchQuery.trim().toLowerCase();

  // Open Showtime Matrix directly for a specific cinema from the Cinemas tab
  const handleOpenCinemaShowtimes = (cinema) => {
    const topMovie =
      nowShowingMovies.find((m) =>
        m.formats?.some((fmt) => cinema.formats?.includes(fmt))
      ) ||
      nowShowingMovies[0] ||
      allMovies[0];
    const pickedFormat =
      cinema.formats?.find((fmt) => topMovie?.formats?.includes(fmt)) ||
      topMovie?.formats?.[0] ||
      '';
    const pickedLang = topMovie?.languages?.[0] || '';

    setSelectedMovieForDetails(null);
    setShowtimeContext({
      movie: topMovie,
      selectedLanguage: pickedLang,
      selectedFormat: pickedFormat,
      focusedCinemaId: cinema.id,
    });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  // Multi-criteria Filter + Sort Engine across 8 Now Showing Movies
  const filteredAndSortedMovies = useMemo(() => {
    const filtered = nowShowingMovies.filter((movie) => {
      // Search filter
      if (normalizedSearch) {
        const matchesSearch =
          movie.title.toLowerCase().includes(normalizedSearch) ||
          movie.genres.some((g) => g.toLowerCase().includes(normalizedSearch)) ||
          movie.formats.some((f) => f.toLowerCase().includes(normalizedSearch)) ||
          movie.languages.some((l) => l.toLowerCase().includes(normalizedSearch));
        if (!matchesSearch) return false;
      }

      // Secondary Navbar "IMAX & 4DX" sync rule
      if (activeCategory === 'IMAX & 4DX' && selectedFormat === 'All') {
        const hasPremium = movie.formats.some(
          (f) => f === 'IMAX 3D' || f === 'IMAX 2D' || f === '4DX'
        );
        if (!hasPremium) return false;
      }

      // Language pill filter
      if (
        selectedLanguage !== 'All' &&
        !movie.languages.includes(selectedLanguage)
      ) {
        return false;
      }

      // Format pill filter
      if (
        selectedFormat !== 'All' &&
        !movie.formats.includes(selectedFormat)
      ) {
        return false;
      }

      // Genre pill filter
      if (selectedGenre !== 'All' && !movie.genres.includes(selectedGenre)) {
        return false;
      }

      return true;
    });

    // Apply Sort mode (popularity | duration)
    return [...filtered].sort((a, b) => {
      if (sortBy === 'duration') {
        return (
          parseDurationMinutes(a.duration) - parseDurationMinutes(b.duration)
        );
      }
      return (Number(b.id) || 0) - (Number(a.id) || 0);
    });
  }, [
    nowShowingMovies,
    normalizedSearch,
    activeCategory,
    selectedLanguage,
    selectedFormat,
    selectedGenre,
    sortBy,
  ]);

  // Consumer Section Heading & Subtitle
  const getSectionHeader = () => {
    if (normalizedSearch) {
      return {
        title: `Search Results for '${searchQuery}'`,
        subtitle: `Showing matching titles & experiences in ${selectedCity}`,
      };
    }

    switch (activeCategory) {
      case 'Cinemas':
        return {
          title: `Cinemas in ${selectedCity}`,
          subtitle: `Explore top multiplexes, IMAX screens, and Dolby Atmos venues in ${selectedCity}`,
        };
      case 'IMAX & 4DX':
        return {
          title: `IMAX & 4DX Experiences in ${selectedCity}`,
          subtitle: 'Large-format laser projection and immersive 4DX motion auditoriums',
        };
      case 'Trailers':
        return {
          title: 'Latest Movie Trailers',
          subtitle: 'Watch official 4K teasers and previews for trending & upcoming releases',
        };
      case 'Upcoming Releases':
        return {
          title: 'Upcoming Releases',
          subtitle: 'Set instant ticket release alerts for the biggest upcoming blockbusters',
        };
      case 'My Tickets':
        return {
          title: 'My Tickets',
          subtitle: currentUser
            ? `Digital M-Tickets & booking history for ${
                currentUser.fullName ||
                currentUser.email
              }`
            : 'Your digital passes',
        };
      default:
        return {
          title: `Recommended Movies in ${selectedCity}`,
          subtitle: 'Book instant seats in IMAX 3D, 4DX, and Dolby Atmos near you',
        };
    }
  };

  const sectionHeader = getSectionHeader();

  return (
    <div className="min-h-screen bg-[#0A0D14] text-slate-100 flex flex-col">
      {/* BookMyShow-Style Consumer Navigation Header */}
      <Navbar
        currentUser={currentUser}
        selectedCity={selectedCity}
        searchQuery={searchQuery}
        activeCategory={activeCategory}
        movies={allMovies}
        cinemas={cityCinemas}
        userLocation={userLocation}
        onLocationDetected={handleLocationDetected}
        onClearLocation={handleClearLocation}
        onShowToast={showToast}
        onCategoryChange={handleCategoryChange}
        onSearchChange={handleSearchChange}
        onSearchClear={handleSearchClear}
        onSelectMovie={handleSelectMovie}
        onCitySelect={handleCitySelect}
        onLogoClick={handleLogoClick}
        onOpenAuth={handleOpenAuth}
        onLogout={handleLogout}
        onOpenProfile={() => setIsProfileOpen(true)}
        onMyTicketsClick={handleMyTicketsClick}
        onQuickFormatSelect={handleQuickFormatSelect}
      />

      {showtimeContext ? (
        <ShowtimeSelection
          movie={showtimeContext.movie}
          initialLanguage={showtimeContext.selectedLanguage}
          initialFormat={showtimeContext.selectedFormat}
          focusedCinemaId={showtimeContext.focusedCinemaId}
          selectedCity={selectedCity}
          cinemas={cityCinemas}
          favoriteCinemas={favoriteCinemas}
          userLocation={userLocation}
          nearbyRadius={nearbyRadius}
          onRadiusChange={setNearbyRadius}
          onClearLocation={handleClearLocation}
          onToggleFavoriteCinema={handleToggleFavoriteCinema}
          onBackToMovieDetails={(movie) => {
            setShowtimeContext(null);
            setSelectedMovieForDetails(movie);
            window.scrollTo({ top: 0, behavior: 'smooth' });
          }}
          onSelectSeatCountComplete={handleSelectSeatCountComplete}
          onShowToast={showToast}
        />
      ) : selectedMovieForDetails ? (
        <MovieDetails
          movie={selectedMovieForDetails}
          allMovies={nowShowingMovies}
          selectedCity={selectedCity}
          currentUser={currentUser}
          onBack={handleBackToMovies}
          onSwitchMovie={handleSwitchMovieDetails}
          onWatchTrailer={(movie) => setTrailerMovie(movie)}
          onSelectLanguageFormat={handleSelectLanguageFormat}
          onShareToast={showToast}
        />
      ) : (
        <>
          {/* Widescreen Blockbuster Hero Carousel (Rendered on Home Movies tab only) */}
          {activeCategory === 'Movies' && !normalizedSearch && (
            <HeroBanner
              slides={nowShowingMovies.length > 0 ? nowShowingMovies.slice(0, 5) : allMovies.slice(0, 5)}
              selectedCity={selectedCity}
              onBookTickets={handleBookTickets}
              onWatchTrailer={(movie) => setTrailerMovie(movie)}
            />
          )}

          {/* Main Consumer Content Section with Sticky Header Scroll Margin */}
          <main
        id="main-content-section"
        ref={catalogSectionRef}
        className="flex-1 w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 scroll-mt-36 pt-8 pb-14 space-y-8"
      >
        {/* Consumer Section Header */}
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div className="space-y-1">
            <h2 className="text-xl sm:text-2xl font-extrabold text-white tracking-tight">
              {sectionHeader.title}
            </h2>
            <p className="text-xs sm:text-sm text-slate-400">
              {sectionHeader.subtitle}
            </p>
          </div>

          <div className="flex items-center gap-3">
            {normalizedSearch && (
              <button
                type="button"
                onClick={handleSearchClear}
                className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-full bg-rose-500/15 hover:bg-rose-500/25 border border-rose-500/30 text-rose-300 text-xs font-semibold transition-colors cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
                <span>Reset Search</span>
              </button>
            )}

            {!normalizedSearch && activeCategory === 'Movies' && (
              <button
                type="button"
                onClick={() => handleCategoryChange('IMAX & 4DX')}
                className="inline-flex items-center gap-1 text-xs sm:text-sm font-semibold text-rose-400 hover:text-rose-300 transition-colors cursor-pointer"
              >
                <span>Explore IMAX &amp; 4DX</span>
                <ChevronRight className="w-4 h-4" />
              </button>
            )}
          </div>
        </div>

        {/* =============================================================== */}
        {/* VIEW 1: FILTER BAR & MOVIE GRID (MOVIES / IMAX & 4DX / SEARCH) */}
        {/* =============================================================== */}
        {(normalizedSearch ||
          activeCategory === 'Movies' ||
          activeCategory === 'IMAX & 4DX') && (
          <div className="space-y-6">
            <FilterBar
              languageOptions={filterLanguages}
              formatOptions={filterFormats}
              genreOptions={filterGenres}
              selectedLanguage={selectedLanguage}
              onLanguageChange={setSelectedLanguage}
              selectedFormat={selectedFormat}
              onFormatChange={handleFormatChange}
              selectedGenre={selectedGenre}
              onGenreChange={setSelectedGenre}
              sortBy={sortBy}
              onSortChange={setSortBy}
              searchQuery={searchQuery}
              onClearSearch={handleSearchClear}
              activeCategory={activeCategory}
              onResetCategory={() => handleCategoryChange('Movies')}
              totalCount={nowShowingMovies.length}
              filteredCount={filteredAndSortedMovies.length}
              selectedCity={selectedCity}
              onResetFilters={handleResetFilters}
            />

            <MovieGrid
              movies={filteredAndSortedMovies}
              selectedCity={selectedCity}
              onWatchTrailer={(movie) => setTrailerMovie(movie)}
              onSelectMovieForBooking={handleBookTickets}
              onResetFilters={handleResetFilters}
            />
          </div>
        )}

        {/* =============================================================== */}
        {/* VIEW 2: CINEMAS IN {selectedCity}                               */}
        {/* =============================================================== */}
        {!normalizedSearch && activeCategory === 'Cinemas' && (
          <div className="space-y-6">
            {userLocation && (
              <div className="flex flex-wrap items-center justify-between gap-3 p-4 rounded-2xl bg-[#0F1420] border border-rose-500/20">
                <div className="flex items-center gap-2">
                  <div className="w-2.5 h-2.5 rounded-full bg-emerald-400 animate-pulse" />
                  <span className="text-xs font-semibold text-slate-300">
                    GPS Active ({userLocation.latitude.toFixed(4)}, {userLocation.longitude.toFixed(4)})
                  </span>
                  <button
                    type="button"
                    onClick={handleClearLocation}
                    className="text-xs text-rose-400 hover:text-rose-300 underline font-medium ml-2 cursor-pointer"
                  >
                    Clear GPS
                  </button>
                </div>
                <div className="flex items-center gap-1.5">
                  <span className="text-xs text-slate-400 mr-1">Radius:</span>
                  {['All', '5 km', '10 km', '25 km'].map((r) => (
                    <button
                      key={r}
                      type="button"
                      onClick={() => setNearbyRadius(r)}
                      className={`px-3 py-1 rounded-lg text-xs font-semibold transition-colors cursor-pointer ${
                        nearbyRadius === r
                          ? 'bg-rose-500 text-white shadow-sm'
                          : 'bg-[#161D2F] text-slate-300 hover:bg-white/10'
                      }`}
                    >
                      {r}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {cityCinemas.length === 0 ? (
              <div className="rounded-3xl bg-[#0F1420] border border-white/10 p-10 text-center space-y-4">
                <Building2 className="w-12 h-12 text-slate-500 mx-auto" />
                <div className="space-y-1">
                  <h3 className="text-lg font-bold text-white">No Cinemas Found</h3>
                  <p className="text-xs sm:text-sm text-slate-400">
                    {userLocation
                      ? `No cinemas found within ${nearbyRadius}. Try expanding the search radius.`
                      : `No cinemas registered in ${selectedCity} yet.`}
                  </p>
                </div>
                {userLocation && nearbyRadius !== 'All' && (
                  <button
                    type="button"
                    onClick={() => setNearbyRadius('All')}
                    className="px-5 py-2.5 rounded-xl bg-rose-500 hover:bg-rose-600 text-white text-xs font-bold transition-colors cursor-pointer"
                  >
                    Expand to All Cinemas
                  </button>
                )}
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
                {cityCinemas.map((cinema) => (
                  <article
                    key={cinema.id}
                    className="p-5 sm:p-6 rounded-2xl bg-[#0F1420] border border-white/10 hover:border-rose-500/40 transition-all flex flex-col justify-between gap-4"
                  >
                    <div className="space-y-3">
                      <div className="flex items-center justify-between gap-2">
                        <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-rose-500/10 border border-rose-500/20 text-rose-400 text-[11px] font-bold uppercase tracking-wider">
                          <Building2 className="w-3.5 h-3.5" />
                          {cinema.chain || 'CINESWIFT'}
                        </span>
                        <div className="flex flex-wrap justify-end items-center gap-1.5">
                          {cinema.distanceKm !== undefined && cinema.distanceKm !== null && (
                            <span className="px-2 py-0.5 rounded-md bg-rose-500/20 border border-rose-500/40 text-rose-300 text-[10px] font-bold">
                              📍 {cinema.distanceKm.toFixed(1)} km away
                            </span>
                          )}
                          {(cinema.amenities || []).map((amenity) => (
                            <span
                              key={amenity}
                              className="px-2 py-0.5 rounded-md bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-[10px] font-semibold"
                            >
                              {amenity}
                            </span>
                          ))}
                        </div>
                      </div>

                      <div>
                        <h3 className="text-base sm:text-lg font-bold text-white">
                          {cinema.name}
                        </h3>
                        <p className="text-xs text-slate-400 flex items-center gap-1.5 mt-1">
                          <MapPin className="w-3.5 h-3.5 text-rose-400 shrink-0" />
                          <span>{cinema.address}</span>
                        </p>
                      </div>

                      <div className="flex flex-wrap gap-1.5">
                        {(cinema.formats || ['2D', '3D']).map((format) => (
                          <span
                            key={format}
                            className="px-2.5 py-1 rounded-lg bg-[#161D2F] border border-white/10 text-[11px] font-semibold text-slate-200"
                          >
                            {format}
                          </span>
                        ))}
                      </div>
                    </div>

                    <div className="flex items-center justify-between pt-3.5 border-t border-white/5">
                      <span className="text-xs text-slate-400">
                        {nowShowingMovies.length} movies playing today
                      </span>
                      <button
                        type="button"
                        onClick={() => handleOpenCinemaShowtimes(cinema)}
                        className="px-4 py-2 rounded-xl bg-rose-500/15 hover:bg-rose-500 text-rose-300 hover:text-white border border-rose-500/30 text-xs font-bold transition-all cursor-pointer"
                      >
                        View Showtimes
                      </button>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </div>
        )}

        {/* =============================================================== */}
        {/* VIEW 3: TRAILERS GALLERY                                        */}
        {/* =============================================================== */}
        {!normalizedSearch && activeCategory === 'Trailers' && (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
            {allMovies.slice(0, 6).map((movie) => (
              <article
                key={movie.id}
                onClick={() => setTrailerMovie(movie)}
                role="button"
                tabIndex={0}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    setTrailerMovie(movie);
                  }
                }}
                aria-label={`Play trailer for ${movie.title}`}
                className="group rounded-2xl bg-[#0F1420] border border-white/10 hover:border-rose-500/40 overflow-hidden transition-all cursor-pointer flex flex-col"
              >
                <div className="relative aspect-video overflow-hidden bg-[#161D2F]">
                  <img
                    src={movie.heroImage || movie.posterImage}
                    alt={`${movie.title} trailer thumbnail`}
                    className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                  />
                  <div className="absolute inset-0 bg-gradient-to-t from-[#0F1420] via-black/30 to-black/20" />

                  {/* Language & Format Pill */}
                  <span className="absolute top-3 left-3 px-2.5 py-1 rounded-lg bg-black/70 backdrop-blur-md border border-white/15 text-[11px] font-semibold text-white">
                    {movie.formats[0]} • {movie.languages.slice(0, 2).join(' • ')}
                  </span>

                  {/* Runtime Badge */}
                  <span className="absolute bottom-3 right-3 px-2 py-0.5 rounded-md bg-black/75 backdrop-blur-md border border-white/15 text-[11px] font-semibold text-slate-200 inline-flex items-center gap-1">
                    <Clock className="w-3 h-3 text-rose-400" />
                    {movie.duration}
                  </span>

                  {/* Centered Play Overlay */}
                  <div className="absolute inset-0 flex items-center justify-center">
                    <div className="w-14 h-14 rounded-full bg-rose-500/90 group-hover:bg-rose-500 text-white flex items-center justify-center shadow-xl shadow-rose-500/40 group-hover:scale-110 transition-all duration-300">
                      <Play className="w-6 h-6 fill-white ml-0.5" />
                    </div>
                  </div>
                </div>

                <div className="p-4 flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <h3 className="text-sm sm:text-base font-bold text-white group-hover:text-rose-400 transition-colors truncate">
                      {movie.title}
                    </h3>
                    <p className="text-xs text-slate-400 truncate mt-0.5">
                      {movie.genres.join(' • ')} • {movie.certification}
                    </p>
                  </div>
                  <span className="shrink-0 text-xs font-semibold text-rose-400">
                    Watch 4K
                  </span>
                </div>
              </article>
            ))}
          </div>
        )}

        {/* =============================================================== */}
        {/* VIEW 4: UPCOMING RELEASES                                       */}
        {/* =============================================================== */}
        {!normalizedSearch && activeCategory === 'Upcoming Releases' && (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
            {upcomingMovies.map((movie) => {
              const isInterested = interestedMovies.includes(movie.id);
              return (
                <article
                  key={movie.id}
                  className="group rounded-2xl bg-[#0F1420] border border-white/10 hover:border-rose-500/40 overflow-hidden transition-all flex flex-col"
                >
                  <div className="relative aspect-[2/3] overflow-hidden bg-[#161D2F]">
                    <img
                      src={movie.posterImage}
                      alt={movie.title}
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                    />
                    <div className="absolute inset-0 bg-gradient-to-t from-[#0F1420] via-transparent to-black/30 opacity-90" />

                    {/* Release Date Badge */}
                    <span className="absolute top-3 left-3 inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-rose-500 text-white text-[11px] font-bold shadow-lg shadow-rose-500/30">
                      <Calendar className="w-3 h-3" />
                      {movie.releaseDate}
                    </span>

                    {/* Interested Count Strip */}
                    <div className="absolute bottom-3 left-3 right-3 flex items-center justify-between text-xs font-bold text-white">
                      <span className="inline-flex items-center gap-1.5 text-emerald-400">
                        <ThumbsUp className="w-3.5 h-3.5 fill-emerald-400/20" />
                        {formatInterestedCount(movie.interestedBase, isInterested)}
                      </span>
                      <span className="px-1.5 py-0.5 rounded bg-black/70 border border-white/15 text-[10px]">
                        {movie.certification}
                      </span>
                    </div>
                  </div>

                  <div className="p-4 flex-1 flex flex-col justify-between gap-3">
                    <div className="space-y-1">
                      <h3 className="text-base font-bold text-white group-hover:text-rose-400 transition-colors line-clamp-1">
                        {movie.title}
                      </h3>
                      <p className="text-xs text-slate-400 line-clamp-1">
                        {movie.genres.join(' / ')}
                      </p>
                      <p className="text-[11px] text-slate-500 font-medium line-clamp-1">
                        {movie.languages.join(' • ')}
                      </p>
                    </div>

                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() =>
                          handleToggleInterested(movie.id, movie.title)
                        }
                        aria-pressed={isInterested}
                        className={`flex-1 py-2.5 px-3 rounded-xl text-xs font-bold transition-all flex items-center justify-center gap-1.5 cursor-pointer ${
                          isInterested
                            ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40'
                            : 'bg-rose-500/15 hover:bg-rose-500 text-rose-300 hover:text-white border border-rose-500/30'
                        }`}
                      >
                        {isInterested ? (
                          <>
                            <Check className="w-3.5 h-3.5" />
                            <span>Notified ✓</span>
                          </>
                        ) : (
                          <>
                            <Bell className="w-3.5 h-3.5" />
                            <span>Notify Me</span>
                          </>
                        )}
                      </button>

                      <button
                        type="button"
                        onClick={() => setTrailerMovie(movie)}
                        aria-label={`Watch ${movie.title} trailer`}
                        className="p-2.5 rounded-xl bg-white/5 hover:bg-white/15 text-slate-300 hover:text-white border border-white/10 transition-colors cursor-pointer"
                      >
                        <Play className="w-3.5 h-3.5 fill-current" />
                      </button>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )}

        {/* =============================================================== */}
        {/* VIEW 5: MY TICKETS (AUTHENTICATED USER ONLY)                    */}
        {/* =============================================================== */}
        {!normalizedSearch &&
          activeCategory === 'My Tickets' &&
          currentUser && (() => {
            const currentEmail = currentUser.email?.trim().toLowerCase();
            const userBookings = bookings.filter(
              (b) =>
                !b.userEmail ||
                !currentEmail ||
                b.userEmail.trim().toLowerCase() === currentEmail
            );

            if (userBookings.length === 0) {
              return (
                <div className="rounded-3xl bg-[#0F1420] border border-white/10 p-10 text-center space-y-4">
                  <div className="w-14 h-14 rounded-2xl bg-rose-500/15 border border-rose-500/30 text-rose-400 flex items-center justify-center mx-auto">
                    <Ticket className="w-7 h-7 -rotate-12" />
                  </div>
                  <div className="space-y-1.5 max-w-md mx-auto">
                    <h3 className="text-lg font-bold text-white">
                      No Upcoming Bookings Yet
                    </h3>
                    <p className="text-xs sm:text-sm text-slate-400">
                      Your confirmed IMAX, 4DX, and multiplex M-Tickets in{' '}
                      {selectedCity} will appear right here.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleCategoryChange('Movies')}
                    className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-gradient-to-r from-rose-500 to-indigo-600 text-white text-xs sm:text-sm font-bold shadow-lg shadow-rose-500/25 hover:opacity-95 transition-opacity cursor-pointer"
                  >
                    <span>Browse Movies</span>
                  </button>
                </div>
              );
            }

            return (
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
                {userBookings.map((booking) => {
                  const isCancelled = booking.status === 'CANCELLED';
                  return (
                    <article
                      key={booking.id}
                      data-booking-id={booking.id}
                      className={`rounded-3xl border p-5 sm:p-6 flex flex-col justify-between gap-4 transition-all ${
                        isCancelled
                          ? 'bg-[#0F1420]/60 border-white/5 opacity-80'
                          : 'bg-[#0F1420] border-white/15 hover:border-rose-500/40 shadow-xl'
                      }`}
                    >
                      <div className="flex gap-4">
                        <img
                          src={booking.posterImage}
                          alt={booking.movieTitle}
                          className="w-20 h-28 rounded-2xl object-cover border border-white/10 shrink-0 bg-[#161D2F]"
                        />

                        <div className="flex-1 min-w-0 space-y-1.5">
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <div className="flex items-center gap-1.5">
                              <span
                                className={`px-2.5 py-0.5 rounded-full text-[10px] font-extrabold uppercase tracking-wider ${
                                  isCancelled
                                    ? 'bg-rose-500/15 text-rose-300 border border-rose-500/30'
                                    : 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                                }`}
                              >
                                {booking.status}
                              </span>
                              {isCancelled && (
                                <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-indigo-500/15 text-indigo-300 border border-indigo-500/30">
                                  Refund Status: {booking.refundStatus || 'COMPLETED'}
                                </span>
                              )}
                            </div>
                            <span className="text-[11px] font-mono font-bold text-slate-400">
                              {booking.bookingReference || booking.id}
                            </span>
                          </div>

                          <h3 className="text-base sm:text-lg font-extrabold text-white truncate">
                            {booking.movieTitle}
                          </h3>
                          <p className="text-xs font-semibold text-rose-400">
                            {booking.language} • {booking.format}
                          </p>
                          <p className="text-xs text-slate-300 flex items-center gap-1.5 truncate">
                            <MapPin className="w-3.5 h-3.5 text-rose-400 shrink-0" />
                            <span className="truncate">{booking.cinemaName}</span>
                          </p>
                          <p className="text-[11px] text-slate-400">
                            {booking.dateLabel} • {booking.showtimeTime} •{' '}
                            <span className="text-white font-bold">
                              Seats: {booking.seatIds?.join(', ')}
                            </span>
                          </p>

                          {isCancelled && booking.cancellationReason && (
                            <div className="text-[11px] text-rose-300/90 bg-rose-500/10 px-2.5 py-1 rounded-lg border border-rose-500/20">
                              <span className="font-semibold text-rose-400">Reason:</span>{' '}
                              {booking.cancellationReason}
                            </div>
                          )}
                        </div>
                      </div>

                      <div className="pt-3.5 border-t border-white/10 flex flex-wrap items-center justify-between gap-3">
                        <div>
                          <div className="text-[10px] uppercase tracking-wider text-slate-400 font-bold">
                            {isCancelled ? 'Refunded Amount' : 'Total Paid'}
                          </div>
                          <div className="text-sm sm:text-base font-extrabold text-white">
                            ₹{booking.totalPaid}
                          </div>
                        </div>

                        <div className="flex flex-wrap items-center gap-2">
                          <button
                            type="button"
                            onClick={() => setActiveTicketBooking(booking)}
                            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-indigo-500/15 hover:bg-indigo-500 border border-indigo-500/35 text-indigo-200 hover:text-white text-xs font-bold transition-all cursor-pointer"
                          >
                            <QrCode className="w-3.5 h-3.5" />
                            <span>View QR Ticket</span>
                          </button>

                          {!isCancelled && (
                            <button
                              type="button"
                              onClick={() => setCancellationTargetBooking(booking)}
                              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-rose-500/10 hover:bg-rose-500 border border-rose-500/30 text-rose-300 hover:text-white text-xs font-bold transition-all cursor-pointer"
                            >
                              <XCircle className="w-3.5 h-3.5" />
                              <span>Cancel Booking</span>
                            </button>
                          )}
                        </div>
                      </div>
                    </article>
                  );
                })}
              </div>
            );
          })()}
      </main>
        </>
      )}

      {/* Consumer Footer */}
      <footer className="border-t border-white/10 bg-[#07090E] py-8 mt-auto">
        <div className="w-full max-w-[1440px] mx-auto px-4 sm:px-8 lg:px-12 flex flex-col sm:flex-row items-center justify-between gap-4 text-xs text-slate-400">
          <div className="flex items-center gap-2">
            <Ticket className="w-4 h-4 text-rose-500 -rotate-12" />
            <span className="font-bold text-slate-200">CineSwift</span>
            <span>• Movies, IMAX &amp; 4DX Ticketing</span>
          </div>
          <div>
            Showing experiences across {selectedCity} • Instant M-Ticket Entry
          </div>
        </div>
      </footer>

      {/* Shared 4K-Loader Official Trailer Modal */}
      <TrailerModal
        movie={trailerMovie}
        selectedCity={selectedCity}
        onClose={() => setTrailerMovie(null)}
        onBookTickets={handleBookTickets}
      />

      {/* In-Place 4-Field Authentication Modal */}
      <AuthModal
        isOpen={isAuthOpen}
        initialTab={authInitialTab}
        onClose={handleCloseAuth}
        onLoginSuccess={handleLoginSuccess}
      />

      {/* Step 5 Interactive Auditorium Seat Layout & Redis Lock Engine */}
      {seatLayoutContext && (
        <SeatLayoutModal
          context={seatLayoutContext}
          selectedCity={selectedCity}
          bookedSeatsMap={bookedSeatsMap}
          isPaused={isAuthOpen}
          onBackToShowtimes={() => setSeatLayoutContext(null)}
          onRequireAuth={() => {
            setAuthInitialTab('signin');
            setIsAuthOpen(true);
            showToast('Please sign in to hold seats and continue checkout', 'info');
          }}
          onShowToast={showToast}
          onProceedToCheckout={handleProceedToCheckout}
        />
      )}

      {/* Step 6 Checkout & Payment Gateway */}
      {isCheckoutOpen && checkoutDraft && (
        <CheckoutModal
          draft={checkoutDraft}
          currentUser={currentUser}
          onBackToSeatMap={() => {
            setIsCheckoutOpen(false);
            setSeatLayoutContext({
              movie:
                allMovies.find((m) => m.id === checkoutDraft.movieId) || {
                  id: checkoutDraft.movieId,
                  title: checkoutDraft.movieTitle,
                  certification: checkoutDraft.certification,
                  posterImage: checkoutDraft.posterImage,
                },
              cinema: {
                id: checkoutDraft.cinemaId,
                name: checkoutDraft.cinemaName,
                address: checkoutDraft.cinemaAddress,
              },
              date: {
                isoDate: checkoutDraft.dateIso,
                label: checkoutDraft.dateLabel,
                dayName: checkoutDraft.dateLabel?.split(' ')[0] || 'TODAY',
                dateNum: checkoutDraft.dateLabel?.split(' ')[1] || '',
                monthName: checkoutDraft.dateLabel?.split(' ')[2] || '',
              },
              showtime: {
                showId: checkoutDraft.showId,
                time: checkoutDraft.showtimeTime,
                format: checkoutDraft.showtimeFormat,
              },
              language: checkoutDraft.language,
              format: checkoutDraft.format,
              seatCount: checkoutDraft.seatCount || 2,
            });
          }}
          onConfirmPaymentComplete={handleConfirmPaymentComplete}
          onShowToast={showToast}
          onReleaseHold={handleReleaseHold}
          onLockExpired={handleLockExpired}
        />
      )}

      {/* Step 6 Instant QR E-Ticket Receipt Modal */}
      {activeTicketBooking && (
        <TicketModal
          booking={activeTicketBooking}
          onClose={() => setActiveTicketBooking(null)}
          onCancelBooking={(b) => setCancellationTargetBooking(b)}
          onShowToast={showToast}
          onViewAllTickets={() => {
            setActiveTicketBooking(null);
            setShowtimeContext(null);
            setSelectedMovieForDetails(null);
            setSearchQuery('');
            setActiveCategory('My Tickets');
            window.scrollTo({ top: 0, behavior: 'smooth' });
          }}
          onBackToHome={() => {
            setActiveTicketBooking(null);
            handleLogoClick();
          }}
        />
      )}

      {/* Customer Profile Modal */}
      <CustomerProfileModal
        isOpen={isProfileOpen}
        onClose={() => setIsProfileOpen(false)}
        currentUser={currentUser}
        onUpdatePhone={handleUpdatePhone}
        onChangePassword={handleChangePassword}
        onDeactivateAccount={handleDeactivateAccount}
      />

      {/* Authoritative Cancel Booking & Refund Request Modal */}
      <CancelBookingModal
        isOpen={Boolean(cancellationTargetBooking)}
        onClose={() => setCancellationTargetBooking(null)}
        booking={cancellationTargetBooking}
        onConfirmCancel={handleConfirmCancelBooking}
      />

      {/* Consumer Notification Toast */}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}
