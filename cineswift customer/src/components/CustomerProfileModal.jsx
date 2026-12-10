import React, { useState } from 'react';
import {
  X,
  User,
  Phone,
  Lock,
  Calendar,
  Mail,
  ShieldCheck,
  AlertTriangle,
  CheckCircle2,
  KeyRound,
  Trash2,
} from 'lucide-react';

/**
 * CustomerProfileModal
 * Authoritative Customer Self-Profile, Phone Update, Password Change & Self-Deactivation
 */
export default function CustomerProfileModal({
  isOpen,
  onClose,
  currentUser,
  onUpdatePhone,
  onChangePassword,
  onDeactivateAccount,
}) {
  const [phoneNumber, setPhoneNumber] = useState(
    currentUser?.phoneNumber || ''
  );
  const [phoneError, setPhoneError] = useState('');
  const [phoneSuccess, setPhoneSuccess] = useState(false);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordError, setPasswordError] = useState('');

  const [showDeactivateConfirm, setShowDeactivateConfirm] = useState(false);

  if (!isOpen || !currentUser) return null;

  const handlePhoneSubmit = async (e) => {
    e.preventDefault();
    setPhoneError('');
    setPhoneSuccess(false);

    const trimmed = phoneNumber.trim();
    if (!trimmed) {
      setPhoneError('Phone number is required');
      return;
    }

    if (!/^\+?[0-9]{7,15}$/.test(trimmed)) {
      setPhoneError('Invalid phone number (must be 7 to 15 digits, optional + prefix)');
      return;
    }

    try {
      await onUpdatePhone(trimmed);
      setPhoneSuccess(true);
      setTimeout(() => setPhoneSuccess(false), 3000);
    } catch (err) {
      setPhoneError(err.message || 'Failed to update phone number');
    }
  };

  const handlePasswordSubmit = async (e) => {
    e.preventDefault();
    setPasswordError('');

    if (!currentPassword) {
      setPasswordError('Current password is required');
      return;
    }

    if (!newPassword || newPassword.length < 8) {
      setPasswordError('New password must be at least 8 characters');
      return;
    }

    if (newPassword !== confirmPassword) {
      setPasswordError('New passwords do not match');
      return;
    }

    try {
      const success = await onChangePassword(currentPassword, newPassword);
      if (success === false) {
        setPasswordError('Current password does not match our records');
      }
    } catch (err) {
      setPasswordError(err.message || 'Current password does not match our records');
    }
  };

  return (
    <div
      className="fixed inset-0 z-[55] flex items-center justify-center p-4 bg-black/80 backdrop-blur-md overflow-y-auto"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-labelledby="customer-profile-title"
    >
      <div
        className="relative w-full max-w-xl my-8 rounded-3xl bg-slate-900 border border-white/10 shadow-2xl shadow-black/80 p-6 sm:p-8 space-y-6 text-slate-100"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-gradient-to-tr from-rose-500 to-indigo-600 flex items-center justify-center text-white font-bold text-lg shadow-md shadow-rose-500/20">
              <User className="w-5 h-5" />
            </div>
            <div>
              <h2
                id="customer-profile-title"
                className="text-lg sm:text-xl font-black text-white tracking-wide"
              >
                Customer Profile
              </h2>
              <p className="text-xs text-slate-400">
                Manage your CineSwift account credentials and personal details
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close profile modal"
            className="p-2 rounded-xl text-slate-400 hover:text-white hover:bg-white/10 transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* 1. Account Overview */}
        <div className="rounded-2xl bg-white/5 border border-white/10 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-bold uppercase tracking-wider text-slate-400">
              Account Overview
            </h3>
            <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[11px] font-bold bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
              <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
              {currentUser.accountStatus || 'ACTIVE'}
            </span>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
            <div className="space-y-1">
              <span className="text-slate-400">Full Name</span>
              <p className="font-semibold text-white">{currentUser.fullName || 'CineSwift Member'}</p>
            </div>
            <div className="space-y-1">
              <span className="text-slate-400">Account Role</span>
              <p className="font-semibold text-rose-400">{currentUser.role || 'CUSTOMER'}</p>
            </div>
            <div className="space-y-1">
              <span className="text-slate-400 flex items-center gap-1">
                <Mail className="w-3.5 h-3.5 text-slate-400" /> Email Address
              </span>
              <p className="font-semibold text-white break-all">{currentUser.email}</p>
            </div>
            <div className="space-y-1">
              <span className="text-slate-400 flex items-center gap-1">
                <Calendar className="w-3.5 h-3.5 text-slate-400" /> Date of Birth
              </span>
              <p className="font-semibold text-white">{currentUser.dob || 'Not provided'}</p>
            </div>
          </div>
        </div>

        {/* 2. Registered Phone Number (Read-Only when recorded) */}
        <form onSubmit={handlePhoneSubmit} className="rounded-2xl bg-white/5 border border-white/10 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
              <Phone className="w-3.5 h-3.5 text-rose-400" />
              {currentUser.phoneNumber ? 'Registered Phone Number' : 'Add Phone Number'}
            </h3>
            {currentUser.phoneNumber ? (
              <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-bold bg-amber-500/10 text-amber-300 border border-amber-500/20">
                <Lock className="w-3 h-3" /> Registered for SMS & account security
              </span>
            ) : phoneSuccess ? (
              <span className="text-xs font-semibold text-emerald-400 flex items-center gap-1">
                <CheckCircle2 className="w-3.5 h-3.5" /> Saved
              </span>
            ) : null}
          </div>

          {phoneError && (
            <div className="text-xs text-rose-400 bg-rose-500/10 border border-rose-500/20 px-3 py-2 rounded-xl">
              {phoneError}
            </div>
          )}

          <div className="flex flex-col sm:flex-row gap-2">
            <input
              type="tel"
              value={phoneNumber}
              disabled={Boolean(currentUser.phoneNumber)}
              readOnly={Boolean(currentUser.phoneNumber)}
              onChange={(e) => setPhoneNumber(e.target.value)}
              placeholder="+919876543210"
              className={`flex-1 px-3.5 py-2 rounded-xl border text-xs transition-colors ${
                currentUser.phoneNumber
                  ? 'bg-black/60 border-white/5 text-slate-300 cursor-not-allowed select-none'
                  : 'bg-black/40 border-white/15 text-white placeholder-slate-500 focus:outline-none focus:border-rose-500'
              }`}
            />
            {!currentUser.phoneNumber && (
              <button
                type="submit"
                className="px-4 py-2 rounded-xl text-xs font-bold text-white bg-rose-600 hover:bg-rose-500 transition-colors shrink-0 cursor-pointer"
              >
                Save Phone
              </button>
            )}
          </div>
          {currentUser.phoneNumber && (
            <p className="text-[11px] text-slate-500">
              For security reasons, once registered, your mobile number is permanently tied to your CineSwift account and cannot be modified.
            </p>
          )}
        </form>

        {/* 3. Change Password */}
        <form onSubmit={handlePasswordSubmit} className="rounded-2xl bg-white/5 border border-white/10 p-4 space-y-3">
          <h3 className="text-xs font-bold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
            <KeyRound className="w-3.5 h-3.5 text-indigo-400" />
            Change Password
          </h3>
          <p className="text-[11px] text-slate-400">
            Updating your password revokes your current session and requires signing in again.
          </p>

          {passwordError && (
            <div className="text-xs text-rose-400 bg-rose-500/10 border border-rose-500/20 px-3 py-2 rounded-xl">
              {passwordError}
            </div>
          )}

          <div className="space-y-2">
            <input
              type="password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              placeholder="Current Password"
              className="w-full px-3.5 py-2 rounded-xl bg-black/40 border border-white/15 text-white placeholder-slate-500 text-xs focus:outline-none focus:border-indigo-500 transition-colors"
            />
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              <input
                type="password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                placeholder="New Password (min 8 chars)"
                className="w-full px-3.5 py-2 rounded-xl bg-black/40 border border-white/15 text-white placeholder-slate-500 text-xs focus:outline-none focus:border-indigo-500 transition-colors"
              />
              <input
                type="password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                placeholder="Confirm New Password"
                className="w-full px-3.5 py-2 rounded-xl bg-black/40 border border-white/15 text-white placeholder-slate-500 text-xs focus:outline-none focus:border-indigo-500 transition-colors"
              />
            </div>
          </div>

          <div className="flex justify-end">
            <button
              type="submit"
              className="px-4 py-2 rounded-xl text-xs font-bold text-white bg-indigo-600 hover:bg-indigo-500 transition-colors"
            >
              Update Password
            </button>
          </div>
        </form>

        {/* 4. Danger Zone: Self-Deactivate Account */}
        <div className="rounded-2xl bg-rose-500/5 border border-rose-500/20 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <AlertTriangle className="w-4 h-4 text-rose-400" />
              <h3 className="text-xs font-bold uppercase tracking-wider text-rose-400">
                Danger Zone
              </h3>
            </div>
          </div>
          <p className="text-[11px] text-slate-400">
            Deactivating your account disables all active login sessions and locks this email address.
          </p>

          {!showDeactivateConfirm ? (
            <button
              type="button"
              onClick={() => setShowDeactivateConfirm(true)}
              className="px-3.5 py-2 rounded-xl text-xs font-bold text-rose-300 hover:text-white bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 transition-all flex items-center gap-1.5 cursor-pointer"
            >
              <Trash2 className="w-3.5 h-3.5" />
              Deactivate My Account
            </button>
          ) : (
            <div className="p-3 rounded-xl bg-rose-500/15 border border-rose-500/30 space-y-2">
              <p className="text-xs font-semibold text-rose-200">
                Are you sure you want to permanently deactivate your account?
              </p>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={onDeactivateAccount}
                  className="px-3 py-1.5 rounded-lg text-xs font-bold text-white bg-rose-600 hover:bg-rose-700 transition-colors"
                >
                  Confirm Deactivation
                </button>
                <button
                  type="button"
                  onClick={() => setShowDeactivateConfirm(false)}
                  className="px-3 py-1.5 rounded-lg text-xs font-medium text-slate-300 hover:text-white bg-white/5 hover:bg-white/10 transition-colors"
                >
                  Cancel
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
