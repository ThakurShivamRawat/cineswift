import {
  getReservationSettings,
  updateReservationSettings
} from './reservationSettings.service.js';

export function createReservationSettingsController() {
  async function getSettings(_req, res, next) {
    try {
      const response = await getReservationSettings();
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  async function updateSettings(req, res, next) {
    try {
      const response = await updateReservationSettings(req.body, req.user.userId);
      return res.status(200).json(response);
    } catch (err) {
      return next(err);
    }
  }

  return {
    getSettings,
    updateSettings
  };
}
