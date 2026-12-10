/**
 * CineSwift Centralized API Adapter Layer
 * Fully aligned with authoritative Spring Boot Backend API Specifications (139 domain routes)
 */

export const API_BASE = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';

// Event listeners for 401 unauthorized
const unauthorizedListeners = new Set();
export function onUnauthorized(callback) {
  unauthorizedListeners.add(callback);
  return () => unauthorizedListeners.delete(callback);
}

function notifyUnauthorized() {
  unauthorizedListeners.forEach((cb) => {
    try {
      cb();
    } catch {
      // Ignore listener error
    }
  });
}

// Token & User session helpers (cineswift_token & cineswift_user)
export function getToken() {
  try {
    return localStorage.getItem('cineswift_token');
  } catch {
    return null;
  }
}

export function setToken(token) {
  try {
    if (token) {
      localStorage.setItem('cineswift_token', token);
    } else {
      localStorage.removeItem('cineswift_token');
    }
  } catch {
    // Ignore storage errors
  }
}

export function clearToken() {
  try {
    localStorage.removeItem('cineswift_token');
  } catch {
    // Ignore storage errors
  }
}

export function getUser() {
  try {
    const raw = localStorage.getItem('cineswift_user');
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setUser(user) {
  try {
    if (user) {
      localStorage.setItem('cineswift_user', JSON.stringify(user));
    } else {
      localStorage.removeItem('cineswift_user');
    }
  } catch {
    // Ignore storage errors
  }
}

export function clearUser() {
  try {
    localStorage.removeItem('cineswift_user');
  } catch {
    // Ignore storage errors
  }
}

export function clearAuth() {
  clearToken();
  clearUser();
}

/**
 * Universal Request Interceptor & Fetch Wrapper
 */
export async function request(endpoint, options = {}) {
  const url = endpoint.startsWith('http') ? endpoint : `${API_BASE}${endpoint}`;
  const token = getToken();

  const headers = {
    Accept: options.responseType === 'blob' ? 'application/pdf, */*' : 'application/json',
    ...(options.headers || {}),
  };

  if (token && !headers.Authorization) {
    headers.Authorization = `Bearer ${token}`;
  }

  const isFormData = typeof FormData !== 'undefined' && options.body instanceof FormData;
  if (
    !isFormData &&
    options.body &&
    typeof options.body === 'object' &&
    !(options.body instanceof Blob)
  ) {
    headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(options.body);
  }

  const config = {
    ...options,
    headers,
  };

  let res;
  try {
    res = await fetch(url, config);
  } catch (netErr) {
    const error = new Error('Network connection error. Backend service is not reachable.');
    error.code = 'NETWORK_ERROR';
    error.status = 0;
    error.details = [netErr.message];
    throw error;
  }

  // Handle HTTP 401 Unauthorized
  if (res.status === 401) {
    const isPublicAuthRoute =
      endpoint.includes('/api/auth/login') ||
      endpoint.includes('/api/users/register/customer');
    if (!isPublicAuthRoute) {
      clearAuth();
      notifyUnauthorized();
    }
  }

  if (!res.ok) {
    let errBody = null;
    try {
      errBody = await res.json();
    } catch {
      // Non-JSON response body
    }

    const message =
      (errBody && (errBody.details?.join(', ') || errBody.message)) ||
      `HTTP ${res.status}: ${res.statusText || 'Request failed'}`;

    const error = new Error(message);
    error.status = res.status;
    error.code = errBody?.code || (res.status === 401 ? 'AUTH_UNAUTHORIZED' : 'API_ERROR');
    error.details = errBody?.details || [];
    error.timestamp = errBody?.timestamp;
    throw error;
  }

  if (options.responseType === 'blob') {
    return await res.blob();
  }

  if (res.status === 204 || res.headers.get('content-length') === '0') {
    return null;
  }

  const text = await res.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

/**
 * 1. Authentication Endpoints (AuthController)
 */
export const authApi = {
  login: async ({ email, password }) => {
    return await request('/api/auth/login', {
      method: 'POST',
      body: { email, password },
    });
  },
  changePassword: async ({ currentPassword, newPassword }) => {
    return await request('/api/auth/password', {
      method: 'PUT',
      body: { currentPassword, newPassword },
    });
  },
  getAuthMe: async () => {
    return await request('/api/auth/me', { method: 'GET' });
  },
};

/**
 * 2. User Profile Endpoints (UserController)
 */
export const userApi = {
  registerCustomer: async ({ fullName, dob, email, password, phoneNumber }) => {
    return await request('/api/users/register/customer', {
      method: 'POST',
      body: {
        fullName,
        dob,
        email,
        password,
        phoneNumber: phoneNumber || null,
      },
    });
  },
  getUserMe: async () => {
    return await request('/api/users/me', { method: 'GET' });
  },
  updatePhoneNumber: async (phoneNumber) => {
    return await request('/api/users/me/phone-number', {
      method: 'PATCH',
      body: { phoneNumber },
    });
  },
  deactivateMyAccount: async () => {
    return await request('/api/users/me', { method: 'DELETE' });
  },
};

/**
 * 3. Movie Catalogue & Metadata Endpoints (MovieController, Metadata Controllers)
 */
export const catalogueApi = {
  getMovies: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.status) q.append('status', params.status);
    else q.append('status', 'ACTIVE');
    if (params.genreId) q.append('genreId', params.genreId);
    if (params.languageId) q.append('languageId', params.languageId);
    if (params.page !== undefined) q.append('page', params.page);
    else q.append('page', '0');
    if (params.size !== undefined) q.append('size', params.size);
    else q.append('size', '50');
    return await request(`/api/movies?${q.toString()}`, { method: 'GET' });
  },
  getMovieById: async (movieId) => {
    return await request(`/api/movies/${movieId}`, { method: 'GET' });
  },
  getGenres: async () => {
    return await request('/api/genres', { method: 'GET' });
  },
  getLanguages: async () => {
    return await request('/api/languages', { method: 'GET' });
  },
  getCertificates: async () => {
    return await request('/api/certificates', { method: 'GET' });
  },
  getProjections: async () => {
    return await request('/api/projections', { method: 'GET' });
  },
  getMovieReleases: async (movieId) => {
    return await request(`/api/movies/${movieId}/releases`, { method: 'GET' });
  },
  getMovieProjections: async (movieId) => {
    return await request(`/api/movies/${movieId}/projections`, { method: 'GET' });
  },
};

/**
 * 4. Theatres Endpoints (TheatreController)
 */
export const theatreApi = {
  getTheatres: async () => {
    return await request('/api/theatres', { method: 'GET' });
  },
  getTheatreById: async (theatreId) => {
    return await request(`/api/theatres/${theatreId}`, { method: 'GET' });
  },
  getAuditoriumsByTheatre: async (theatreId) => {
    return await request(`/api/theatres/${theatreId}/auditoriums`, { method: 'GET' });
  },
  getSchedulesByTheatre: async (theatreId) => {
    return await request(`/api/schedules/theatre/${theatreId}`, { method: 'GET' });
  },
};

/**
 * 4b. Schedules Endpoints (ScheduleController)
 */
export const scheduleApi = {
  getSchedulesByTheatre: async (theatreId) => {
    return await request(`/api/schedules/theatre/${theatreId}`, { method: 'GET' });
  },
  getScheduleById: async (scheduleId) => {
    return await request(`/api/schedules/${scheduleId}`, { method: 'GET' });
  },
};

/**
 * 5. Shows & Live Inventory Endpoints (ShowController, ShowInventoryController)
 */
export const showApi = {
  getShows: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.movieId) q.append('movieId', params.movieId);
    if (params.date) q.append('date', params.date);
    if (params.scheduleId) q.append('scheduleId', params.scheduleId);
    const qs = q.toString();
    return await request(`/api/shows${qs ? `?${qs}` : ''}`, { method: 'GET' });
  },
  getShowById: async (showId) => {
    return await request(`/api/shows/${showId}`, { method: 'GET' });
  },
  getShowPricing: async (showId) => {
    return await request(`/api/shows/${showId}/pricing`, { method: 'GET' });
  },
  getShowInventory: async (showId) => {
    return await request(`/api/shows/${showId}/inventory`, { method: 'GET' });
  },
};

