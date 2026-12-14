/**
 * CineSwift Theatre Host API Client & Adapter
 * Strictly aligned with Spring Boot Backend (139 REST Endpoints)
 */

export const API_BASE = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';

// 401 unauthorized listeners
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

// Token & Host Session Storage
export function getToken() {
  try {
    return localStorage.getItem('cineswift_host_token') || null;
  } catch {
    return null;
  }
}

export function setToken(token) {
  try {
    if (token) {
      localStorage.setItem('cineswift_host_token', token);
    } else {
      localStorage.removeItem('cineswift_host_token');
    }
  } catch {
    // Ignore storage errors
  }
}

export function getHostSession() {
  try {
    const raw = localStorage.getItem('cineswift_host_session');
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setHostSession(session) {
  try {
    if (session) {
      localStorage.setItem('cineswift_host_session', JSON.stringify(session));
      if (session.accessToken) {
        setToken(session.accessToken);
      }
    } else {
      clearHostSession();
    }
  } catch {
    // Ignore storage errors
  }
}

export function clearHostSession() {
  try {
    localStorage.removeItem('cineswift_host_token');
    localStorage.removeItem('cineswift_host_session');
  } catch {
    // Ignore storage errors
  }
}

/**
 * Universal Request Wrapper with Bearer JWT Interceptor
 */
export async function request(endpoint, options = {}) {
  const url = endpoint.startsWith('http') ? endpoint : `${API_BASE}${endpoint}`;
  const token = getToken();

  const headers = {
    Accept: 'application/json',
    ...(options.headers || {}),
  };

  if (token && !headers.Authorization) {
    headers.Authorization = `Bearer ${token}`;
  }

  const isFormData = typeof FormData !== 'undefined' && options.body instanceof FormData;
  if (!isFormData && options.body && typeof options.body === 'object' && !(options.body instanceof Blob)) {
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
    const error = new Error('Network error: Unable to connect to backend at ' + API_BASE);
    error.code = 'NETWORK_ERROR';
    error.status = 0;
    error.details = [netErr.message];
    throw error;
  }

  if (res.status === 401) {
    const isPublicAuthRoute =
      endpoint.includes('/api/auth/login') ||
      endpoint.includes('/api/users/register/host');
    if (!isPublicAuthRoute) {
      clearHostSession();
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
 * 1. Host Authentication & Registration (AuthController, UserController)
 */
export const hostAuthApi = {
  registerHost: async ({ fullName, dob, email, password, phoneNumber }) => {
    return await request('/api/users/register/host', {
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
  login: async ({ email, password }) => {
    return await request('/api/auth/login', {
      method: 'POST',
      body: { email, password },
    });
  },
  getMe: async () => {
    return await request('/api/auth/me', { method: 'GET' });
  },
  getUserProfile: async () => {
    return await request('/api/users/me', { method: 'GET' });
  },
  updateProfile: async (data) => {
    return await request('/api/users/me', {
      method: 'PATCH',
      body: data,
    });
  },
  updatePhoneNumber: async (phoneNumber) => {
    return await request('/api/users/me/phone-number', {
      method: 'PATCH',
      body: { phoneNumber },
    });
  },
  changePassword: async ({ currentPassword, newPassword }) => {
    return await request('/api/auth/password', {
      method: 'PUT',
      body: { currentPassword, newPassword },
    });
  },
  deactivateAccount: async () => {
    return await request('/api/users/me', { method: 'DELETE' });
  },
};

/**
 * 2. Theatre Hierarchy Management (TheatreController, AuditoriumController, SectionController, SeatController)
 */
export const theatreHierarchyApi = {
  // Theatres
  getMyTheatres: async () => request('/api/theatres/mine', { method: 'GET' }),
  getTheatres: async () => request('/api/theatres', { method: 'GET' }),
  getTheatreById: async (theatreId) => request(`/api/theatres/${theatreId}`, { method: 'GET' }),
  createTheatre: async ({ theatreName, theatreLatitude, theatreLongitude, state, addressLine, locality, pincode, city, ownerUserId }) =>
    request('/api/theatres', {
      method: 'POST',
      body: {
        theatreName,
        theatreLatitude: Number(theatreLatitude),
        theatreLongitude: Number(theatreLongitude),
        state,
        addressLine,
        locality,
        pincode,
        city,
        ownerUserId: ownerUserId || null,
      },
    }),
  updateTheatre: async (theatreId, data) => request(`/api/theatres/${theatreId}`, { method: 'PUT', body: data }),
  deleteTheatre: async (theatreId) => request(`/api/theatres/${theatreId}`, { method: 'DELETE' }),
  deactivateTheatre: async (theatreId) => request(`/api/theatres/${theatreId}/deactivate`, { method: 'POST' }),
  reactivateTheatre: async (theatreId) => request(`/api/theatres/${theatreId}/reactivate`, { method: 'POST' }),

  // Auditoriums
  getAuditoriumsByTheatre: async (theatreId) => request(`/api/theatres/${theatreId}/auditoriums`, { method: 'GET' }),
  getAuditoriumById: async (auditoriumId) => request(`/api/auditoriums/${auditoriumId}`, { method: 'GET' }),
  createAuditorium: async (theatreId, { auditoriumName, rows, columns }) =>
    request(`/api/theatres/${theatreId}/auditoriums`, {
      method: 'POST',
      body: { auditoriumName, rows: Number(rows), columns: Number(columns) },
    }),
  updateAuditorium: async (auditoriumId, data) => request(`/api/auditoriums/${auditoriumId}`, { method: 'PUT', body: data }),
  deleteAuditorium: async (auditoriumId) => request(`/api/auditoriums/${auditoriumId}`, { method: 'DELETE' }),
  deactivateAuditorium: async (auditoriumId) => request(`/api/auditoriums/${auditoriumId}/deactivate`, { method: 'POST' }),
  reactivateAuditorium: async (auditoriumId) => request(`/api/auditoriums/${auditoriumId}/reactivate`, { method: 'POST' }),

  // Sections
  getSectionsByAuditorium: async (auditoriumId) => request(`/api/auditoriums/${auditoriumId}/sections`, { method: 'GET' }),
  getSectionById: async (sectionId) => request(`/api/sections/${sectionId}`, { method: 'GET' }),
  createSection: async (auditoriumId, { sectionName }) =>
    request(`/api/auditoriums/${auditoriumId}/sections`, {
      method: 'POST',
      body: { sectionName },
    }),
  updateSection: async (sectionId, { sectionName }) => request(`/api/sections/${sectionId}`, { method: 'PUT', body: { sectionName } }),
  deleteSection: async (sectionId) => request(`/api/sections/${sectionId}`, { method: 'DELETE' }),
  deactivateSection: async (sectionId) => request(`/api/sections/${sectionId}/deactivate`, { method: 'POST' }),
  reactivateSection: async (sectionId) => request(`/api/sections/${sectionId}/reactivate`, { method: 'POST' }),

  // Seats
  getSeatsBySection: async (sectionId) => request(`/api/sections/${sectionId}/seats`, { method: 'GET' }),
  createSeat: async (sectionId, { rowName, seatPosition, gridRow, gridCol }) =>
    request(`/api/sections/${sectionId}/seats`, {
      method: 'POST',
      body: {
        rowName,
        seatPosition: Number(seatPosition),
        gridRow: Number(gridRow),
        gridCol: Number(gridCol),
      },
    }),
  updateSeat: async (seatId, data) => request(`/api/seats/${seatId}`, { method: 'PUT', body: data }),
  deleteSeat: async (seatId) => request(`/api/seats/${seatId}`, { method: 'DELETE' }),
  deactivateSeat: async (seatId) => request(`/api/seats/${seatId}/deactivate`, { method: 'POST' }),
  reactivateSeat: async (seatId) => request(`/api/seats/${seatId}/reactivate`, { method: 'POST' }),
};

/**
 * 3. Weekly Schedules & Shows (ScheduleController, ShowController, ShowPricingController)
 */
export const hostScheduleApi = {
  // Schedules
  getSchedulesByTheatre: async (theatreId) => request(`/api/schedules/theatre/${theatreId}`, { method: 'GET' }),
  getScheduleById: async (scheduleId) => request(`/api/schedules/${scheduleId}`, { method: 'GET' }),
  createSchedule: async ({ theatreId, fromDate, toDate, bookingStartDate }) =>
    request('/api/schedules', {
      method: 'POST',
      body: { theatreId: Number(theatreId), fromDate, toDate, bookingStartDate },
    }),
  publishSchedule: async (scheduleId) => request(`/api/schedules/${scheduleId}/publish`, { method: 'POST' }),
  deactivateSchedule: async (scheduleId, { mode = 'MAINTENANCE', cancellationReason = '' }) =>
    request(`/api/schedules/${scheduleId}/deactivate`, {
      method: 'POST',
      body: { mode, cancellationReason: cancellationReason || null },
    }),
  reactivateSchedule: async (scheduleId) => request(`/api/schedules/${scheduleId}/reactivate`, { method: 'POST' }),
  deleteSchedule: async (scheduleId) => request(`/api/schedules/${scheduleId}`, { method: 'DELETE' }),

  // Movie Releases on Schedule
  getScheduleReleases: async (scheduleId) => request(`/api/schedules/${scheduleId}/movie-releases`, { method: 'GET' }),
  addReleaseToSchedule: async (scheduleId, { movieId, movieReleaseId }) =>
    request(`/api/schedules/${scheduleId}/movie-releases`, {
      method: 'POST',
      body: { movieId: Number(movieId), movieReleaseId: Number(movieReleaseId) },
    }),
  removeReleaseFromSchedule: async (scheduleId, movieId, movieReleaseId) =>
    request(`/api/schedules/${scheduleId}/movie-releases/${movieId}/${movieReleaseId}`, { method: 'DELETE' }),

  // Shows
  getShowsBySchedule: async (scheduleId) => request(`/api/schedules/${scheduleId}/shows`, { method: 'GET' }),
  getShows: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.movieId) q.append('movieId', params.movieId);
    if (params.date) q.append('date', params.date);
    if (params.scheduleId) q.append('scheduleId', params.scheduleId);
    return await request(`/api/shows${q.toString() ? `?${q.toString()}` : ''}`, { method: 'GET' });
  },
  getShowById: async (showId) => request(`/api/shows/${showId}`, { method: 'GET' }),
  createShow: async ({ scheduleId, movieId, movieReleaseId, auditoriumId, projectionId, showDate, showStartTime }) =>
    request(scheduleId ? `/api/schedules/${scheduleId}/shows` : '/api/shows', {
      method: 'POST',
      body: {
        scheduleId: scheduleId ? Number(scheduleId) : null,
        movieId: Number(movieId),
        movieReleaseId: Number(movieReleaseId),
        auditoriumId: Number(auditoriumId),
        projectionId: Number(projectionId),
        showDate,
        showStartTime,
      },
    }),
  cancelShow: async (showId, cancellationReason) =>
    request(`/api/shows/${showId}/cancel`, {
      method: 'POST',
      body: { cancellationReason },
    }),

  // Show Section Pricing
  getShowPricing: async (showId) => request(`/api/shows/${showId}/pricing`, { method: 'GET' }),
  saveShowPricing: async (showId, sections) =>
    request(`/api/shows/${showId}/pricing`, {
      method: 'PUT',
      body: {
        sections: sections.map(s => ({
          sectionId: Number(s.sectionId),
          price: Number(s.price),
        })),
      },
    }),
};

/**
 * 4. Occupancy, Gate Admission & Verification (HostBookingController, ShowInventoryController, TicketController)
 */
export const hostOccupancyApi = {
  getShowOccupancy: async (showId) => request(`/api/host/shows/${showId}/occupancy`, { method: 'GET' }),
  getHostBookings: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.theatreId) q.append('theatreId', params.theatreId);
    if (params.showId) q.append('showId', params.showId);
    if (params.status) q.append('status', params.status);
    if (params.page !== undefined) q.append('page', params.page);
    else q.append('page', '0');
    if (params.size !== undefined) q.append('size', params.size);
    else q.append('size', '50');
    return await request(`/api/host/bookings?${q.toString()}`, { method: 'GET' });
  },
  getShowInventory: async (showId) => request(`/api/shows/${showId}/inventory`, { method: 'GET' }),
  verifyTicket: async (ticketNumber) => request(`/api/tickets/${ticketNumber}/verify`, { method: 'GET' }),
};

/**
 * 5. General Catalog Metadata for Host (Movies & Projections)
 */
export const hostMetadataApi = {
  getMovies: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.page !== undefined) q.append('page', params.page);
    else q.append('page', '0');
    if (params.size !== undefined) q.append('size', params.size);
    else q.append('size', '50');
    return await request(`/api/movies?${q.toString()}`, { method: 'GET' });
  },
  getMovieReleases: async (movieId) => request(`/api/movies/${movieId}/releases`, { method: 'GET' }),
  getProjectionsForMovie: async (movieId) => request(`/api/movies/${movieId}/projections`, { method: 'GET' }),
  getProjections: async () => request('/api/projections', { method: 'GET' }),
};

export default {
  API_BASE,
  getToken,
  setToken,
  getHostSession,
  setHostSession,
  clearHostSession,
  onUnauthorized,
  request,
  hostAuthApi,
  theatreHierarchyApi,
  hostScheduleApi,
  hostOccupancyApi,
  hostMetadataApi,
};
