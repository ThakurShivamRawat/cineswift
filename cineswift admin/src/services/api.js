/**
 * CineSwift Super Admin API Client & Adapter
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

// Token & Session Storage
export function getToken() {
  try {
    return localStorage.getItem('cineswift_admin_token') || null;
  } catch {
    return null;
  }
}

export function setToken(token) {
  try {
    if (token) {
      localStorage.setItem('cineswift_admin_token', token);
    } else {
      localStorage.removeItem('cineswift_admin_token');
    }
  } catch {
    // Ignore storage errors
  }
}

export function getAdminSession() {
  try {
    const raw = localStorage.getItem('cineswift_admin_session');
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setAdminSession(session) {
  try {
    if (session) {
      localStorage.setItem('cineswift_admin_session', JSON.stringify(session));
      if (session.accessToken) {
        setToken(session.accessToken);
      }
    } else {
      clearAdminSession();
    }
  } catch {
    // Ignore storage errors
  }
}

export function clearAdminSession() {
  try {
    localStorage.removeItem('cineswift_admin_token');
    localStorage.removeItem('cineswift_admin_session');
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
    const isLoginRoute = endpoint.includes('/api/auth/login');
    if (!isLoginRoute) {
      clearAdminSession();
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
 * 1. Authentication Endpoints (AuthController)
 */
export const authApi = {
  login: async ({ email, password }) => {
    return await request('/api/auth/login', {
      method: 'POST',
      body: { email, password },
    });
  },
  getMe: async () => {
    return await request('/api/auth/me', { method: 'GET' });
  },
  changePassword: async ({ currentPassword, newPassword }) => {
    return await request('/api/auth/password', {
      method: 'PUT',
      body: { currentPassword, newPassword },
    });
  },
};

/**
 * 2. User Access & IAM Endpoints (UserController)
 */
export const userApi = {
  getUsers: async () => {
    return await request('/api/users', { method: 'GET' });
  },
  getUserById: async (userId) => {
    return await request(`/api/users/${userId}`, { method: 'GET' });
  },
  updateUser: async (userId, { fullName, dob, email, phoneNumber }) => {
    return await request(`/api/users/${userId}`, {
      method: 'PUT',
      body: { fullName, dob, email, phoneNumber },
    });
  },
  suspendUser: async (userId) => {
    return await request(`/api/users/${userId}/suspend`, { method: 'PUT' });
  },
  reactivateUser: async (userId) => {
    return await request(`/api/users/${userId}/reactivate`, { method: 'PUT' });
  },
  resetPassword: async (userId, newPassword) => {
    return await request(`/api/users/${userId}/reset-password`, {
      method: 'POST',
      body: { newPassword },
    });
  },
  deleteUser: async (userId) => {
    return await request(`/api/users/${userId}`, { method: 'DELETE' });
  },
};

/**
 * 3. Master Movie Catalog & Posters (MovieController, MoviePosterController)
 */
export const movieApi = {
  getMovies: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.page !== undefined) q.append('page', params.page);
    else q.append('page', '0');
    if (params.size !== undefined) q.append('size', params.size);
    else q.append('size', '50');
    if (params.status) q.append('status', params.status);
    if (params.genreId) q.append('genreId', params.genreId);
    if (params.languageId) q.append('languageId', params.languageId);
    return await request(`/api/movies?${q.toString()}`, { method: 'GET' });
  },
  getMovieById: async (movieId) => {
    return await request(`/api/movies/${movieId}`, { method: 'GET' });
  },
  createMovie: async ({ movieTitle, movieDescription, posterUrls, trailerUrls, genreIds }) => {
    return await request('/api/movies', {
      method: 'POST',
      body: {
        movieTitle,
        movieDescription: movieDescription || null,
        posterUrls: posterUrls || [],
        trailerUrls: trailerUrls || [],
        genreIds: genreIds || [],
      },
    });
  },
  updateMovie: async (movieId, { movieTitle, movieDescription, posterUrls, trailerUrls, genreIds }) => {
    return await request(`/api/movies/${movieId}`, {
      method: 'PUT',
      body: {
        movieTitle,
        movieDescription: movieDescription || null,
        posterUrls: posterUrls || [],
        trailerUrls: trailerUrls || [],
        genreIds: genreIds || [],
      },
    });
  },
  deleteMovie: async (movieId) => {
    return await request(`/api/movies/${movieId}`, { method: 'DELETE' });
  },
  deactivateMovie: async (movieId) => {
    return await request(`/api/movies/${movieId}/deactivate`, { method: 'POST' });
  },
  reactivateMovie: async (movieId) => {
    return await request(`/api/movies/${movieId}/reactivate`, { method: 'POST' });
  },
  getPosters: async (movieId) => {
    return await request(`/api/movies/${movieId}/posters`, { method: 'GET' });
  },
  uploadPoster: async (movieId, file) => {
    const formData = new FormData();
    formData.append('file', file);
    return await request(`/api/movies/${movieId}/posters`, {
      method: 'POST',
      body: formData,
    });
  },
  deletePoster: async (movieId, posterId) => {
    return await request(`/api/movies/${movieId}/posters/${posterId}`, { method: 'DELETE' });
  },
};