/**
 * 6. Holds & Bookings Endpoints (HoldController, BookingController)
 */
export const bookingApi = {
  createHold: async (showId, seatIds) => {
    return await request(`/api/shows/${showId}/holds`, {
      method: 'POST',
      body: { seatIds },
    });
  },
  getHold: async (showId, holdId) => {
    return await request(`/api/shows/${showId}/holds/${holdId}`, { method: 'GET' });
  },
  releaseHold: async (showId, holdId) => {
    return await request(`/api/shows/${showId}/holds/${holdId}`, { method: 'DELETE' });
  },
  createBooking: async (showId, holdId, idempotencyKey) => {
    const key =
      idempotencyKey ||
      (typeof crypto !== 'undefined' && crypto.randomUUID
        ? crypto.randomUUID()
        : `bkg-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`);
    return await request(`/api/shows/${showId}/bookings`, {
      method: 'POST',
      headers: {
        'Idempotency-Key': key,
      },
      body: { holdId },
    });
  },
  getMyBookings: async () => {
    return await request('/api/bookings/my', { method: 'GET' });
  },
  getBookingById: async (bookingId) => {
    return await request(`/api/bookings/${bookingId}`, { method: 'GET' });
  },
  cancelBooking: async (bookingId, cancellationReason) => {
    return await request(`/api/bookings/${bookingId}/cancel`, {
      method: 'PUT',
      body: { cancellationReason },
    });
  },
};

