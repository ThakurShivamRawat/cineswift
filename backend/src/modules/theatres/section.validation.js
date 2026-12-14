import { z } from 'zod';

const sectionBodyFields = {
  sectionName: z
    .string({
      required_error: 'Section name is required',
      invalid_type_error: 'Section name is required'
    })
    .trim()
    .min(1, 'Section name is required')
    .transform((val) => val.toUpperCase())
};

export const createSectionSchema = z.object(sectionBodyFields);

export const updateSectionSchema = z.object(sectionBodyFields);

export const sectionIdParamSchema = z.object({
  sectionId: z
    .string()
    .trim()
    .regex(/^[1-9]\d*$/, 'sectionId must be a positive integer')
    .transform(Number)
});
