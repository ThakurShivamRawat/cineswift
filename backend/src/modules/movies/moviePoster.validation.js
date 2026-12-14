import { z } from 'zod';
import { ValidationError } from '../../common/errors/appError.js';

export const MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024;
export const MAX_DIMENSION = 10000;

const ALLOWED_MIME_MAP = {
  'image/jpeg': 'JPEG',
  'image/jpg': 'JPEG',
  'image/png': 'PNG'
};

const PNG_SIGNATURE = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

const JPEG_SOF_MARKERS = new Set([
  0xc0, 0xc1, 0xc2, 0xc3,
  0xc5, 0xc6, 0xc7,
  0xc9, 0xca, 0xcb,
  0xcd, 0xce, 0xcf
]);

const positiveIdParam = (name) =>
  z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, `${name} must be a positive integer`)
    .transform(Number);

export const moviePosterMovieParamSchema = z.object({
  movieId: positiveIdParam('movieId')
});

export const moviePosterPairParamsSchema = z.object({
  movieId: positiveIdParam('movieId'),
  posterId: positiveIdParam('posterId')
});

function detectFormatFromMagicBytes(buffer) {
  if (
    buffer.length >= 3 &&
    buffer[0] === 0xff &&
    buffer[1] === 0xd8 &&
    buffer[2] === 0xff
  ) {
    return 'JPEG';
  }

  if (buffer.length >= 8 && buffer.subarray(0, 8).equals(PNG_SIGNATURE)) {
    return 'PNG';
  }

  return null;
}

function validateAndParsePng(buffer) {
  if (buffer.length < 33) {
    throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
  }

  const ihdrLength = buffer.readUInt32BE(8);
  const ihdrType = buffer.subarray(12, 16).toString('ascii');
  if (ihdrType !== 'IHDR' || ihdrLength !== 13) {
    throw new ValidationError('Failed to decode image metadata; invalid or corrupted PNG header');
  }

  const width = buffer.readUInt32BE(16);
  const height = buffer.readUInt32BE(20);
  if (width <= 0 || height <= 0) {
    throw new ValidationError('Image dimensions must be positive non-zero integers');
  }
  if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
    throw new ValidationError(
      `Image dimensions (${width}x${height}) exceed maximum allowed limit of ${MAX_DIMENSION}x${MAX_DIMENSION} pixels`
    );
  }

  let offset = 8;
  let hasIdat = false;
  let hasIend = false;

  while (offset + 12 <= buffer.length) {
    const chunkLen = buffer.readUInt32BE(offset);
    const chunkType = buffer.subarray(offset + 4, offset + 8).toString('ascii');
    const nextOffset = offset + 12 + chunkLen;
    if (nextOffset > buffer.length) {
      throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
    }
    if (chunkType === 'IDAT') hasIdat = true;
    if (chunkType === 'IEND') {
      hasIend = true;
      break;
    }
    offset = nextOffset;
  }

  if (!hasIdat || !hasIend) {
    throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
  }

  return { width, height };
}

function validateAndParseJpeg(buffer) {
  let offset = 2;
  let width = 0;
  let height = 0;
  let foundSof = false;
  let foundSos = false;

  while (offset + 1 < buffer.length) {
    if (buffer[offset] !== 0xff) {
      throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
    }

    while (offset < buffer.length && buffer[offset] === 0xff) {
      offset += 1;
    }
    if (offset >= buffer.length) {
      break;
    }

    const marker = buffer[offset];
    offset += 1;

    if (marker === 0xd9) {
      break;
    }
    if (marker === 0x01 || (marker >= 0xd0 && marker <= 0xd7) || marker === 0xd8 || marker === 0x00) {
      continue;
    }

    if (offset + 2 > buffer.length) {
      throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
    }

    const segLength = buffer.readUInt16BE(offset);
    if (segLength < 2 || offset + segLength > buffer.length) {
      throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
    }

    if (JPEG_SOF_MARKERS.has(marker)) {
      if (segLength < 7) {
        throw new ValidationError('Failed to decode image metadata; invalid or corrupted JPEG header');
      }
      height = buffer.readUInt16BE(offset + 3);
      width = buffer.readUInt16BE(offset + 5);
      foundSof = true;
    } else if (marker === 0xda) {
      foundSos = true;
      break;
    }

    offset += segLength;
  }

  if (!foundSof || !foundSos) {
    throw new ValidationError('Failed to decode image metadata; invalid or corrupted image');
  }

  if (width <= 0 || height <= 0) {
    throw new ValidationError('Image dimensions must be positive non-zero integers');
  }

  if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
    throw new ValidationError(
      `Image dimensions (${width}x${height}) exceed maximum allowed limit of ${MAX_DIMENSION}x${MAX_DIMENSION} pixels`
    );
  }

  const hasEoi = buffer.length >= 2 && buffer[buffer.length - 2] === 0xff && buffer[buffer.length - 1] === 0xd9;
  if (!hasEoi) {
    throw new ValidationError('Failed to decode image data; file appears corrupt or truncated');
  }

  return { width, height };
}

export function validateUploadedPosterImage(file) {
  if (!file || !Buffer.isBuffer(file.buffer) || file.buffer.length === 0) {
    throw new ValidationError('Image file must not be empty');
  }

  const size = typeof file.size === 'number' ? file.size : file.buffer.length;
  if (size > MAX_FILE_SIZE_BYTES || file.buffer.length > MAX_FILE_SIZE_BYTES) {
    throw new ValidationError('Image file size exceeds maximum allowed limit of 5 MB');
  }

  const rawMime = typeof file.mimetype === 'string' ? file.mimetype.split(';')[0].trim().toLowerCase() : '';
  if (rawMime && !ALLOWED_MIME_MAP[rawMime]) {
    throw new ValidationError('Unsupported image format. Only JPEG and PNG image files are allowed');
  }

  if (file.buffer.length < 8) {
    throw new ValidationError('Image file is too small to contain valid image headers');
  }

  const detectedFormat = detectFormatFromMagicBytes(file.buffer);
  if (!detectedFormat) {
    throw new ValidationError('Unsupported image format. Only JPEG and PNG image files are allowed');
  }

  if (rawMime && ALLOWED_MIME_MAP[rawMime] !== detectedFormat) {
    throw new ValidationError('Unsupported image format. Declared MIME type does not match image content');
  }

  const { width, height } =
    detectedFormat === 'PNG' ? validateAndParsePng(file.buffer) : validateAndParseJpeg(file.buffer);

  return {
    format: detectedFormat,
    width,
    height,
    bytes: file.buffer.length
  };
}
