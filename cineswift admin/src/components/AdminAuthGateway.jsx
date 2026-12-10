import React, { useState } from 'react';
import { 
  ShieldCheck, 
  Lock, 
  Mail, 
  Eye, 
  EyeOff, 
  Film, 
  Server, 
  Activity, 
  KeyRound,
  Terminal,
  Cpu
} from 'lucide-react';
import { authApi, setAdminSession, setToken } from '../services/api';

export const AdminAuthGateway = ({ onLoginSuccess, triggerToast }) => {
  const [email, setEmail] = useState('admin@cineswift.com');
  const [password, setPassword] = useState('AdminSecret123!');
  const [showPassword, setShowPassword] = useState(false);
  const [isLoading, setIsLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMessage('');
    setIsLoading(true);

    try {
      const trimmedEmail = email.trim();
      const loginRes = await authApi.login({ email: trimmedEmail, password });
      
      if (!loginRes || !loginRes.accessToken) {
        throw new Error('No access token returned from authentication server');
      }

      // Store token immediately so subsequent requests carry the Authorization header
      setToken(loginRes.accessToken);

      // Verify identity & admin role
      const me = await authApi.getMe();
      if (me.role !== 'ADMIN' && me.role !== 'ROLE_ADMIN') {
        throw new Error('Access denied: Account does not have ADMIN privileges.');
      }

      const sessionData = {
        email: me.email || trimmedEmail,
        name: me.fullName || 'SuperAdmin Root',
        role: 'Tier-0 Super Admin',
        badge: 'ROOT_PRIVILEGE',
        userId: me.userId,
        accessToken: loginRes.accessToken,
        authenticatedAt: new Date().toISOString(),
      };

      setAdminSession(sessionData);

      triggerToast({
        type: 'success',
        title: 'Authentication Granted',
        message: `Welcome back, ${sessionData.name}. Secure admin session established.`
      });

      onLoginSuccess(sessionData);
    } catch (err) {
      const msg = err.message || 'Invalid credentials. Access restricted to authorized CineSwift IAM admins.';
      setErrorMessage(msg);
      triggerToast({
        type: 'error',
        title: 'Access Denied',
        message: msg
      });
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="min-h-screen w-full flex flex-col lg:flex-row bg-[#050505] text-gray-100 overflow-hidden relative">
      {/* Dynamic ambient background glow */}
      <div className="absolute top-[-10%] left-[-10%] w-[500px] h-[500px] rounded-full bg-red-600/10 blur-[130px] pointer-events-none" />
      <div className="absolute bottom-[-10%] right-[-5%] w-[600px] h-[600px] rounded-full bg-purple-600/10 blur-[150px] pointer-events-none" />
      <div className="absolute top-1/2 left-1/3 w-[350px] h-[350px] rounded-full bg-crimson-600/5 blur-[120px] pointer-events-none" />

      {/* LEFT SIDE: Majestic CineSwift Admin Branding */}
      <div className="relative flex-1 flex flex-col justify-between p-8 sm:p-12 lg:p-16 border-b lg:border-b-0 lg:border-r border-white/[0.07] bg-gradient-to-br from-[#07070a]/80 via-[#050505]/90 to-[#0c0814]/70 z-10">
        {/* Top Header Badge */}
        <div>
          <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-full bg-white/[0.03] border border-white/[0.08] backdrop-blur-md mb-8">
            <span className="w-2 h-2 rounded-full bg-red-500 animate-ping" />
            <span className="w-2 h-2 rounded-full bg-red-500 absolute" />
            <span className="text-[11px] font-mono tracking-widest uppercase text-red-400 font-semibold pl-2">
              RESTRICTED ACCESS • TIER-0 CONTROL
            </span>
          </div>

          <div className="flex items-center gap-3">
            <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-red-600 via-rose-600 to-purple-600 p-[1px] shadow-[0_0_30px_rgba(229,9,20,0.35)] flex items-center justify-center">
              <div className="w-full h-full bg-[#07070c] rounded-2xl flex items-center justify-center">
                <Film className="w-6 h-6 text-red-500" />
              </div>
            </div>
            <div>
              <div className="flex items-center gap-2">
                <span className="text-2xl font-black tracking-tight text-white">
                  CineSwift
                </span>
                <span className="px-2 py-0.5 text-[10px] font-extrabold uppercase tracking-wider bg-gradient-to-r from-red-600 to-purple-600 text-white rounded">
                  ADMIN
                </span>
              </div>
              <p className="text-xs text-gray-400 font-medium tracking-wide">
                Platform Operations & Control Center
              </p>
            </div>
          </div>
        </div>

        {/* Center Presentation */}
        <div className="my-10 lg:my-0 max-w-xl">
          <h1 className="text-3xl sm:text-4xl lg:text-5xl font-extrabold tracking-tight text-white leading-tight">
            Centralized Command for Global Cinema Operations
          </h1>
          <p className="mt-4 text-base sm:text-lg text-gray-400 leading-relaxed font-normal">
            Secure administrative gateway governing real-time distributed ticketing, multi-region catalog synchronization, microservices health, and financial transaction settlements.
          </p>

          {/* Platform Capability Highlights */}
          <div className="mt-8 grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="p-4 rounded-xl bg-white/[0.02] border border-white/[0.06] backdrop-blur-sm">
              <div className="flex items-center gap-3 text-red-400 mb-1.5">
                <Server className="w-4 h-4" />
                <span className="text-xs font-semibold uppercase tracking-wider text-gray-200">Actuator Monitoring</span>
              </div>
              <p className="text-xs text-gray-400 leading-relaxed">
                Live Spring Boot actuator telemetry, Redis clustering, and DB connection pool metrics.
              </p>
            </div>

            <div className="p-4 rounded-xl bg-white/[0.02] border border-white/[0.06] backdrop-blur-sm">
              <div className="flex items-center gap-3 text-purple-400 mb-1.5">
                <ShieldCheck className="w-4 h-4" />
                <span className="text-xs font-semibold uppercase tracking-wider text-gray-200">Zero-Trust IAM</span>
              </div>
              <p className="text-xs text-gray-400 leading-relaxed">
                Pre-seeded root cryptographic roles with immutable audit log verification.
              </p>
            </div>
          </div>
        </div>

        {/* Footer Meta */}
        <div className="pt-6 border-t border-white/[0.06] flex flex-wrap items-center justify-between text-xs text-gray-500 gap-4">
          <div className="flex items-center gap-2 font-mono">
            <Activity className="w-3.5 h-3.5 text-emerald-400" />
            <span>CORE NODE: 99.999% SLA</span>
          </div>
          <span className="font-mono text-[11px] text-gray-600">
            SEC-HASH: SHA-512-CINESWIFT-ADMIN
          </span>
        </div>
      </div>

      {/* RIGHT SIDE: Clean Glassmorphic Login Card */}
      <div className="flex-1 flex items-center justify-center p-6 sm:p-10 lg:p-16 z-10 bg-gradient-to-b from-[#050505] to-[#09070d]">
        <div className="w-full max-w-md">
          {/* Glass Card Container */}
          <div className="p-8 sm:p-10 rounded-2xl bg-[#0d0d14]/85 border border-white/[0.09] shadow-[0_20px_50px_rgba(0,0,0,0.8)] backdrop-blur-2xl relative overflow-hidden">
            {/* Top Accent Line */}
            <div className="absolute top-0 left-0 right-0 h-[2px] bg-gradient-to-r from-red-600 via-rose-500 to-purple-600" />

            <div className="mb-6">
              <div className="w-10 h-10 rounded-xl bg-white/[0.04] border border-white/[0.08] flex items-center justify-center text-red-500 mb-4">
                <KeyRound className="w-5 h-5" />
              </div>
              <h2 className="text-2xl font-bold tracking-tight text-white">
                Sign In
              </h2>
              <p className="text-xs sm:text-sm text-gray-400 mt-1">
                Access CineSwift Super Admin Portal with authorized credentials.
              </p>
            </div>

            {/* Error Message Box */}
            {errorMessage && (
              <div className="mb-5 p-3.5 rounded-xl bg-rose-950/40 border border-rose-500/40 text-rose-300 text-xs flex items-center gap-2.5 animate-in fade-in">
                <ShieldCheck className="w-4 h-4 text-rose-400 shrink-0" />
                <span>{errorMessage}</span>
              </div>
            )}

            {/* Strict Login Only Form (No Registration Mode or Elements) */}
            <form onSubmit={handleSubmit} className="space-y-4">
              <div>
                <label 
                  htmlFor="admin-email" 
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300 mb-1.5"
                >
                  Admin Email
                </label>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-gray-500">
                    <Mail className="w-4 h-4" />
                  </div>
                  <input
                    id="admin-email"
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="admin@cineswift.com"
                    autoComplete="email"
                    className="w-full pl-10 pr-4 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-sm text-white placeholder-gray-600 focus:outline-none focus:border-red-500/80 focus:ring-1 focus:ring-red-500/80 transition-all font-mono"
                  />
                </div>
              </div>

              <div>
                <div className="flex items-center justify-between mb-1.5">
                  <label 
                    htmlFor="admin-password" 
                    className="block text-xs font-semibold uppercase tracking-wider text-gray-300"
                  >
                    Password
                  </label>
                  <span className="text-[11px] font-mono text-purple-400/80">
                    Encrypted IAM
                  </span>
                </div>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-gray-500">
                    <Lock className="w-4 h-4" />
                  </div>
                  <input
                    id="admin-password"
                    type={showPassword ? 'text' : 'password'}
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••••••"
                    autoComplete="current-password"
                    className="w-full pl-10 pr-11 py-2.5 bg-[#07070b] border border-white/[0.1] rounded-xl text-sm text-white placeholder-gray-600 focus:outline-none focus:border-red-500/80 focus:ring-1 focus:ring-red-500/80 transition-all font-mono"
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    aria-label={showPassword ? "Hide password" : "Show password"}
                    className="absolute inset-y-0 right-0 pr-3.5 flex items-center text-gray-500 hover:text-gray-300 transition-colors"
                  >
                    {showPassword ? (
                      <EyeOff className="w-4 h-4" />
                    ) : (
                      <Eye className="w-4 h-4" />
                    )}
                  </button>
                </div>
              </div>

              <div className="p-3 rounded-lg bg-white/[0.02] border border-white/[0.05] text-[11px] text-gray-400 font-mono flex items-center justify-between">
                <span className="text-gray-500">Pre-seeded Default:</span>
                <span className="text-purple-300 font-medium">admin@cineswift.com / AdminSecret123!</span>
              </div>

              <button
                type="submit"
                disabled={isLoading}
                className="w-full mt-2 py-3 px-4 rounded-xl font-semibold text-sm tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:via-rose-500 hover:to-purple-500 active:scale-[0.99] text-white shadow-[0_4px_25px_rgba(229,9,20,0.35)] transition-all duration-200 disabled:opacity-50 disabled:cursor-not-allowed flex items-center justify-center gap-2"
              >
                {isLoading ? (
                  <>
                    <span className="w-4 h-4 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                    <span>Verifying IAM Credentials...</span>
                  </>
                ) : (
                  <>
                    <ShieldCheck className="w-4 h-4" />
                    <span>Authenticate & Enter Portal</span>
                  </>
                )}
              </button>
            </form>

            {/* Strict Notice: No Public Registration */}
            <div className="mt-6 pt-5 border-t border-white/[0.07] text-center">
              <p className="text-[11px] text-gray-500 uppercase tracking-widest font-mono">
                Platform Admins Only • No Public Registration
              </p>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default AdminAuthGateway;