/**
 * 7. Payments Endpoints (PaymentController)
 */
export const paymentApi = {
  initiatePayment: async ({ bookingId, idempotencyKey }) => {
    const headers = {};
    if (idempotencyKey) {
      headers['Idempotency-Key'] = idempotencyKey;
    }
    return await request('/api/payments', {
      method: 'POST',
      headers,
      body: { bookingId, idempotencyKey },
    });
  },
  getPayment: async (paymentId) => {
    return await request(`/api/payments/${paymentId}`, { method: 'GET' });
  },
  getPaymentsForBooking: async (bookingId) => {
    return await request(`/api/payments/booking/${bookingId}`, { method: 'GET' });
  },
  simulatePayment: async (paymentId, { outcome, reason }) => {
    return await request(`/api/payments/${paymentId}/simulate`, {
      method: 'POST',
      body: { outcome, reason: reason || null },
    });
  },
};

/**
 * 8. Tickets Endpoints (TicketController)
 */
export const ticketApi = {
  getTicketForBooking: async (bookingId) => {
    return await request(`/api/tickets/booking/${bookingId}`, { method: 'GET' });
  },
  downloadTicketPdf: async (bookingId) => {
    return await request(`/api/tickets/booking/${bookingId}/download`, {
      method: 'GET',
      headers: { Accept: 'application/pdf' },
      responseType: 'blob',
    });
  },
  verifyTicket: async (ticketNumber) => {
    return await request(`/api/tickets/${ticketNumber}/verify`, { method: 'GET' });
  },
};

/**
 * Data Normalizer: Maps MovieResponse + Releases + Projections to React Movie Model
 */
