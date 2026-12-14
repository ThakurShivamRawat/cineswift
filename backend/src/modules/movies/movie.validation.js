import { z } from 'zod';
import { ServiceUnavailableError, ValidationError } from '../../common/errors/appError.js';

const VIDEO_ID_RE = /^[a-zA-Z0-9_-]{11}$/;
const WATCH_URL_RE = /^(?:https?:)?\/\/(?:www\.|m\.)?youtube\.com\/watch\?(?:.*&)?v=([a-zA-Z0-9_-]{11})(?:&.*)?$/i;
const SHORT_URL_RE = /^(?:https?:)?\/\/(?:www\.)?youtu\.be\/([a-zA-Z0-9_-]{11})(?:\?.*)?$/i;
const SHORTS_URL_RE = /^(?:https?:)?\/\/(?:www\.|m\.)?youtube\.com\/shorts\/([a-zA-Z0-9_-]{11})(?:\?.*)?$/i;
const EMBED_URL_RE = /^(?:https?:)?\/\/(?:www\.|m\.)?youtube\.com\/embed\/([a-zA-Z0-9_-]{11})(?:\?.*)?$/i;

const SORT_BY_MAP = {
  movietitle: 'movieTitle',
  movieid: 'movieId',
  createdat: 'createdAt'
};

function deduplicateStrings(items) {
  return [...new Set(items)];
}

function deduplicateNumbers(items) {
  return [...new Set(items)];
}

const positiveIntId = z.number().int().positive('Genre ID must be a positive integer');

export const createMovieSchema = z.object({
  movieTitle: z
    .string({ required_error: 'Movie title is required', invalid_type_error: 'Movie title is required' })
    .trim()
    .min(1, 'Movie title cannot be empty'),
  movieDescription: z
    .union([z.string(), z.null(), z.undefined()])
    .transform((val) => {
      if (val === undefined || val === null) return null;
      return val.trim();
    }),
  posterUrls: z
    .union([z.array(z.string()), z.null(), z.undefined()])
    .transform((val) => (val ? deduplicateStrings(val) : [])),
  trailerUrls: z
    .union([z.array(z.string()), z.null(), z.undefined()])
    .transform((val) => (val ? deduplicateStrings(val) : [])),
  genreIds: z
    .union([z.array(positiveIntId), z.null(), z.undefined()])
    .transform((val) => (val ? deduplicateNumbers(val) : []))
});

export const updateMovieSchema = z.object({
  movieTitle: z.preprocess(
    (val) => (val === null ? undefined : typeof val === 'string' ? val.trim() : val),
    z
      .string({ invalid_type_error: 'Movie title must be a string' })
      .min(1, 'Movie title cannot be empty')
      .optional()
  ),
  movieDescription: z.preprocess(
    (val) => (val === null ? undefined : typeof val === 'string' ? val.trim() : val),
    z.string({ invalid_type_error: 'Movie description must be a string' }).optional()
  ),
  posterUrls: z
    .union([z.array(z.string()), z.null(), z.undefined()])
    .transform((val) => (val === undefined || val === null ? undefined : deduplicateStrings(val))),
  trailerUrls: z
    .union([z.array(z.string()), z.null(), z.undefined()])
    .transform((val) => (val === undefined || val === null ? undefined : deduplicateStrings(val))),
  genreIds: z.preprocess(
    (val) => (val === null ? undefined : val),
    z
      .array(positiveIntId)
      .transform(deduplicateNumbers)
      .optional()
  )
});

function parseOptionalIntParam(val) {
  if (val === undefined || val === null || val === '') return undefined;
  const trimmed = String(val).trim();
  if (!/^-?\d+$/.test(trimmed)) {
    return NaN;
  }
  return Number(trimmed);
}

const optionalPositiveIdQuery = z.preprocess(
  parseOptionalIntParam,
  z.number().int().positive('Query ID must be a positive integer').optional()
);

export const listMoviesQuerySchema = z.object({
  page: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? 0 : parseOptionalIntParam(val)),
    z.number({ invalid_type_error: 'Page index must not be negative' }).int().min(0, 'Page index must not be negative')
  ),
  size: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? 20 : parseOptionalIntParam(val)),
    z
      .number({ invalid_type_error: 'Page size must be between 1 and 100' })
      .int()
      .min(1, 'Page size must be between 1 and 100')
      .max(100, 'Page size must be between 1 and 100')
  ),
  status: z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      if (val === undefined || val.trim() === '') return undefined;
      const upper = val.trim().toUpperCase();
      if (upper === 'ALL') return undefined;
      if (upper === 'ACTIVE' || upper === 'INACTIVE') return upper;
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: `Invalid movie status: ${val}. Permitted values: ACTIVE, INACTIVE, ALL`
      });
      return z.NEVER;
    }),
  genreId: optionalPositiveIdQuery,
  search: z
    .union([z.string(), z.undefined()])
    .transform((val) => {
      if (val === undefined) return undefined;
      const trimmed = val.trim();
      return trimmed.length > 0 ? trimmed : undefined;
    }),
  languageId: optionalPositiveIdQuery,
  certificateId: optionalPositiveIdQuery,
  projectionId: optionalPositiveIdQuery,
  sortBy: z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      const normalized = (val === undefined || val.trim() === '' ? 'movieTitle' : val.trim()).toLowerCase();
      if (!SORT_BY_MAP[normalized]) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: `Invalid sort property: ${val}. Allowed: movieTitle, movieId, createdAt`
        });
        return z.NEVER;
      }
      return SORT_BY_MAP[normalized];
    }),
  sortDir: z
    .union([z.string(), z.undefined()])
    .transform((val, ctx) => {
      const upper = (val === undefined || val.trim() === '' ? 'ASC' : val.trim()).toUpperCase();
      if (upper !== 'ASC' && upper !== 'DESC') {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: `Invalid sort direction: ${val}. Allowed: ASC, DESC`
        });
        return z.NEVER;
      }
      return upper;
    })
});

