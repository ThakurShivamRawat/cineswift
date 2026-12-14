import multer from 'multer';
import { ErrorCode } from './errorCodes.js';
import { AppError } from './appError.js';

export function formatErrorResponse(code, message, details = null) {
  const payload = {
    code,
    message,
    timestamp: new Date().toISOString()
  };
  if (Array.isArray(details) && details.length > 0) {
    payload.details = details;
  }
  return payload;
}

export function notFoundHandler(req, res) {
  res.status(404).json(
    formatErrorResponse(ErrorCode.RESOURCE_NOT_FOUND, `No endpoint found for ${req.method} ${req.originalUrl}`)
  );
}

export function createErrorHandler(logger) {
  return (err, req, res, _next) => {
    if (err instanceof multer.MulterError) {
      const message =
        err.code === 'LIMIT_FILE_SIZE'
          ? 'File size exceeds maximum allowed upload limit'
          : err.message;
      return res.status(400).json(formatErrorResponse(ErrorCode.VALIDATION_ERROR, message));
    }

    // Handle oversized JSON/urlencoded request bodies
    if (err.type === 'entity.too.large' || err.status === 413) {
      return res.status(413).json(
        formatErrorResponse(ErrorCode.VALIDATION_ERROR, 'Request payload exceeds maximum allowed size')
      );
    }

    // Handle malformed JSON request bodies (matches HttpMessageNotReadableException)
    if (err instanceof SyntaxError && err.status === 400 && 'body' in err) {
      return res.status(400).json(
        formatErrorResponse(ErrorCode.MALFORMED_REQUEST, 'Malformed JSON request body')
      );
    }

    if (err instanceof AppError) {
      return res.status(err.status).json(
        formatErrorResponse(err.code, err.message, err.details)
      );
    }

    // Mongo duplicate key fallback
    if (err?.code === 11000 && err?.keyPattern?.userEmail) {
      return res.status(409).json(
        formatErrorResponse(ErrorCode.USER_EMAIL_ALREADY_EXISTS, 'An account with this email already exists')
      );
    }

    if (logger) {
      logger.error({ requestId: req.id, err: err.message }, 'Unhandled internal error');
    }

    return res.status(500).json(
      formatErrorResponse(ErrorCode.INTERNAL_SERVER_ERROR, 'An unexpected internal error occurred')
    );
  };
}