export function normalizeMovie(m, releases = [], projections = []) {
  if (!m) return null;
  const activeReleases = (Array.isArray(releases) ? releases : []).filter(
    (r) => (r.releaseStatus || r.status || 'ACTIVE') === 'ACTIVE'
  );
  const activeProjections = (Array.isArray(projections) ? projections : []).filter(
    (p) => (p.projectionStatus || p.status || 'ACTIVE') === 'ACTIVE'
  );

  const primaryRelease = activeReleases.length > 0 ? activeReleases[0] : null;

  const movieLanguages = Array.from(
    new Set(
      activeReleases
        .map((r) => r.language?.languageName || r.languageName)
        .filter(Boolean)
    )
  );

  const movieFormats = Array.from(
    new Set(
      activeProjections
        .map((p) => p.projectionName || p.formatName || p.name || (typeof p === 'string' ? p : null))
        .filter(Boolean)
    )
  );

  const genresList =
    Array.isArray(m.genres) && m.genres.length > 0
      ? m.genres
          .map((g) => (typeof g === 'string' ? g : g.genreName || g.name || ''))
          .filter(Boolean)
      : [];

  const cert =
    primaryRelease?.certificate?.certificateDescription ||
    primaryRelease?.certificate?.certificateSymbol ||
    primaryRelease?.certificateSymbol ||
    m.certification ||
    'UA';

  const durationMins = primaryRelease?.movieDuration || m.durationMinutes || 120;
  const durH = Math.floor(durationMins / 60);
  const durM = durationMins % 60;
  const durationText = durH > 0 ? `${durH}h ${durM}m` : `${durM}m`;

  const posters = Array.isArray(m.posterUrls) && m.posterUrls.length > 0
    ? m.posterUrls
    : [m.heroImage, m.posterImage].filter(Boolean);
  const trailers = Array.isArray(m.trailerUrls) && m.trailerUrls.length > 0
    ? m.trailerUrls
    : [m.trailerFallbackUrl].filter(Boolean);

  let trailerId = m.trailerId || 'Frp0zC4643U';
  if (trailers[0]) {
    const match = trailers[0].match(/(?:v=|\/embed\/|youtu\.be\/|\/v\/)([^&?]+)/);
    if (match) trailerId = match[1];
  }

  const movieTitle = m.movieTitle || m.title || 'Untitled Movie';
  const desc = m.movieDescription || m.synopsis || '';

  return {
    id: String(m.movieId || m.id),
    movieId: m.movieId || (m.id ? Number(m.id) : undefined),
    title: movieTitle,
    year: m.createdAt ? new Date(m.createdAt).getFullYear().toString() : (m.year || '2026'),
    releaseDate: primaryRelease?.releaseDate || m.releaseDate || 'Now Showing',
    certification: cert,
    ageAdvisory: `Certified ${cert}. Parental guidance advised.`,
    duration: durationText,
    durationMinutes: durationMins,
    genres: genresList,
    languages: movieLanguages,
    formats: movieFormats,
    heroImage:
      posters[1] ||
      posters[0] ||
      'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=1600&auto=format&fit=crop&q=80',
    posterImage:
      posters[0] ||
      'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=500&auto=format&fit=crop&q=80',
    trailerId,
    trailerFallbackUrl: trailers[0] || 'https://www.youtube.com/watch?v=Frp0zC4643U',
    tagline: desc.slice(0, 100) || movieTitle,
    synopsis:
      desc ||
      'Experience this cinematic spectacle in ultra-vivid projection and spatial audio.',
  };
}

/**
 * Computes exact Haversine distance in kilometers between two GPS coordinates
 */
export function computeHaversineDistanceKm(lat1, lon1, lat2, lon2) {
  if (lat1 == null || lon1 == null || lat2 == null || lon2 == null) return null;
  const numLat1 = Number(lat1);
  const numLon1 = Number(lon1);
  const numLat2 = Number(lat2);
  const numLon2 = Number(lon2);
  if (isNaN(numLat1) || isNaN(numLon1) || isNaN(numLat2) || isNaN(numLon2)) return null;

  const R = 6371; // Earth's mean radius in km
  const dLat = ((numLat2 - numLat1) * Math.PI) / 180;
  const dLon = ((numLon2 - numLon1) * Math.PI) / 180;
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos((numLat1 * Math.PI) / 180) *
      Math.cos((numLat2 * Math.PI) / 180) *
      Math.sin(dLon / 2) *
      Math.sin(dLon / 2);
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  const d = R * c;
  return Math.round(d * 10) / 10; // Rounded to 1 decimal place e.g. 2.4
}

/**
 * Data Normalizer: Maps TheatrePublicResponse to React Cinema Model
 */
