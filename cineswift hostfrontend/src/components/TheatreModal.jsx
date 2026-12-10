import React, { useState, useEffect } from 'react';
import { Building2, X, Plus, Save, MapPin, Compass } from 'lucide-react';

export default function TheatreModal({
  isOpen,
  mode = 'create', // 'create' | 'edit'
  theatreData = null,
  onClose,
  onSubmit,
  showToast,
}) {
  const [formData, setFormData] = useState({
    theatreName: '',
    addressLine: '',
    locality: '',
    city: '',
    state: '',
    pincode: '',
    theatreLatitude: 26.2183,
    theatreLongitude: 78.1828,
  });

  const [errors, setErrors] = useState({});

  useEffect(() => {
    if (theatreData && mode === 'edit') {
      setFormData({
        theatreName: theatreData.theatreName || theatreData.name || '',
        addressLine: theatreData.addressLine || theatreData.address || '',
        locality: theatreData.locality || 'Central Commercial District',
        city: theatreData.city || 'Gwalior',
        state: theatreData.state || 'Madhya Pradesh',
        pincode: theatreData.pincode || '474001',
        theatreLatitude: theatreData.theatreLatitude !== undefined ? theatreData.theatreLatitude : 26.2183,
        theatreLongitude: theatreData.theatreLongitude !== undefined ? theatreData.theatreLongitude : 78.1828,
      });
    } else {
      setFormData({
        theatreName: '',
        addressLine: '',
        locality: '',
        city: 'Gwalior',
        state: 'Madhya Pradesh',
        pincode: '474001',
        theatreLatitude: 26.2183,
        theatreLongitude: 78.1828,
      });
    }
    setErrors({});
  }, [theatreData, mode, isOpen]);

  if (!isOpen) return null;

  const validate = () => {
    const errs = {};
    if (!formData.theatreName.trim()) errs.theatreName = 'Theatre name is required';
    if (!formData.addressLine.trim()) errs.addressLine = 'Address line is required';
    if (!formData.locality.trim()) errs.locality = 'Locality is required';
    if (!formData.city.trim()) errs.city = 'City is required';
    if (!formData.state.trim()) errs.state = 'State is required';

    const cleanPincode = (formData.pincode || '').toString().trim();
    if (!cleanPincode) {
      errs.pincode = 'Pincode is required';
    } else if (!/^[1-9][0-9]{5}$/.test(cleanPincode)) {
      errs.pincode = 'Pincode must be exactly 6 digits';
    }

    const lat = Number(formData.theatreLatitude);
    if (isNaN(lat) || lat < -90 || lat > 90) {
      errs.theatreLatitude = 'Latitude must be between -90 and 90';
    }

    const lng = Number(formData.theatreLongitude);
    if (isNaN(lng) || lng < -180 || lng > 180) {
      errs.theatreLongitude = 'Longitude must be between -180 and 180';
    }

    setErrors(errs);
    return Object.keys(errs).length === 0;
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!validate()) return;

    onSubmit({
      theatreName: formData.theatreName.trim(),
      addressLine: formData.addressLine.trim(),
      locality: formData.locality.trim(),
      city: formData.city.trim(),
      state: formData.state.trim(),
      pincode: formData.pincode.toString().trim(),
      theatreLatitude: Number(formData.theatreLatitude),
      theatreLongitude: Number(formData.theatreLongitude),
    });

    onClose();
  };

  return (
    <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
      <div className="w-full max-w-lg bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-5 max-h-[90vh] overflow-y-auto">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-3">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-gradient-to-tr from-emerald-500 to-indigo-600 flex items-center justify-center text-white shadow-md shadow-emerald-500/20">
              <Building2 className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-white">
                {mode === 'edit' ? 'Edit Theatre Details' : 'Register New Multiplex Property'}
              </h3>
              <p className="text-[11px] text-slate-400">
                Enter complete branch address, locality, and geo-coordinates
              </p>
            </div>
          </div>
          <button
            type="button"
            id="btn-close-theatre-modal"
            onClick={onClose}
            aria-label="Close"
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* 8-Field Form */}
        <form onSubmit={handleSubmit} className="space-y-3.5 text-xs">
          {/* Field 1: theatreName */}
          <div>
            <label htmlFor="input-theatre-name" className="text-slate-300 font-semibold block mb-1">
              Theatre / Multiplex Name <span className="text-rose-400">*</span>
            </label>
            <input
              type="text"
              id="input-theatre-name"
              value={formData.theatreName}
              onChange={(e) => {
                setFormData({ ...formData, theatreName: e.target.value });
                if (errors.theatreName) setErrors({ ...errors, theatreName: null });
              }}
              placeholder="e.g. Fun Cinemas DB City"
              className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-medium focus:outline-none transition-colors"
            />
            {errors.theatreName && <p className="text-[11px] text-rose-400 mt-1">{errors.theatreName}</p>}
          </div>

          {/* Field 2: addressLine */}
          <div>
            <label htmlFor="input-address-line" className="text-slate-300 font-semibold block mb-1">
              Address Line <span className="text-rose-400">*</span>
            </label>
            <input
              type="text"
              id="input-address-line"
              value={formData.addressLine}
              onChange={(e) => {
                setFormData({ ...formData, addressLine: e.target.value });
                if (errors.addressLine) setErrors({ ...errors, addressLine: null });
              }}
              placeholder="e.g. 4th Floor, DB City Mall, MG Road"
              className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-medium focus:outline-none transition-colors"
            />
            {errors.addressLine && <p className="text-[11px] text-rose-400 mt-1">{errors.addressLine}</p>}
          </div>

          {/* Fields 3 & 4: locality & city */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label htmlFor="input-locality" className="text-slate-300 font-semibold block mb-1">
                Locality <span className="text-rose-400">*</span>
              </label>
              <input
                type="text"
                id="input-locality"
                value={formData.locality}
                onChange={(e) => {
                  setFormData({ ...formData, locality: e.target.value });
                  if (errors.locality) setErrors({ ...errors, locality: null });
                }}
                placeholder="e.g. Race Course Road"
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-medium focus:outline-none transition-colors"
              />
              {errors.locality && <p className="text-[11px] text-rose-400 mt-1">{errors.locality}</p>}
            </div>

            <div>
              <label htmlFor="input-city" className="text-slate-300 font-semibold block mb-1">
                City <span className="text-rose-400">*</span>
              </label>
              <input
                type="text"
                id="input-city"
                value={formData.city}
                onChange={(e) => {
                  setFormData({ ...formData, city: e.target.value });
                  if (errors.city) setErrors({ ...errors, city: null });
                }}
                placeholder="e.g. Gwalior"
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-medium focus:outline-none transition-colors"
              />
              {errors.city && <p className="text-[11px] text-rose-400 mt-1">{errors.city}</p>}
            </div>
          </div>

          {/* Fields 5 & 6: state & pincode */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label htmlFor="input-state" className="text-slate-300 font-semibold block mb-1">
                State <span className="text-rose-400">*</span>
              </label>
              <input
                type="text"
                id="input-state"
                value={formData.state}
                onChange={(e) => {
                  setFormData({ ...formData, state: e.target.value });
                  if (errors.state) setErrors({ ...errors, state: null });
                }}
                placeholder="e.g. Madhya Pradesh"
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-medium focus:outline-none transition-colors"
              />
              {errors.state && <p className="text-[11px] text-rose-400 mt-1">{errors.state}</p>}
            </div>

            <div>
              <label htmlFor="input-pincode" className="text-slate-300 font-semibold block mb-1">
                Pincode (6 digits) <span className="text-rose-400">*</span>
              </label>
              <input
                type="text"
                id="input-pincode"
                maxLength={6}
                value={formData.pincode}
                onChange={(e) => {
                  setFormData({ ...formData, pincode: e.target.value });
                  if (errors.pincode) setErrors({ ...errors, pincode: null });
                }}
                placeholder="e.g. 474001"
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-medium focus:outline-none transition-colors font-mono"
              />
              {errors.pincode && <p className="text-[11px] text-rose-400 mt-1">{errors.pincode}</p>}
            </div>
          </div>

          {/* Fields 7 & 8: theatreLatitude & theatreLongitude */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label htmlFor="input-latitude" className="text-slate-300 font-semibold block mb-1 flex items-center gap-1">
                <Compass className="w-3.5 h-3.5 text-indigo-400" />
                <span>Latitude (-90 to 90) <span className="text-rose-400">*</span></span>
              </label>
              <input
                type="number"
                step="0.0001"
                id="input-latitude"
                value={formData.theatreLatitude}
                onChange={(e) => {
                  setFormData({ ...formData, theatreLatitude: e.target.value });
                  if (errors.theatreLatitude) setErrors({ ...errors, theatreLatitude: null });
                }}
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-mono focus:outline-none transition-colors"
              />
              {errors.theatreLatitude && <p className="text-[11px] text-rose-400 mt-1">{errors.theatreLatitude}</p>}
            </div>

            <div>
              <label htmlFor="input-longitude" className="text-slate-300 font-semibold block mb-1 flex items-center gap-1">
                <Compass className="w-3.5 h-3.5 text-indigo-400" />
                <span>Longitude (-180 to 180) <span className="text-rose-400">*</span></span>
              </label>
              <input
                type="number"
                step="0.0001"
                id="input-longitude"
                value={formData.theatreLongitude}
                onChange={(e) => {
                  setFormData({ ...formData, theatreLongitude: e.target.value });
                  if (errors.theatreLongitude) setErrors({ ...errors, theatreLongitude: null });
                }}
                className="w-full px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-white font-mono focus:outline-none transition-colors"
              />
              {errors.theatreLongitude && <p className="text-[11px] text-rose-400 mt-1">{errors.theatreLongitude}</p>}
            </div>
          </div>

          {/* Actions */}
          <div className="flex items-center justify-end gap-3 pt-3 border-t border-white/10">
            <button
              type="button"
              id="btn-cancel-theatre-modal"
              onClick={onClose}
              className="px-4 py-2 rounded-xl text-slate-400 hover:text-white hover:bg-white/5 text-xs font-semibold transition-colors cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="submit"
              id="btn-confirm-theatre-submit"
              className="px-5 py-2 rounded-xl bg-gradient-to-r from-emerald-500 to-teal-600 hover:from-emerald-400 hover:to-teal-500 text-white font-bold text-xs shadow-lg shadow-emerald-500/20 transition-all cursor-pointer flex items-center gap-1.5"
            >
              {mode === 'edit' ? <Save className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
              <span>{mode === 'edit' ? 'Save Theatre Changes' : 'Register Multiplex Property'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