export const movieIdParamSchema = z.object({
  movieId: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'movieId must be a positive integer')
    .transform(Number)
});

function isValidIsoDateString(val) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(val)) {
    return false;
  }
  const [y, m, d] = val.split('-').map(Number);
  const parsed = new Date(Date.UTC(y, m - 1, d));
  return (
    parsed.getUTCFullYear() === y &&
    parsed.getUTCMonth() + 1 === m &&
    parsed.getUTCDate() === d
  );
}

const optionalIsoDateQuery = z
  .union([z.string(), z.undefined()])
  .transform((val, ctx) => {
    if (val === undefined || val.trim() === '') {
      return undefined;
    }
    const trimmed = val.trim();
    if (!isValidIsoDateString(trimmed)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: `Invalid date format: ${val}. Expected YYYY-MM-DD`
      });
      return z.NEVER;
    }
    return trimmed;
  });

export const listMovieShowsQuerySchema = z.object({
  city: z
    .union([z.string(), z.undefined()])
    .transform((val) => {
      if (val === undefined) return undefined;
      const trimmed = val.trim();
      return trimmed.length > 0 ? trimmed : undefined;
    }),
  date: optionalIsoDateQuery,
  showDate: optionalIsoDateQuery,
  page: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? 0 : parseOptionalIntParam(val)),
    z
      .number({ invalid_type_error: 'Page index must not be negative' })
      .int('Page index must not be negative')
      .min(0, 'Page index must not be negative')
  ),
  size: z.preprocess(
    (val) => (val === undefined || val === null || val === '' ? 10 : parseOptionalIntParam(val)),
    z
      .number({ invalid_type_error: 'Page size must be between 1 and 100' })
      .int('Page size must be between 1 and 100')
      .min(1, 'Page size must be between 1 and 100')
      .max(100, 'Page size must be between 1 and 100')
  )
});

export function validatePosterUrls(urls, { allowedHosts = [], cloudinaryCloudName = '' } = {}) {
  if (!urls || urls.length === 0) {
    return;
  }

  const allowedSet = new Set(allowedHosts.map((h) => h.trim().toLowerCase()).filter(Boolean));
  const cloudName = cloudinaryCloudName ? cloudinaryCloudName.trim() : '';
  const hasAllowedHosts = allowedSet.size > 0;
  const hasCloudinary = cloudName.length > 0;

  if (!hasAllowedHosts && !hasCloudinary) {
    throw new ValidationError(
      'Poster storage is not configured (neither cineswift.poster.allowed-hosts nor cineswift.poster.cloudinary.cloud-name is set); cannot validate poster URLs'
    );
  }

  for (const rawUrl of urls) {
    if (typeof rawUrl !== 'string' || rawUrl.trim().length === 0) {
      throw new ValidationError('Poster URL cannot be blank');
    }

    let parsed;
    try {
      parsed = new URL(rawUrl.trim());
    } catch {
      throw new ValidationError(`Malformed poster URL: ${rawUrl}`);
    }

    if (parsed.protocol.toLowerCase() !== 'https:') {
      throw new ValidationError(`Poster URL must use HTTPS scheme: ${rawUrl}`);
    }

    if (!parsed.hostname) {
      throw new ValidationError(`Poster URL host is missing: ${rawUrl}`);
    }

    const lowerHost = parsed.hostname.toLowerCase();
    const pathname = parsed.pathname || '';

    if (lowerHost === 'res.cloudinary.com' || lowerHost.includes('cloudinary.com')) {
      if (!hasCloudinary) {
        throw new ValidationError('Cloudinary poster URL rejected: Cloudinary cloud name is not configured');
      }
      if (!pathname || pathname === '/') {
        throw new ValidationError(`Invalid Cloudinary path in poster URL: ${rawUrl}`);
      }
      const segments = pathname.split(/\/+/).filter(Boolean);
      const urlCloudName = segments[0];
      if (!urlCloudName || urlCloudName.toLowerCase() !== cloudName.toLowerCase()) {
        throw new ValidationError(
          `Cloudinary poster URL account '${urlCloudName || 'unknown'}' does not match configured cloud name '${cloudName}': ${rawUrl}`
        );
      }
      if (!pathname.includes('/image/upload/') && !pathname.includes('/image/')) {
        throw new ValidationError(`Invalid Cloudinary asset delivery path in poster URL: ${rawUrl}`);
      }
    } else {
      if (!allowedSet.has(lowerHost)) {
        throw new ValidationError(
          `Poster URL host '${parsed.hostname}' is not approved in cineswift.poster.allowed-hosts`
        );
      }
      if (!pathname.trim() || pathname.trim() === '/') {
        throw new ValidationError(`Poster URL path cannot be empty: ${rawUrl}`);
      }
    }
  }
}

