import { ValidationError } from '../errors/appError.js';

function runValidation(schema, target, req, assignKey, next) {
  const parsed = schema.safeParse(target ?? {});
  if (!parsed.success) {
    const details = parsed.error.issues.map((issue) => issue.message);
    const message = details.length > 0 ? details[0] : 'Validation failed';
    return next(new ValidationError(message, details));
  }
  req[assignKey] = parsed.data;
  return next();
}

export function validateBody(schema) {
  return (req, _res, next) => runValidation(schema, req.body, req, 'body', next);
}

export function validateQuery(schema) {
  return (req, _res, next) => runValidation(schema, req.query, req, 'query', next);
}

export function validateParams(schema) {
  return (req, _res, next) => runValidation(schema, req.params, req, 'params', next);
}
