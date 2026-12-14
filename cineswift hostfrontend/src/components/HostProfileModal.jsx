import React, { useState } from 'react';
import {
  User,
  X,
  Mail,
  Calendar,
  Phone,
  Shield,
  KeyRound,
  AlertTriangle,
  Lock,
  Save,
  CheckCircle,
} from 'lucide-react';

export default function HostProfileModal({
  isOpen,
  onClose,
  currentHost,
  onUpdatePhoneNumber,
  onChangePassword,
  onDeactivateAccount,
  showToast,
}) {
  const [phoneNumber, setPhoneNumber] = useState(currentHost?.phoneNumber || '');
  const [phoneError, setPhoneError] = useState(null);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [passwordError, setPasswordError] = useState(null);

  const [confirmDeactivate, setConfirmDeactivate] = useState(false);

  if (!isOpen || !currentHost) return null;

  const phoneRegex = /^\+?[0-9]{7,15}$/;

  const handlePhoneSubmit = async (e) => {
    e.preventDefault();
    const cleanPhone = (phoneNumber || '').trim();
    if (!cleanPhone) {
      setPhoneError('Phone number is required');
      return;
    }
    if (!phoneRegex.test(cleanPhone)) {
      setPhoneError('Invalid phone number format (must be 7–15 digits, optional + prefix)');
      return;
    }
    setPhoneError(null);
    try {
      await onUpdatePhoneNumber(cleanPhone);
      showToast('Phone number updated successfully', 'success');
    } catch (err) {
      setPhoneError(err.message || 'Failed to update phone number');
    }
  };

  const handlePasswordSubmit = async (e) => {
    e.preventDefault();
    if (!currentPassword) {
      setPasswordError('Current password is required');
      return;
    }
    if (!newPassword || newPassword.length < 8) {
      setPasswordError('New password must be at least 8 characters');
      return;
    }
    setPasswordError(null);
    try {
      const success = await onChangePassword(currentPassword, newPassword);
      if (!success) {
        setPasswordError('Current password is incorrect');
      }
    } catch (err) {
      setPasswordError(err.message || 'Current password is incorrect');
    }
  };

  const handleDeactivate = async () => {
    await onDeactivateAccount();
  };

  const userId = currentHost.userId || `usr-host-${(currentHost.email || 'partner').split('@')[0]}`;
  const dob = currentHost.dob || '1995-05-15';
  const role = currentHost.role || 'HOST';
  const accountStatus = currentHost.accountStatus || 'ACTIVE';

  return (
    <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in">
      <div className="w-full max-w-xl bg-[#0F1420] border border-white/15 rounded-3xl p-6 shadow-2xl space-y-6 max-h-[90vh] overflow-y-auto">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-gradient-to-tr from-emerald-500 to-indigo-600 flex items-center justify-center text-white shadow-md shadow-emerald-500/20">
              <User className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-white">Host Partner Profile</h2>
              <p className="text-xs text-slate-400">
                User details, contact settings &amp; security credentials
              </p>
            </div>
          </div>
          <button
            type="button"
            id="btn-close-profile-modal"
            onClick={onClose}
            aria-label="Close"
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-white/10 transition-colors cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Section 1: User Profile Details */}
        <div className="p-4 rounded-2xl bg-[#0A0D14] border border-white/5 space-y-3">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-slate-300 uppercase tracking-wider">
              Host Profile Overview
            </span>
            <div className="flex items-center gap-2">
              <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-indigo-500/15 text-indigo-300 border border-indigo-500/30">
                ROLE: {role}
              </span>
              <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
                STATUS: {accountStatus}
              </span>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs pt-1">
            <div>
              <span className="text-[10px] text-slate-400 block">User Identifier</span>
              <span className="font-mono text-slate-200 font-semibold">{userId}</span>
            </div>
            <div>
              <span className="text-[10px] text-slate-400 block">Full Name</span>
              <span className="text-white font-bold">{currentHost.fullName}</span>
            </div>
            <div>
              <span className="text-[10px] text-slate-400 block">Email Address</span>
              <span className="text-slate-200 font-medium">{currentHost.email}</span>
            </div>
            <div>
              <span className="text-[10px] text-slate-400 block">Date of Birth</span>
              <span className="text-slate-200 font-medium">{dob}</span>
            </div>
          </div>
        </div>

        {/* Section 2: Update Phone Number (PATCH /api/users/me/phone-number) */}
        <form onSubmit={handlePhoneSubmit} className="space-y-3">
          <div className="flex items-center justify-between">
            <label htmlFor="input-profile-phone" className="text-xs font-bold text-slate-200 flex items-center gap-1.5">
              <Phone className="w-3.5 h-3.5 text-emerald-400" />
              <span>Contact Phone Number</span>
            </label>
            <span className="text-[10px] text-slate-400">7–15 digits (E.164 compliant)</span>
          </div>
          <div className="flex gap-2">
            <input
              type="tel"
              id="input-profile-phone"
              value={phoneNumber}
              onChange={(e) => {
                setPhoneNumber(e.target.value);
                if (phoneError) setPhoneError(null);
              }}
              placeholder="e.g. +919876543210"
              className="flex-1 px-3 py-2 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-xs text-white placeholder-slate-500 focus:outline-none transition-colors"
            />
            <button
              type="submit"
              id="btn-update-phone"
              className="px-4 py-2 bg-emerald-500 hover:bg-emerald-400 text-white font-bold text-xs rounded-xl shadow-md shadow-emerald-500/20 transition-all cursor-pointer flex items-center gap-1.5"
            >
              <Save className="w-3.5 h-3.5" />
              <span>Update Phone</span>
            </button>
          </div>
          {phoneError && (
            <p className="text-[11px] text-rose-400">{phoneError}</p>
          )}
        </form>

        {/* Section 3: Change Password (PUT /api/auth/password) */}
        <form onSubmit={handlePasswordSubmit} className="p-4 rounded-2xl bg-[#0A0D14] border border-white/5 space-y-3">
          <div className="flex items-center gap-2">
            <KeyRound className="w-4 h-4 text-indigo-400" />
            <h3 className="text-xs font-bold text-white">Change Security Password</h3>
          </div>
          <p className="text-[11px] text-slate-400">
            Updating password revokes active tokens and requires re-authentication.
          </p>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 pt-1">
            <div>
              <label htmlFor="input-current-password" className="text-[11px] text-slate-300 block mb-1">
                Current Password <span className="text-rose-400">*</span>
              </label>
              <input
                type="password"
                id="input-current-password"
                value={currentPassword}
                onChange={(e) => {
                  setCurrentPassword(e.target.value);
                  if (passwordError) setPasswordError(null);
                }}
                placeholder="Enter current password"
                className="w-full px-3 py-2 bg-[#0F1420] border border-white/10 focus:border-indigo-500 rounded-xl text-xs text-white placeholder-slate-500 focus:outline-none"
              />
            </div>

            <div>
              <label htmlFor="input-new-password" className="text-[11px] text-slate-300 block mb-1">
                New Password <span className="text-rose-400">*</span>
              </label>
              <input
                type="password"
                id="input-new-password"
                value={newPassword}
                onChange={(e) => {
                  setNewPassword(e.target.value);
                  if (passwordError) setPasswordError(null);
                }}
                placeholder="Min 8 characters"
                className="w-full px-3 py-2 bg-[#0F1420] border border-white/10 focus:border-indigo-500 rounded-xl text-xs text-white placeholder-slate-500 focus:outline-none"
              />
            </div>
          </div>

          {passwordError && (
            <p className="text-[11px] text-rose-400">{passwordError}</p>
          )}

          <div className="flex justify-end pt-1">
            <button
              type="submit"
              id="btn-change-password"
              className="px-4 py-2 bg-gradient-to-r from-indigo-500 to-purple-600 hover:from-indigo-400 hover:to-purple-500 text-white font-bold text-xs rounded-xl shadow-md shadow-indigo-500/20 transition-all cursor-pointer"
            >
              Update Password &amp; Revoke Sessions
            </button>
          </div>
        </form>

        {/* Section 4: Self-Deactivate Account (DELETE /api/users/me) */}
        <div className="p-4 rounded-2xl bg-rose-500/5 border border-rose-500/20 space-y-3">
          <div className="flex items-center gap-2 text-rose-400">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <h3 className="text-xs font-bold">Account Lifecycle Management</h3>
          </div>
          <p className="text-[11px] text-slate-400">
            Self-deactivation sets your account status to <code className="text-rose-300">DISABLED</code>, invalidates active sessions, and prevents future logins.
          </p>

          {!confirmDeactivate ? (
            <button
              type="button"
              id="btn-deactivate-account"
              onClick={() => setConfirmDeactivate(true)}
              className="px-3.5 py-2 rounded-xl bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 text-rose-300 font-bold text-xs transition-all cursor-pointer"
            >
              Deactivate My Host Account
            </button>
          ) : (
            <div className="p-3 rounded-xl bg-rose-500/15 border border-rose-500/40 space-y-2 animate-in fade-in">
              <p className="text-xs font-bold text-rose-200">
                Are you sure you want to deactivate your host account?
              </p>
              <div className="flex items-center gap-2 pt-1">
                <button
                  type="button"
                  id="btn-cancel-deactivate"
                  onClick={() => setConfirmDeactivate(false)}
                  className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/15 text-slate-300 text-xs font-semibold"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  id="btn-confirm-deactivate-account"
                  onClick={handleDeactivate}
                  className="px-3 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-500 text-white font-bold text-xs shadow-md shadow-rose-600/30 cursor-pointer"
                >
                  Yes, Deactivate Account
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