export function extractYouTubeVideoId(rawUrl) {
  if (typeof rawUrl !== 'string' || rawUrl.trim().length === 0) {
    throw new ValidationError('YouTube trailer URL cannot be blank');
  }

  const trimmed = rawUrl.trim();
  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    throw new ValidationError(`Malformed YouTube trailer URL: ${trimmed}`);
  }

  if (parsed.protocol.toLowerCase() !== 'https:') {
    throw new ValidationError(`YouTube trailer URL must use HTTPS scheme: ${trimmed}`);
  }

  if (!parsed.hostname) {
    throw new ValidationError(`YouTube trailer URL host is missing: ${trimmed}`);
  }

  const lowerHost = parsed.hostname.toLowerCase();
  const isYouTubeDomain =
    lowerHost === 'youtube.com' ||
    lowerHost.endsWith('.youtube.com') ||
    lowerHost === 'youtu.be' ||
    lowerHost.endsWith('.youtu.be');
  if (!isYouTubeDomain) {
    throw new ValidationError(`YouTube trailer URL host '${parsed.hostname}' is not a supported YouTube domain`);
  }

  for (const pattern of [WATCH_URL_RE, SHORT_URL_RE, SHORTS_URL_RE, EMBED_URL_RE]) {
    const match = trimmed.match(pattern);
    if (match) {
      const videoId = match[1];
      if (!VIDEO_ID_RE.test(videoId)) {
        throw new ValidationError(`Extracted video ID '${videoId}' is invalid for URL: ${trimmed}`);
      }
      return videoId;
    }
  }

  throw new ValidationError(`Unsupported YouTube trailer URL format: ${trimmed}`);
}

export function normalizeAndDeduplicateTrailers(urls) {
  if (!urls || urls.length === 0) {
    return [];
  }

  const seenIds = new Set();
  const normalized = [];

  for (const rawUrl of urls) {
    const videoId = extractYouTubeVideoId(rawUrl);
    if (!seenIds.has(videoId)) {
      seenIds.add(videoId);
      normalized.push(`https://www.youtube.com/watch?v=${videoId}`);
    }
  }

  return normalized;
}

export async function validateTrailersAvailable(
  videoIds,
  { apiKey = '', apiUrl = 'https://www.googleapis.com/youtube/v3', fetchFn = fetch } = {}
) {
  if (!videoIds || videoIds.length === 0) {
    return;
  }

  const trimmedKey = apiKey ? apiKey.trim() : '';
  if (!trimmedKey) {
    throw new ServiceUnavailableError(
      'YouTube API key is not configured in cineswift.youtube.api-key; cannot validate trailer availability'
    );
  }

  const distinctIds = [...new Set(videoIds)];
  const baseUrl = (apiUrl || 'https://www.googleapis.com/youtube/v3').replace(/\/+$/, '');

  for (let i = 0; i < distinctIds.length; i += 50) {
    const chunk = distinctIds.slice(i, i + 50);
    const endpoint = `${baseUrl}/videos?part=id,status&id=${encodeURIComponent(chunk.join(','))}&key=${encodeURIComponent(trimmedKey)}`;

    let payload;
    try {
      const response = await fetchFn(endpoint);
      if (!response.ok) {
        throw new ServiceUnavailableError(
          `YouTube service is currently unavailable for trailer validation: HTTP ${response.status}`
        );
      }
      payload = await response.json();
    } catch (err) {
      if (err instanceof ServiceUnavailableError) {
        throw err;
      }
      throw new ServiceUnavailableError(
        `YouTube service is currently unavailable for trailer validation: ${err.message}`
      );
    }

    if (!payload || !Array.isArray(payload.items)) {
      throw new ServiceUnavailableError(
        'YouTube service returned an invalid response during trailer validation'
      );
    }

    const statusById = new Map(
      payload.items.filter((item) => item?.id).map((item) => [item.id, item.status || {}])
    );

    for (const vidId of chunk) {
      const status = statusById.get(vidId);
      if (!status) {
        throw new ValidationError(`YouTube video ${vidId} is unavailable or does not exist`);
      }
      if (status.privacyStatus && status.privacyStatus.toLowerCase() === 'private') {
        throw new ValidationError(`YouTube video ${vidId} is private and cannot be used as a trailer`);
      }
      const uploadStatus = status.uploadStatus ? status.uploadStatus.toLowerCase() : '';
      if (uploadStatus === 'rejected' || uploadStatus === 'failed') {
        throw new ValidationError(`YouTube video ${vidId} upload status is ${status.uploadStatus}`);
      }
    }
  }
}
