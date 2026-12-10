import React, { useState, useEffect } from 'react';
import { 
  Film, 
  LogOut, 
  Clock, 
  ShieldCheck, 
  Bell, 
  Radio, 
  UserCheck
} from 'lucide-react';

export const AdminNavbar = ({ currentAdmin, onSignOut }) => {
  const [istTime, setIstTime] = useState('');

  useEffect(() => {
    const updateTime = () => {
      try {
        const now = new Date();
        const formatted = new Intl.DateTimeFormat('en-IN', {
          timeZone: 'Asia/Kolkata',
          day: '2-digit',
          month: 'short',
          year: 'numeric',
          hour: '2-digit',
          minute: '2-digit',
          second: '2-digit',
          hour12: false
        }).format(now);
        setIstTime(`${formatted} IST`);
      } catch (err) {
        setIstTime(new Date().toUTCString());
      }
    };

    updateTime();
    const interval = setInterval(updateTime, 1000);
    return () => clearInterval(interval);
  }, []);

  return (
    <header className="h-16 border-b border-white/[0.08] bg-[#07070c]/90 backdrop-blur-xl px-4 sm:px-6 flex items-center justify-between sticky top-0 z-40">
      {/* Brand Logo */}
      <div className="flex items-center gap-3">
        <div className="w-9 h-9 rounded-xl bg-gradient-to-tr from-red-600 via-rose-600 to-purple-600 p-[1px] shadow-[0_0_15px_rgba(229,9,20,0.3)] flex items-center justify-center">
          <div className="w-full h-full bg-[#08080f] rounded-xl flex items-center justify-center">
            <Film className="w-4 h-4 text-red-500" />
          </div>
        </div>
        <div className="flex items-center gap-2">
          <span className="text-lg font-black tracking-tight text-white">
            CineSwift
          </span>
          <span className="px-2 py-0.5 text-[10px] font-extrabold uppercase tracking-widest bg-gradient-to-r from-red-600 to-purple-600 text-white rounded">
            ADMIN
          </span>
        </div>
        <span className="hidden md:inline-flex items-center gap-1.5 ml-3 px-2.5 py-1 rounded-full bg-emerald-500/10 border border-emerald-500/20 text-[11px] font-mono text-emerald-400">
          <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse" />
          CLUSTER LIVE
        </span>
      </div>

      {/* Center / Right Section */}
      <div className="flex items-center gap-3 sm:gap-5">
        {/* Live Clock (Asia/Kolkata IST) */}
        <div className="flex items-center gap-2 px-3 py-1.5 rounded-xl bg-white/[0.03] border border-white/[0.06] text-xs font-mono text-gray-300">
          <Clock className="w-3.5 h-3.5 text-purple-400 shrink-0" />
          <span className="tracking-wide">{istTime || 'Loading IST...'}</span>
        </div>

        {/* Admin Profile Pill & Sign Out Button */}
        <div className="flex items-center gap-2.5 pl-3 border-l border-white/[0.08]">
          <div className="hidden sm:flex flex-col text-right">
            <span className="text-xs font-semibold text-white truncate max-w-[140px]">
              {currentAdmin?.name || 'Platform Administrator'}
            </span>
            <span className="text-[10px] font-mono text-purple-400 uppercase tracking-wider">
              {currentAdmin?.role || 'Super Admin'}
            </span>
          </div>

          <div className="w-8 h-8 rounded-full bg-gradient-to-tr from-purple-600 to-rose-600 p-[1px] flex items-center justify-center shrink-0">
            <div className="w-full h-full rounded-full bg-[#0b0b14] flex items-center justify-center text-xs font-bold text-white">
              {currentAdmin?.name ? currentAdmin.name.charAt(0).toUpperCase() : 'A'}
            </div>
          </div>

          <button
            onClick={onSignOut}
            aria-label="Sign Out"
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 text-xs font-medium text-rose-300 hover:text-white transition-all duration-150 active:scale-95 ml-1"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span className="hidden xs:inline">Sign Out</span>
          </button>
        </div>
      </div>
    </header>
  );
};

export default AdminNavbar;
