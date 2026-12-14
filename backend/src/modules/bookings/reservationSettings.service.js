import { ReservationSettings } from './reservationSettings.model.js';

const SINGLETON_ID = 1;
const DEFAULT_HOLD_DURATION_SECONDS = 600;
const DEFAULT_PAYMENT_DEADLINE_SECONDS = 600;

function toSettingsResponse(doc) {
  return {
    holdDurationSeconds: doc.holdDurationSeconds,
    paymentDeadlineSeconds: doc.paymentDeadlineSeconds,
    updatedAt: doc.updatedAt ? new Date(doc.updatedAt).toISOString() : null,
    updatedByUserId: doc.updatedByUserId ?? null
  };
}

export async function ensureSingletonReservationSettings() {
  const existing = await ReservationSettings.findOne({ settingsId: SINGLETON_ID }).lean();
  if (existing) {
    return existing;
  }

  try {
    const seeded = await ReservationSettings.findOneAndUpdate(
      { settingsId: SINGLETON_ID },
      {
        $setOnInsert: {
          settingsId: SINGLETON_ID,
          holdDurationSeconds: DEFAULT_HOLD_DURATION_SECONDS,
          paymentDeadlineSeconds: DEFAULT_PAYMENT_DEADLINE_SECONDS,
          updatedAt: new Date(),
          updatedByUserId: null
        }
      },
      { upsert: true, new: true }
    ).lean();
    return seeded;
  } catch (err) {
    if (err?.code === 11000) {
      return ReservationSettings.findOne({ settingsId: SINGLETON_ID }).lean();
    }
    throw err;
  }
}

export async function getReservationSettings() {
  const doc = await ensureSingletonReservationSettings();
  return toSettingsResponse(doc);
}

export async function updateReservationSettings(
  { holdDurationSeconds, paymentDeadlineSeconds },
  adminUserId
) {
  await ensureSingletonReservationSettings();
  const updated = await ReservationSettings.findOneAndUpdate(
    { settingsId: SINGLETON_ID },
    {
      $set: {
        holdDurationSeconds,
        paymentDeadlineSeconds,
        updatedAt: new Date(),
        updatedByUserId: adminUserId
      }
    },
    { new: true }
  ).lean();

  return toSettingsResponse(updated);
}

export async function getHoldDurationSeconds() {
  try {
    const doc = await ensureSingletonReservationSettings();
    if (doc && Number.isInteger(doc.holdDurationSeconds) && doc.holdDurationSeconds > 0) {
      return doc.holdDurationSeconds;
    }
  } catch {
    // Fall back to default when database is unavailable
  }
  return DEFAULT_HOLD_DURATION_SECONDS;
}

export async function getPaymentDeadlineSecondsFromSettings() {
  try {
    const doc = await ensureSingletonReservationSettings();
    if (doc && Number.isInteger(doc.paymentDeadlineSeconds) && doc.paymentDeadlineSeconds > 0) {
      return doc.paymentDeadlineSeconds;
    }
  } catch {
    // Fall back to default when database is unavailable
  }
  return DEFAULT_PAYMENT_DEADLINE_SECONDS;
}
