import { z } from 'zod';

const positiveIntegerField = (nullMsg, posMsg, typeMsg) =>
  z
    .number({
      required_error: nullMsg,
      invalid_type_error: typeMsg
    })
    .int(typeMsg)
    .min(1, posMsg);

export const updateReservationSettingsSchema = z.object({
  holdDurationSeconds: positiveIntegerField(
    'Hold duration must not be null',
    'Hold duration must be positive',
    'Hold duration must be a positive integer'
  ),
  paymentDeadlineSeconds: positiveIntegerField(
    'Payment deadline must not be null',
    'Payment deadline must be positive',
    'Payment deadline must be a positive integer'
  )
});