export function normalizeTheatre(t, userCoords = null) {
  if (!t) return null;
  const name = t.theatreName || 'CineSwift Multiplex';
  const chain = name.split(' ')[0] || 'Multiplex';
  const addr = [t.addressLine, t.locality, t.city].filter(Boolean).join(', ');
  const lat = t.theatreLatitude !== undefined && t.theatreLatitude !== null ? Number(t.theatreLatitude) : null;
  const lon = t.theatreLongitude !== undefined && t.theatreLongitude !== null ? Number(t.theatreLongitude) : null;

  let distanceKm = null;
  if (userCoords && userCoords.latitude != null && userCoords.longitude != null && lat != null && lon != null) {
    distanceKm = computeHaversineDistanceKm(userCoords.latitude, userCoords.longitude, lat, lon);
  }

  return {
    id: String(t.theatreId),
    theatreId: t.theatreId,
    name,
    chain,
    address: addr || 'City Center Multiplex',
    city: t.city || 'Gwalior',
    state: t.state || 'Madhya Pradesh',
    latitude: lat,
    longitude: lon,
    theatreLatitude: lat,
    theatreLongitude: lon,
    distanceKm,
    formats: ['IMAX 2D', '4DX', 'Dolby Atmos', '2D'],
    amenities: ['M-Ticket', 'Laser 4K', 'Dolby Atmos', 'Recliner', 'Cancellation Available'],
  };
}

/**
 * Data Normalizer: Maps BookingResponse + TicketResponse to React Booking Model
 */
export function normalizeBooking(b, ticket = null, movie = null, cinema = null) {
  if (!b) return null;
  const ref = b.bookingReference || `CS-BKG-${b.bookingId}`;
  const seatIds = Array.isArray(b.seats)
    ? b.seats.map((s) => s.seatLabel || (s.rowName && s.seatPosition ? `${s.rowName}${s.seatPosition}` : `Seat ${s.seatId}`))
    : [];

  const tierNames = Array.from(
    new Set(
      (b.seats || [])
        .map((s) => s.sectionName)
        .filter(Boolean)
    )
  ).join(', ');

  return {
    id: ref,
    bookingId: b.bookingId,
    bookingReference: ref,
    ticketNumber:
      ticket?.ticketNumber ||
      `TKT-${ref.replace(/[^A-Z0-9]/g, '')}`,
    ticketStatus:
      ticket?.status || (b.bookingStatus === 'CANCELLED' ? 'CANCELLED' : 'ISSUED'),
    bookingStatus: b.bookingStatus,
    status: b.bookingStatus,
    paymentStatus: b.paymentStatus || 'SUCCEEDED',
    refundStatus: b.refundStatus || (b.bookingStatus === 'CANCELLED' ? 'COMPLETED' : 'NONE'),
    cancellationReason: b.cancellationReason || null,
    totalAmount: b.totalAmount || 0,
    totalPaid: b.totalAmount || 0,
    movieId: movie?.id || String(b.showId || '1'),
    movieTitle: movie?.title || b.movieTitle || 'Movie Ticket',
    posterImage:
      movie?.posterImage ||
      b.posterImage ||
      'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=500&auto=format&fit=crop&q=80',
    certification: movie?.certification || 'UA',
    language: movie?.languages?.[0] || 'Hindi',
    format: movie?.formats?.[0] || '2D',
    cinemaId: cinema?.id || 'c-1',
    cinemaName: cinema?.name || b.theatreName || 'CineSwift Cinema',
    screenLabel: b.screenLabel || 'AUDI 01',
    dateLabel: b.showDate || 'Today',
    showtimeTime: b.showStartTime || '07:00 PM',
    seatIds,
    seatTiersSummary: tierNames || 'STANDARD',
    selectedSeats: Array.isArray(b.seats)
      ? b.seats.map((s) => ({
          id: s.rowName && s.seatPosition ? `${s.rowName}${s.seatPosition}` : `Seat ${s.seatId}`,
          realSeatId: s.seatId,
          tierTitle: s.sectionName || 'Standard',
          price: s.price,
        }))
      : [],
    createdAt: b.bookingTime || new Date().toISOString(),
  };
}

const api = {
  auth: authApi,
  users: userApi,
  catalogue: catalogueApi,
  theatres: theatreApi,
  schedules: scheduleApi,
  shows: showApi,
  bookings: bookingApi,
  payments: paymentApi,
  tickets: ticketApi,
  computeHaversineDistanceKm,
  normalizeMovie,
  normalizeTheatre,
  normalizeBooking,
  getToken,
  setToken,
  clearToken,
  getUser,
  setUser,
  clearUser,
  clearAuth,
  onUnauthorized,
  request,
};

export default api;
