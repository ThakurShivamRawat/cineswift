import { z } from 'zod';

const positiveDimension = (label, minMessage) =>
  z
    .number({ required_error: `${label} is required`, invalid_type_error: `${label} must be an integer` })
    .int(`${label} must be an integer`)
    .min(1, minMessage);

const auditoriumBodyFields = {
  auditoriumName: z
    .string({
      required_error: 'Auditorium name is required',
      invalid_type_error: 'Auditorium name is required'
    })
    .trim()
    .min(1, 'Auditorium name is required'),
  rows: positiveDimension('Number of rows', 'Auditorium must have at least 1 row'),
  columns: positiveDimension('Number of columns', 'Auditorium must have at least 1 column')
};

export const createAuditoriumSchema = z.object(auditoriumBodyFields);

export const updateAuditoriumSchema = z.object(auditoriumBodyFields);

export const auditoriumIdParamSchema = z.object({
  auditoriumId: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'auditoriumId must be a positive integer')
    .transform(Number)
});
