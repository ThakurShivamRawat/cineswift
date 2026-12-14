import { z } from 'zod';

const seatBodyFields = {
  rowName: z
    .string({
      required_error: 'Row name is required',
      invalid_type_error: 'Row name is required'
    })
    .trim()
    .min(1, 'Row name is required'),
  seatPosition: z
    .number({
      required_error: 'Seat position is required',
      invalid_type_error: 'Seat position must be an integer'
    })
    .int('Seat position must be an integer')
    .min(1, 'Seat position must be at least 1'),
  gridRow: z
    .number({
      required_error: 'Grid row is required',
      invalid_type_error: 'Grid row must be an integer'
    })
    .int('Grid row must be an integer')
    .min(0, 'Grid row must be non-negative'),
  gridCol: z
    .number({
      required_error: 'Grid column is required',
      invalid_type_error: 'Grid column must be an integer'
    })
    .int('Grid column must be an integer')
    .min(0, 'Grid column must be non-negative')
};

export const createSeatSchema = z.object(seatBodyFields);

export const updateSeatSchema = z.object(seatBodyFields);

export const seatIdParamSchema = z.object({
  seatId: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'seatId must be a positive integer')
    .transform(Number)
});
