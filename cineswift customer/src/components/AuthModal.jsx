import React, { useState, useEffect, useMemo } from 'react';
import {
  X,
  User,
  Calendar,
  Mail,
  Phone,
  Lock,
  Eye,
  EyeOff,
  Ticket,
  ShieldCheck,
  Loader2,
} from 'lucide-react';
import api from '../services/api';

function toLocalISODate(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

/**
 * In-Place Consumer Authentication Modal
 * Aligned with Spring Boot CreateUserRequest DTO:
 * fullName, dob (YYYY-MM-DD), email, password, phoneNumber.
 */
export default function AuthModal({
  isOpen,
  initialTab = 'signin',
  onClose,
  onLoginSuccess,
}) {
  const [activeTab, setActiveTab] = useState(initialTab);
  const [showPassword, setShowPassword] = useState(false);
  const [formError, setFormError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  // Exact 5-field DTO state matching CreateUserRequest
  const [formData, setFormData] = useState({
    fullName: '',
    dob: '',
    email: '',
    phoneNumber: '',
    password: '',
  });

  const { todayISO, yesterdayISO } = useMemo(() => {
    const now = new Date();
    const yesterday = new Date(now);
    yesterday.setDate(now.getDate() - 1);
    return {
      todayISO: toLocalISODate(now),
      yesterdayISO: toLocalISODate(yesterday),
    };
  }, [isOpen]);

  // Sync activeTab with initialTab and reset error/password toggle when modal opens
  useEffect(() => {
    if (isOpen) {
      setActiveTab(initialTab);
      setFormError('');
      setShowPassword(false);
    }
  }, [initialTab, isOpen]);

  // Close modal cleanly on Escape key
  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({ ...prev, [name]: value }));
    if (formError) setFormError('');
  };

  const handleTabSwitch = (tab) => {
    setActiveTab(tab);
    setFormError('');
  };

  const handleSubmit = async (e) => {
    e.preventDefault();

    const trimmedName = formData.fullName.trim();
    const trimmedDob = formData.dob.trim();
    const trimmedEmail = formData.email.trim();
    const normalizedPhone =
      formData.phoneNumber != null && formData.phoneNumber.trim() !== ''
        ? formData.phoneNumber.trim()
        : null;
    const password = formData.password;

    if (activeTab === 'register') {
      if (!trimmedName) {
        setFormError('Full name is required');
        return;
      }

      if (trimmedName.length < 2 || trimmedName.length > 100) {
        setFormError('Full name must be between 2 and 100 characters');
        return;
      }

      if (!trimmedDob) {
        setFormError('Date of birth is required');
        return;
      }

      if (!/^\d{4}-\d{2}-\d{2}$/.test(trimmedDob) || trimmedDob >= todayISO) {
        setFormError('Date of birth must be in the past');
        return;
      }

      if (normalizedPhone && !/^\+?[0-9]{7,15}$/.test(normalizedPhone)) {
        setFormError('Invalid phone number format');
        return;
      }
    }

    if (!trimmedEmail) {
      setFormError('Email is required');
      return;
    }

    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setFormError('Invalid email format');
      return;
    }

    if (!password || !password.trim()) {
      setFormError('Password is required');
      return;
    }

    if (password.length < 8) {
      setFormError('Password must be at least 8 characters');
      return;
    }

    setIsSubmitting(true);

    try {
      if (activeTab === 'register') {
        // Step 1: Register customer on backend
        await api.users.registerCustomer({
          fullName: trimmedName,
          dob: trimmedDob,
          email: trimmedEmail,
          password,
          phoneNumber: normalizedPhone,
        });

        // Step 2: Authenticate and retrieve JWT
        const loginRes = await api.auth.login({
          email: trimmedEmail,
          password,
        });

        if (loginRes?.accessToken) {
          api.setToken(loginRes.accessToken);
          const profile = await api.users.getUserMe();
          api.setUser(profile);
          onLoginSuccess(profile, `Welcome to CineSwift, ${trimmedName}!`);
        } else {
          setActiveTab('signin');
          setFormError('Account registered! Please sign in with your password.');
          return;
        }
      } else {
        // Sign In
        const loginRes = await api.auth.login({
          email: trimmedEmail,
          password,
        });

        if (loginRes?.accessToken) {
          api.setToken(loginRes.accessToken);
          const profile = await api.users.getUserMe();

          if (profile?.accountStatus === 'DISABLED') {
            api.clearAuth();
            setFormError('This account is DISABLED.');
            return;
          }

          api.setUser(profile);
          onLoginSuccess(
            profile,
            `Welcome back, ${profile?.fullName || 'Member'}!`
          );
        } else {
          setFormError('Authentication failed. No access token received.');
          return;
        }
      }

      setFormData({
        fullName: '',
        dob: '',
        email: '',
        phoneNumber: '',
        password: '',
      });
      onClose();
    } catch (err) {
      if (err.code === 'USER_EMAIL_ALREADY_EXISTS' || err.status === 409) {
        setFormError('An account with this email already exists. Please sign in.');
      } else if (err.code === 'AUTH_INVALID_CREDENTIALS' || err.status === 401) {
        setFormError('Invalid email or password');
      } else if (err.message?.includes('DISABLED')) {
        setFormError('This account is DISABLED.');
      } else if (err.details && err.details.length > 0) {
        setFormError(err.details.join(', '));
      } else {
        setFormError(err.message || 'Authentication request failed');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-[55] flex items-center justify-center p-4 bg-black/80 backdrop-blur-md"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-labelledby="auth-modal-title"
    >
      <div
        className="relative w-full max-w-md max-h-[92vh] overflow-y-auto rounded-3xl bg-[#0F1420] border border-white/10 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Top Gradient Accent Bar */}
        <div className="h-1.5 w-full bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600" />

        {/* Close Button */}
        <button
          type="button"
          onClick={onClose}
          className="absolute top-4 right-4 p-2 text-slate-400 hover:text-white rounded-full hover:bg-white/10 transition-colors cursor-pointer"
          aria-label="Close modal"
        >
          <X className="w-5 h-5" />
        </button>

        <div className="p-6 sm:p-7 space-y-5">
          {/* Header */}
          <div className="text-center space-y-1.5">
            <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold bg-rose-500/10 text-rose-400 border border-rose-500/20">
              <Ticket className="w-3.5 h-3.5 -rotate-12" />
              <span>CineSwift</span>
            </div>
            <h2
              id="auth-modal-title"
              className="text-2xl font-extrabold text-white tracking-tight"
            >
              {activeTab === 'signin' ? 'Sign In' : 'Create Account'}
            </h2>
            <p className="text-xs text-slate-400">
              {activeTab === 'signin'
                ? 'Access your bookings, saved theatres, and express checkout'
                : 'Book IMAX, 4DX, and Dolby Atmos movie tickets in seconds'}
            </p>
          </div>

          {/* Dual Tabs */}
          <div className="grid grid-cols-2 p-1 rounded-xl bg-[#161D2F] border border-white/5">
            <button
              type="button"
              onClick={() => handleTabSwitch('signin')}
              className={`py-2 text-xs sm:text-sm font-bold rounded-lg transition-all cursor-pointer ${
                activeTab === 'signin'
                  ? 'bg-rose-500 text-white shadow-md shadow-rose-500/25'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              Sign In
            </button>
            <button
              type="button"
              onClick={() => handleTabSwitch('register')}
              className={`py-2 text-xs sm:text-sm font-bold rounded-lg transition-all cursor-pointer ${
                activeTab === 'register'
                  ? 'bg-rose-500 text-white shadow-md shadow-rose-500/25'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              Create Account
            </button>
          </div>

          {/* Validation Feedback */}
          {formError && (
            <div
              role="alert"
              className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-300 text-xs font-medium"
            >
              {formError}
            </div>
          )}

          {/* Form */}
          <form onSubmit={handleSubmit} noValidate className="space-y-3.5">
            {activeTab === 'register' && (
              <>
                <div className="space-y-1.5">
                  <label
                    htmlFor="fullName"
                    className="block text-xs font-medium text-slate-300"
                  >
                    Full Name <span className="text-rose-500">*</span>
                  </label>
                  <div className="relative">
                    <User className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                    <input
                      id="fullName"
                      type="text"
                      name="fullName"
                      value={formData.fullName}
                      onChange={handleChange}
                      placeholder="Enter your full name"
                      autoComplete="name"
                      required
                      className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-10 pr-4 py-2.5 text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-rose-500 transition-colors"
                    />
                  </div>
                </div>

                <div className="space-y-1.5">
                  <label
                    htmlFor="dob"
                    className="block text-xs font-medium text-slate-300"
                  >
                    Date of Birth <span className="text-rose-500">*</span>
                  </label>
                  <div className="relative">
                    <Calendar className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400 pointer-events-none" />
                    <input
                      id="dob"
                      type="date"
                      name="dob"
                      max={yesterdayISO}
                      value={formData.dob}
                      onChange={handleChange}
                      autoComplete="bday"
                      required
                      className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-10 pr-4 py-2.5 text-sm text-slate-100 [color-scheme:dark] placeholder:text-slate-500 focus:outline-none focus:border-rose-500 transition-colors"
                    />
                  </div>
                </div>
              </>
            )}

            <div className="space-y-1.5">
              <label
                htmlFor="email"
                className="block text-xs font-medium text-slate-300"
              >
                Email Address <span className="text-rose-500">*</span>
              </label>
              <div className="relative">
                <Mail className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                <input
                  id="email"
                  type="email"
                  name="email"
                  value={formData.email}
                  onChange={handleChange}
                  placeholder="you@example.com"
                  autoComplete="email"
                  required
                  className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-10 pr-4 py-2.5 text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-rose-500 transition-colors"
                />
              </div>
            </div>

            {activeTab === 'register' && (
              <div className="space-y-1.5">
                <label
                  htmlFor="phoneNumber"
                  className="block text-xs font-medium text-slate-300"
                >
                  Phone Number
                </label>
                <div className="relative">
                  <Phone className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                  <input
                    id="phoneNumber"
                    type="tel"
                    name="phoneNumber"
                    value={formData.phoneNumber}
                    onChange={handleChange}
                    placeholder="+91 98765 43210"
                    autoComplete="tel"
                    className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-10 pr-4 py-2.5 text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-rose-500 transition-colors"
                  />
                </div>
              </div>
            )}

            <div className="space-y-1.5">
              <label
                htmlFor="password"
                className="block text-xs font-medium text-slate-300"
              >
                Password <span className="text-rose-500">*</span>
              </label>
              <div className="relative">
                <Lock className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                <input
                  id="password"
                  type={showPassword ? 'text' : 'password'}
                  name="password"
                  value={formData.password}
                  onChange={handleChange}
                  placeholder="Minimum 8 characters"
                  minLength={8}
                  autoComplete={activeTab === 'signin' ? 'current-password' : 'new-password'}
                  required
                  className="w-full bg-[#161D2F] border border-white/10 rounded-xl pl-10 pr-11 py-2.5 text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none focus:border-rose-500 transition-colors"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  className="absolute right-3.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-white cursor-pointer"
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                >
                  {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
            </div>

            <button
              type="submit"
              disabled={isSubmitting}
              className="w-full mt-2 px-4 py-3 rounded-xl text-sm font-bold text-white bg-gradient-to-r from-rose-500 via-pink-500 to-indigo-600 hover:opacity-95 shadow-lg shadow-rose-500/25 transition-all cursor-pointer disabled:opacity-60 flex items-center justify-center gap-2"
            >
              {isSubmitting && <Loader2 className="w-4 h-4 animate-spin" />}
              <span>
                {isSubmitting
                  ? activeTab === 'signin'
                    ? 'Signing In...'
                    : 'Creating Account...'
                  : activeTab === 'signin'
                  ? 'Sign In'
                  : 'Create Account'}
              </span>
            </button>
          </form>

          {/* Footer Assurance */}
          <div className="text-center text-[11px] text-slate-400 flex items-center justify-center gap-1.5">
            <ShieldCheck className="w-3.5 h-3.5 text-emerald-400" />
            <span>Safe &amp; Secure Ticket Booking</span>
          </div>
        </div>
      </div>
    </div>
  );
}
