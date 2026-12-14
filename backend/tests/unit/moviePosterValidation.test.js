import zlib from 'node:zlib';
import { describe, expect, it } from 'vitest';
import {
  moviePosterMovieParamSchema,
  moviePosterPairParamsSchema,
  validateUploadedPosterImage
} from '../../src/modules/movies/moviePoster.validation.js';

function crc32(buf) {
  let crc = 0xffffffff;
  for (let i = 0; i < buf.length; i += 1) {
    crc ^= buf[i];
    for (let j = 0; j < 8; j += 1) {
      crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0);
    }
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcInput = Buffer.concat([typeBuf, data]);
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(crcInput), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function createValidPng(width = 200, height = 300) {
  const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 2; // RGB
  const idat = zlib.deflateSync(Buffer.from([0, 255, 0, 0]));
  return Buffer.concat([
    signature,
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0))
  ]);
}

function createValidJpeg(width = 400, height = 600) {
  const sof0 = Buffer.alloc(19);
  sof0[0] = 0xff;
  sof0[1] = 0xc0;
  sof0.writeUInt16BE(17, 2); // length = 8 + 3*3
  sof0[4] = 8; // precision
  sof0.writeUInt16BE(height, 5);
  sof0.writeUInt16BE(width, 7);
  sof0[9] = 3; // components
  sof0.set([1, 0x11, 0, 2, 0x11, 0, 3, 0x11, 0], 10);

  return Buffer.concat([
    Buffer.from([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10]), // SOI + APP0
    Buffer.from('JFIF\0\x01\x01\x00\x00\x01\x00\x01\x00\x00', 'latin1'),
    sof0,
    Buffer.from([0xff, 0xda, 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3f, 0x00]), // SOS
    Buffer.from([0x00, 0xff, 0xd9]) // scan byte + EOI
  ]);
}

describe('Movie Poster File & Param Validation', () => {
  it('validates positive integer movieId and posterId path params', () => {
    expect(moviePosterMovieParamSchema.parse({ movieId: '4' })).toEqual({ movieId: 4 });
    expect(moviePosterMovieParamSchema.safeParse({ movieId: '0' }).success).toBe(false);

    expect(moviePosterPairParamsSchema.parse({ movieId: '4', posterId: '12' })).toEqual({
      movieId: 4,
      posterId: 12
    });
    expect(moviePosterPairParamsSchema.safeParse({ movieId: '4', posterId: 'bad' }).success).toBe(false);
  });

  it('accepts valid JPEG and PNG buffers and extracts dimensions/metadata', () => {
    const pngBuf = createValidPng(150, 300);
    const pngMeta = validateUploadedPosterImage({
      buffer: pngBuf,
      mimetype: 'image/png',
      size: pngBuf.length
    });
    expect(pngMeta).toEqual({
      format: 'PNG',
      width: 150,
      height: 300,
      bytes: pngBuf.length
    });

    const jpgBuf = createValidJpeg(400, 600);
    const jpgMeta = validateUploadedPosterImage({
      buffer: jpgBuf,
      mimetype: 'image/jpeg',
      size: jpgBuf.length
    });
    expect(jpgMeta).toEqual({
      format: 'JPEG',
      width: 400,
      height: 600,
      bytes: jpgBuf.length
    });
  });

  it('rejects empty, oversized (>5MB), MIME-disallowed, spoofed, SVG, GIF, truncated, and >10000px files', () => {
    expect(() => validateUploadedPosterImage(null)).toThrow(/must not be empty/);
    expect(() =>
      validateUploadedPosterImage({ buffer: Buffer.alloc(0), mimetype: 'image/jpeg', size: 0 })
    ).toThrow(/must not be empty/);

    const overLimit = 5 * 1024 * 1024 + 1;
    expect(() =>
      validateUploadedPosterImage({
        buffer: Buffer.alloc(overLimit),
        mimetype: 'image/jpeg',
        size: overLimit
      })
    ).toThrow(/5 MB/);

    // Spoofed plain text with image/jpeg MIME
    const textBuf = Buffer.from('Plain text masquerading as JPEG', 'utf8');
    expect(() =>
      validateUploadedPosterImage({ buffer: textBuf, mimetype: 'image/jpeg', size: textBuf.length })
    ).toThrow(/Unsupported image format/);

    // Disallowed MIME (SVG & GIF)
    const svgBuf = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"></svg>', 'utf8');
    expect(() =>
      validateUploadedPosterImage({ buffer: svgBuf, mimetype: 'image/svg+xml', size: svgBuf.length })
    ).toThrow(/Only JPEG and PNG/);

    const gifBuf = Buffer.from('GIF89a\x01\x00\x01\x00\x00\x00\x00;', 'latin1');
    expect(() =>
      validateUploadedPosterImage({ buffer: gifBuf, mimetype: 'image/gif', size: gifBuf.length })
    ).toThrow(/Only JPEG and PNG/);

    // Truncated PNG (missing IDAT/IEND)
    const truncatedPng = createValidPng(100, 100).subarray(0, 35);
    expect(() =>
      validateUploadedPosterImage({ buffer: truncatedPng, mimetype: 'image/png', size: truncatedPng.length })
    ).toThrow(/corrupt|truncated|invalid/i);

    // Oversized dimensions (> 10000 px)
    const hugePng = createValidPng(10001, 200);
    expect(() =>
      validateUploadedPosterImage({ buffer: hugePng, mimetype: 'image/png', size: hugePng.length })
    ).toThrow(/10000/);
  });
});
