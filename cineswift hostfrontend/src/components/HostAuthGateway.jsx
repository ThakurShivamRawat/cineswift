import React, { useState } from 'react';
import {
  Film,
  Layers,
  TrendingUp,
  Activity,
  QrCode,
  ShieldCheck,
  Eye,
  EyeOff,
  Building2,
  Lock,
  Mail,
  User,
  Calendar,
  Phone,
  ArrowRight,
} from 'lucide-react';
import { hostAuthApi, setHostSession, setToken } from '../services/api';

export default function HostAuthGateway({ onAuthSuccess, showToast }) {
  const [authMode, setAuthMode] = useState('signin'); // 'signin' | 'register'
  const [showPassword, setShowPassword] = useState(false);

  // Exact com.cineswift.user.api.dto.CreateUserRequest DTO fields
  const [formData, setFormData] = useState({
    fullName: '',
    dob: '',
    email: '',
    password: '',
    phoneNumber: '',
  });

  const [errors, setErrors] = useState({});
  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({
      ...prev,
      [name]: value,
    }));
    // Clear specific error on change
    if (errors[name]) {
      setErrors((prev) => ({
        ...prev,
        [name]: null,
        general: null,
      }));
    }
  };

  const switchTab = (mode) => {
    setAuthMode(mode);
    setErrors({});
    setFormData({
      fullName: '',
      dob: '',
      email: '',
      password: '',
      phoneNumber: '',
    });
  };

  const validateForm = () => {
    const newErrors = {};
    const trimmedEmail = (formData.email || '').trim();
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

    // Email validation (both signin and register)
    if (!trimmedEmail) {
      newErrors.email = 'Email is required';
    } else if (!emailRegex.test(trimmedEmail)) {
      newErrors.email = 'Invalid email format';
    }

    // Password validation (both signin and register)
    if (!formData.password) {
      newErrors.password = 'Password is required';
    } else if (formData.password.length < 8) {
      newErrors.password = 'Password must be at least 8 characters';
    }

    // Register-only validations
    if (authMode === 'register') {
      const trimmedFullName = (formData.fullName || '').trim();
      if (!trimmedFullName) {
        newErrors.fullName = 'Full name is required';
      }

      const trimmedDob = (formData.dob || '').trim();
      if (!trimmedDob) {
        newErrors.dob = 'Date of birth is required';
      } else {
        const now = new Date();
        const year = now.getFullYear();
        const month = String(now.getMonth() + 1).padStart(2, '0');
        const day = String(now.getDate()).padStart(2, '0');
        const todayStr = `${year}-${month}-${day}`;

        // Ensure date is strictly before today
        if (trimmedDob >= todayStr) {
          newErrors.dob = 'Date of birth must be in the past';
        }
      }
    }

    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!validateForm()) return;

    setIsSubmitting(true);
    const trimmedEmail = formData.email.trim();

    try {
      if (authMode === 'register') {
        const trimmedFullName = formData.fullName.trim();
        const trimmedDob = formData.dob.trim();
        const trimmedPhone = formData.phoneNumber && formData.phoneNumber.trim() ? formData.phoneNumber.trim() : null;

        // 1. Call real Spring Boot registration endpoint: POST /api/users/register/host
        await hostAuthApi.registerHost({
          fullName: trimmedFullName,
          dob: trimmedDob,
          email: trimmedEmail,
          password: formData.password,
          phoneNumber: trimmedPhone,
        });

        // 2. Immediately authenticate via POST /api/auth/login
        const loginRes = await hostAuthApi.login({
          email: trimmedEmail,
          password: formData.password,
        });

        if (loginRes?.accessToken) {
          setToken(loginRes.accessToken);
        }

        // 3. Inspect user token claims & profile
        const me = await hostAuthApi.getUserProfile();

        const session = {
          userId: me.userId,
          fullName: me.fullName || trimmedFullName,
          email: me.email || trimmedEmail,
          dob: me.dob || trimmedDob,
          phoneNumber: me.phoneNumber || trimmedPhone,
          role: me.role || 'HOST',
          accountStatus: me.accountStatus || 'ACTIVE',
          accessToken: loginRes.accessToken,
          loginAt: new Date().toISOString(),
        };

        setHostSession(session);
        onAuthSuccess(session, `Welcome to CineSwift Host Console, ${session.fullName}!`);
      } else {
        // Sign In Flow: POST /api/auth/login
        const loginRes = await hostAuthApi.login({
          email: trimmedEmail,
          password: formData.password,
        });

        if (!loginRes || !loginRes.accessToken) {
          throw new Error('No access token received from authentication server');
        }

        setToken(loginRes.accessToken);

        const me = await hostAuthApi.getUserProfile();

        if (me.accountStatus === 'DISABLED' || me.accountStatus === 'SUSPENDED') {
          setErrors({ general: `Account is ${me.accountStatus}. Please contact platform admin.` });
          setIsSubmitting(false);
          return;
        }

        const session = {
          userId: me.userId,
          fullName: me.fullName || trimmedEmail.split('@')[0],
          email: me.email || trimmedEmail,
          dob: me.dob || '1995-05-15',
          phoneNumber: me.phoneNumber || null,
          role: me.role || 'HOST',
          accountStatus: me.accountStatus || 'ACTIVE',
          accessToken: loginRes.accessToken,
          loginAt: new Date().toISOString(),
        };

        setHostSession(session);
        onAuthSuccess(session, `Welcome back, ${session.fullName}!`);
      }
    } catch (err) {
      const msg = err.message || 'Authentication failed. Please verify your credentials.';
      setErrors({ general: msg });
      showToast?.(msg, 'error');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#0A0D14] text-slate-100 flex items-center justify-center p-4 md:p-8 relative overflow-hidden">
      {/* Background ambient mesh */}
      <div className="absolute top-0 -left-40 w-96 h-96 bg-emerald-500/10 rounded-full blur-[128px] pointer-events-none" />
      <div className="absolute bottom-0 -right-40 w-96 h-96 bg-indigo-500/10 rounded-full blur-[128px] pointer-events-none" />

      <div className="max-w-6xl w-full grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-12 items-center z-10">
        {/* Left Branding Panel */}
        <div className="lg:col-span-6 flex flex-col justify-center space-y-8 pr-0 lg:pr-6">
          <div className="space-y-4">
            <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-full bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs font-semibold tracking-wider uppercase">
              <Building2 className="w-4 h-4" />
              <span>CineSwift HOST</span>
            </div>

            <h1 className="text-3xl sm:text-4xl lg:text-5xl font-extrabold tracking-tight text-white leading-tight">
              Manage Your Multiplex, Screens &amp;{' '}
              <span className="bg-gradient-to-r from-emerald-400 via-teal-300 to-indigo-400 bg-clip-text text-transparent">
                Real-Time Box Office
              </span>
            </h1>

            <p className="text-slate-400 text-base sm:text-lg leading-relaxed">
              Enterprise theater operator dashboard for cinema owners, multiplex managers, and screen programming teams.
            </p>
          </div>

          {/* 4 Feature Highlights */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="p-4 rounded-2xl bg-[#0F1420]/70 border border-white/5 hover:border-emerald-500/30 transition-colors">
              <div className="w-10 h-10 rounded-xl bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400 mb-3">
                <Layers className="w-5 h-5" />
              </div>
              <h2 className="text-sm font-bold text-slate-100">3-Tier Auditorium Designer</h2>
              <p className="text-xs text-slate-400 mt-1">
                Design Platinum Recliners, Gold Executive, and Silver Normal layout matrices.
              </p>
            </div>

            <div className="p-4 rounded-2xl bg-[#0F1420]/70 border border-white/5 hover:border-indigo-500/30 transition-colors">
              <div className="w-10 h-10 rounded-xl bg-indigo-500/10 border border-indigo-500/20 flex items-center justify-center text-indigo-400 mb-3">
                <TrendingUp className="w-5 h-5" />
              </div>
              <h2 className="text-sm font-bold text-slate-100">Dynamic Showtime &amp; Surge Pricing</h2>
              <p className="text-xs text-slate-400 mt-1">
                Automated demand pricing rules with peak hour multipliers and weekend surge.
              </p>
            </div>

            <div className="p-4 rounded-2xl bg-[#0F1420]/70 border border-white/5 hover:border-teal-500/30 transition-colors">
              <div className="w-10 h-10 rounded-xl bg-teal-500/10 border border-teal-500/20 flex items-center justify-center text-teal-400 mb-3">
                <Activity className="w-5 h-5" />
              </div>
              <h2 className="text-sm font-bold text-slate-100">Live Redis Seat Hold Monitor</h2>
              <p className="text-xs text-slate-400 mt-1">
                Sub-second synchronization of checkout holds, expired timers, and locked seats.
              </p>
            </div>

            <div className="p-4 rounded-2xl bg-[#0F1420]/70 border border-white/5 hover:border-emerald-500/30 transition-colors">
              <div className="w-10 h-10 rounded-xl bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400 mb-3">
                <QrCode className="w-5 h-5" />
              </div>
              <h2 className="text-sm font-bold text-slate-100">Gate QR Ticket Verification</h2>
              <p className="text-xs text-slate-400 mt-1">
                Fast turnstile scanning with cryptographic check to stop ticket pass-back fraud.
              </p>
            </div>
          </div>

          <div className="flex items-center gap-3 text-xs text-slate-400 border-t border-white/5 pt-4">
            <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
            <span>Strict Zero-Trust Host Gateway &bull; Encrypted Enterprise Session</span>
          </div>
        </div>

        {/* Right Auth Panel */}
        <div className="lg:col-span-6 flex justify-center">
          <div className="bg-[#0F1420] border border-white/10 rounded-3xl p-6 sm:p-8 max-w-md w-full shadow-2xl backdrop-blur-xl relative">
            {/* Header Tabs */}
            <div className="flex p-1 bg-[#0A0D14] rounded-2xl border border-white/5 mb-6">
              <button
                type="button"
                id="tab-signin"
                onClick={() => switchTab('signin')}
                className={`flex-1 py-2.5 px-4 rounded-xl text-xs sm:text-sm font-semibold transition-all duration-200 ${
                  authMode === 'signin'
                    ? 'bg-gradient-to-r from-emerald-500 to-teal-600 text-white shadow-lg shadow-emerald-500/20'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                Host Sign In
              </button>
              <button
                type="button"
                id="tab-register"
                onClick={() => switchTab('register')}
                className={`flex-1 py-2.5 px-4 rounded-xl text-xs sm:text-sm font-semibold transition-all duration-200 ${
                  authMode === 'register'
                    ? 'bg-gradient-to-r from-emerald-500 to-teal-600 text-white shadow-lg shadow-emerald-500/20'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                Register Host Account
              </button>
            </div>

            <div className="mb-6">
              <h2 className="text-xl font-bold text-white">
                {authMode === 'signin' ? 'Theater Partner Sign In' : 'Create Partner Account'}
              </h2>
              <p className="text-xs text-slate-400 mt-1">
                {authMode === 'signin'
                  ? 'Access your multiplex dashboards and live screen controller.'
                  : 'Register your theater organization to publish screens and showtimes.'}
              </p>
            </div>

            {errors.general && (
              <div id="auth-error-alert" className="mb-4 p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-400 text-xs">
                {errors.general}
              </div>
            )}

            {/* Form */}
            <form onSubmit={handleSubmit} noValidate className="space-y-4">
              {/* Register-only: fullName */}
              {authMode === 'register' && (
                <div>
                  <label htmlFor="fullName" className="block text-xs font-semibold text-slate-300 mb-1.5">
                    Full Name <span className="text-rose-400">*</span>
                  </label>
                  <div className="relative">
                    <User className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      type="text"
                      id="fullName"
                      name="fullName"
                      value={formData.fullName}
                      onChange={handleInputChange}
                      placeholder="e.g. Shivam Rawat"
                      className={`w-full pl-10 pr-4 py-2.5 bg-[#0A0D14] border ${
                        errors.fullName ? 'border-rose-500' : 'border-white/10 focus:border-emerald-500'
                      } rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:ring-1 focus:ring-emerald-500 transition-colors`}
                    />
                  </div>
                  {errors.fullName && (
                    <p className="text-rose-400 text-xs mt-1.5">{errors.fullName}</p>
                  )}
                </div>
              )}

              {/* Register-only: dob */}
              {authMode === 'register' && (
                <div>
                  <label htmlFor="dob" className="block text-xs font-semibold text-slate-300 mb-1.5">
                    Date of Birth <span className="text-rose-400">*</span>
                  </label>
                  <div className="relative">
                    <Calendar className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      type="date"
                      id="dob"
                      name="dob"
                      value={formData.dob}
                      onChange={handleInputChange}
                      className={`w-full pl-10 pr-4 py-2.5 bg-[#0A0D14] border ${
                        errors.dob ? 'border-rose-500' : 'border-white/10 focus:border-emerald-500'
                      } rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:ring-1 focus:ring-emerald-500 transition-colors`}
                    />
                  </div>
                  {errors.dob && (
                    <p className="text-rose-400 text-xs mt-1.5">{errors.dob}</p>
                  )}
                </div>
              )}

              {/* Email (both tabs) */}
              <div>
                <label htmlFor="email" className="block text-xs font-semibold text-slate-300 mb-1.5">
                  Email Address <span className="text-rose-400">*</span>
                </label>
                <div className="relative">
                  <Mail className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                  <input
                    type="email"
                    id="email"
                    name="email"
                    value={formData.email}
                    onChange={handleInputChange}
                    placeholder="host@cineswift.com"
                    className={`w-full pl-10 pr-4 py-2.5 bg-[#0A0D14] border ${
                      errors.email ? 'border-rose-500' : 'border-white/10 focus:border-emerald-500'
                    } rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:ring-1 focus:ring-emerald-500 transition-colors`}
                  />
                </div>
                {errors.email && (
                  <p className="text-rose-400 text-xs mt-1.5">{errors.email}</p>
                )}
              </div>

              {/* Password (both tabs) */}
              <div>
                <label htmlFor="password" className="block text-xs font-semibold text-slate-300 mb-1.5">
                  Password <span className="text-rose-400">*</span>
                </label>
                <div className="relative">
                  <Lock className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                  <input
                    type={showPassword ? 'text' : 'password'}
                    id="password"
                    name="password"
                    value={formData.password}
                    onChange={handleInputChange}
                    placeholder="At least 8 characters"
                    className={`w-full pl-10 pr-11 py-2.5 bg-[#0A0D14] border ${
                      errors.password ? 'border-rose-500' : 'border-white/10 focus:border-emerald-500'
                    } rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:ring-1 focus:ring-emerald-500 transition-colors`}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                    className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-200 transition-colors p-1"
                  >
                    {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
                {errors.password && (
                  <p className="text-rose-400 text-xs mt-1.5">{errors.password}</p>
                )}
              </div>

              {/* Register-only: phoneNumber (optional) */}
              {authMode === 'register' && (
                <div>
                  <label htmlFor="phoneNumber" className="block text-xs font-semibold text-slate-300 mb-1.5">
                    Phone Number <span className="text-slate-500 font-normal">(Optional)</span>
                  </label>
                  <div className="relative">
                    <Phone className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      type="tel"
                      id="phoneNumber"
                      name="phoneNumber"
                      value={formData.phoneNumber}
                      onChange={handleInputChange}
                      placeholder="e.g. 9876543210"
                      className="w-full pl-10 pr-4 py-2.5 bg-[#0A0D14] border border-white/10 focus:border-emerald-500 rounded-xl text-sm text-slate-100 placeholder-slate-500 focus:outline-none focus:ring-1 focus:ring-emerald-500 transition-colors"
                    />
                  </div>
                </div>
              )}

              {/* Submit Button */}
              <button
                type="submit"
                id="btn-auth-submit"
                disabled={isSubmitting}
                className="w-full mt-2 py-3 px-4 rounded-xl bg-gradient-to-r from-emerald-500 via-teal-600 to-indigo-600 hover:from-emerald-400 hover:to-indigo-500 text-white font-semibold text-sm shadow-lg shadow-emerald-500/20 active:scale-[0.99] transition-all flex items-center justify-center gap-2 group cursor-pointer disabled:opacity-50"
              >
                <span>{authMode === 'signin' ? 'Sign In to Host Console' : 'Complete Registration & Access Console'}</span>
                <ArrowRight className="w-4 h-4 group-hover:translate-x-1 transition-transform" />
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  );
}