/**
 * 4. Metadata & Releases (GenreController, LanguageController, CertificateController, ProjectionController, MovieReleaseController)
 */
export const metadataApi = {
  // Genres
  getGenres: async () => request('/api/genres', { method: 'GET' }),
  createGenre: async (genreName) => request('/api/genres', { method: 'POST', body: { genreName } }),
  updateGenre: async (genreId, genreName) => request(`/api/genres/${genreId}`, { method: 'PUT', body: { genreName } }),
  deleteGenre: async (genreId) => request(`/api/genres/${genreId}`, { method: 'DELETE' }),
  deactivateGenre: async (genreId) => request(`/api/genres/${genreId}/deactivate`, { method: 'POST' }),
  reactivateGenre: async (genreId) => request(`/api/genres/${genreId}/reactivate`, { method: 'POST' }),

  // Languages
  getLanguages: async () => request('/api/languages', { method: 'GET' }),
  createLanguage: async (languageName) => request('/api/languages', { method: 'POST', body: { languageName } }),
  updateLanguage: async (languageId, languageName) => request(`/api/languages/${languageId}`, { method: 'PUT', body: { languageName } }),
  deleteLanguage: async (languageId) => request(`/api/languages/${languageId}`, { method: 'DELETE' }),
  deactivateLanguage: async (languageId) => request(`/api/languages/${languageId}/deactivate`, { method: 'POST' }),
  reactivateLanguage: async (languageId) => request(`/api/languages/${languageId}/reactivate`, { method: 'POST' }),

  // Certificates
  getCertificates: async () => request('/api/certificates', { method: 'GET' }),
  createCertificate: async ({ certificateSymbol, certificateDescription }) =>
    request('/api/certificates', { method: 'POST', body: { certificateSymbol, certificateDescription } }),
  updateCertificate: async (certificateId, { certificateSymbol, certificateDescription }) =>
    request(`/api/certificates/${certificateId}`, { method: 'PUT', body: { certificateSymbol, certificateDescription } }),
  deleteCertificate: async (certificateId) => request(`/api/certificates/${certificateId}`, { method: 'DELETE' }),
  deactivateCertificate: async (certificateId) => request(`/api/certificates/${certificateId}/deactivate`, { method: 'POST' }),
  reactivateCertificate: async (certificateId) => request(`/api/certificates/${certificateId}/reactivate`, { method: 'POST' }),

  // Projections
  getProjections: async () => request('/api/projections', { method: 'GET' }),
  createProjection: async (projectionName) => request('/api/projections', { method: 'POST', body: { projectionName } }),
  updateProjection: async (projectionId, projectionName) => request(`/api/projections/${projectionId}`, { method: 'PUT', body: { projectionName } }),
  deleteProjection: async (projectionId) => request(`/api/projections/${projectionId}`, { method: 'DELETE' }),
  deactivateProjection: async (projectionId) => request(`/api/projections/${projectionId}/deactivate`, { method: 'POST' }),
  reactivateProjection: async (projectionId) => request(`/api/projections/${projectionId}/reactivate`, { method: 'POST' }),

  // Movie Releases
  getMovieReleases: async (movieId) => request(`/api/movies/${movieId}/releases`, { method: 'GET' }),
  createMovieRelease: async (movieId, { languageId, certificateId, movieDuration, releaseDate }) =>
    request(`/api/movies/${movieId}/releases`, {
      method: 'POST',
      body: { languageId, certificateId, movieDuration: Number(movieDuration), releaseDate },
    }),
  updateMovieRelease: async (movieId, releaseId, data) =>
    request(`/api/movies/${movieId}/releases/${releaseId}`, { method: 'PUT', body: data }),
  deleteMovieRelease: async (movieId, releaseId) =>
    request(`/api/movies/${movieId}/releases/${releaseId}`, { method: 'DELETE' }),
  deactivateMovieRelease: async (movieId, releaseId) =>
    request(`/api/movies/${movieId}/releases/${releaseId}/deactivate`, { method: 'POST' }),
  reactivateMovieRelease: async (movieId, releaseId) =>
    request(`/api/movies/${movieId}/releases/${releaseId}/reactivate`, { method: 'POST' }),

  // Movie Projections
  getMovieProjections: async (movieId) => request(`/api/movies/${movieId}/projections`, { method: 'GET' }),
  addMovieProjection: async (movieId, projectionId) =>
    request(`/api/movies/${movieId}/projections`, { method: 'POST', body: { projectionId } }),
  removeMovieProjection: async (movieId, projectionId) =>
    request(`/api/movies/${movieId}/projections/${projectionId}`, { method: 'DELETE' }),
};

