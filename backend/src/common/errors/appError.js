import { ErrorCode } from './errorCodes.js';

export class AppError extends Error {
  constructor(status, code, message, details = null) {
    super(message);
    this.name = this.constructor.name;
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

export class InvalidCredentialsError extends AppError {
  constructor(message = 'Invalid email or password') {
    super(401, ErrorCode.AUTH_INVALID_CREDENTIALS, message);
  }
}

export class UnauthorizedError extends AppError {
  constructor(message = 'Full authentication is required to access this resource') {
    super(401, ErrorCode.AUTH_UNAUTHORIZED, message);
  }
}

export class ForbiddenError extends AppError {
  constructor(message = 'Access is denied') {
    super(403, ErrorCode.ACCESS_DENIED, message);
  }
}

export class DuplicateEmailError extends AppError {
  constructor(message = 'An account with this email already exists') {
    super(409, ErrorCode.USER_EMAIL_ALREADY_EXISTS, message);
  }
}

export class ConflictError extends AppError {
  constructor(message = 'Resource conflict') {
    super(409, ErrorCode.CONFLICT, message);
  }
}

export class NotFoundError extends AppError {
  constructor(message = 'Resource not found') {
    super(404, ErrorCode.RESOURCE_NOT_FOUND, message);
  }
}

export class ValidationError extends AppError {
  constructor(message = 'Validation failed', details = []) {
    super(400, ErrorCode.VALIDATION_ERROR, message, details);
  }
}

export class ServiceUnavailableError extends AppError {
  constructor(message = 'Service unavailable') {
    super(503, ErrorCode.SERVICE_UNAVAILABLE, message);
  }
}

export class BadGatewayError extends AppError {
  constructor(message = 'Upstream service failure') {
    super(502, ErrorCode.BAD_GATEWAY, message);
  }
}