/**
 * 5. System, Telemetry & Financials (Actuator, ReservationSettingsController, AdminPaymentController)
 */
export const systemApi = {
  getHealth: async () => request('/actuator/health', { method: 'GET' }),
  getMetrics: async () => request('/actuator/metrics', { method: 'GET' }),
  getMetricDetail: async (metricName) =>
    request(`/actuator/metrics/${encodeURIComponent(metricName)}`, { method: 'GET' }),
  getInfo: async () => request('/actuator/info', { method: 'GET' }),
  getTheatres: async () => request('/api/theatres', { method: 'GET' }),
  getAdminBookings: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.bookingReference) q.append('bookingReference', params.bookingReference);
    if (params.userId !== undefined && params.userId !== '') q.append('userId', params.userId);
    if (params.showId !== undefined && params.showId !== '') q.append('showId', params.showId);
    if (params.theatreId !== undefined && params.theatreId !== '') q.append('theatreId', params.theatreId);
    if (params.status) q.append('status', params.status);
    if (params.fromDate) q.append('fromDate', params.fromDate);
    if (params.toDate) q.append('toDate', params.toDate);
    if (params.page !== undefined) q.append('page', params.page);
    else q.append('page', '0');
    if (params.size !== undefined) q.append('size', params.size);
    else q.append('size', '20');
    return await request(`/api/admin/bookings?${q.toString()}`, { method: 'GET' });
  },
  getReservationSettings: async () => request('/api/admin/reservation-settings', { method: 'GET' }),
  updateReservationSettings: async ({ holdDurationSeconds, paymentDeadlineSeconds }) =>
    request('/api/admin/reservation-settings', {
      method: 'PUT',
      body: {
        holdDurationSeconds: Number(holdDurationSeconds),
        paymentDeadlineSeconds: Number(paymentDeadlineSeconds),
      },
    }),
  getAdminPayments: async (params = {}) => {
    const q = new URLSearchParams();
    if (params.failedRefundsOnly !== undefined) q.append('failedRefundsOnly', params.failedRefundsOnly);
    if (params.page !== undefined) q.append('page', params.page);
    else q.append('page', '0');
    if (params.size !== undefined) q.append('size', params.size);
    else q.append('size', '20');
    if (params.status) q.append('status', params.status);
    if (params.refundStatus) q.append('refundStatus', params.refundStatus);
    return await request(`/api/admin/payments?${q.toString()}`, { method: 'GET' });
  },
  retryRefund: async (paymentId) => request(`/api/admin/payments/${paymentId}/refund/retry`, { method: 'POST' }),
};

export default {
  API_BASE,
  getToken,
  setToken,
  getAdminSession,
  setAdminSession,
  clearAdminSession,
  onUnauthorized,
  request,
  authApi,
  userApi,
  movieApi,
  metadataApi,
  systemApi,
};
