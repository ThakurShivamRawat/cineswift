import React from 'react';
import {
  LayoutDashboard,
  Tv,
  CalendarDays,
  QrCode,
  Sparkles,
  Activity,
  Layers,
} from 'lucide-react';

export default function HostSidebar({ activeTab, onTabSelect }) {
  const navItems = [
    {
      id: 'overview',
      label: 'Overview & Box Office',
      icon: LayoutDashboard,
      badge: 'Live',
    },
    {
      id: 'screens',
      label: 'Auditoriums & Seat Maps',
      icon: Tv,
      badge: null,
    },
    {
      id: 'showtimes',
      label: 'Showtime Scheduler',
      icon: CalendarDays,
      badge: 'Schedule',
    },
    {
      id: 'occupancy',
      label: 'Live Occupancy & QR Gate',
      icon: QrCode,
      badge: 'Gate QR',
    },
  ];

  return (
    <aside className="w-full md:w-64 bg-[#0F1420]/80 backdrop-blur-md border-b md:border-b-0 md:border-r border-white/10 shrink-0 p-4 md:p-5 flex md:flex-col justify-between">
      <div className="w-full">
        <div className="hidden md:block mb-6 px-3">
          <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
            Console Navigation
          </p>
        </div>

        <nav className="flex md:flex-col gap-1.5 overflow-x-auto md:overflow-visible pb-2 md:pb-0">
          {navItems.map((item) => {
            const Icon = item.icon;
            const isActive = activeTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                id={`sidebar-nav-${item.id}`}
                onClick={() => onTabSelect(item.id)}
                className={`flex items-center justify-between px-3.5 py-3 rounded-xl text-xs font-semibold whitespace-nowrap transition-all duration-200 cursor-pointer ${
                  isActive
                    ? 'bg-gradient-to-r from-emerald-500/15 to-indigo-500/15 border border-emerald-500/30 text-emerald-400 shadow-[0_0_20px_rgba(16,185,129,0.1)]'
                    : 'text-slate-400 hover:text-slate-100 hover:bg-white/5 border border-transparent'
                }`}
              >
                <div className="flex items-center gap-3">
                  <Icon
                    className={`w-4 h-4 shrink-0 transition-colors ${
                      isActive ? 'text-emerald-400' : 'text-slate-400'
                    }`}
                  />
                  <span>{item.label}</span>
                </div>
                {item.badge && (
                  <span
                    className={`hidden sm:inline-flex px-1.5 py-0.5 rounded text-[10px] font-bold ${
                      isActive
                        ? 'bg-emerald-500/20 text-emerald-300'
                        : 'bg-white/5 text-slate-400'
                    }`}
                  >
                    {item.badge}
                  </span>
                )}
              </button>
            );
          })}
        </nav>
      </div>

      {/* Partner Info Badge in Sidebar */}
      <div className="hidden md:block mt-8 pt-4 border-t border-white/5 px-2">
        <div className="p-3 rounded-2xl bg-[#0A0D14]/80 border border-white/5">
          <div className="flex items-center gap-2 text-xs font-bold text-slate-200">
            <span className="w-2 h-2 rounded-full bg-emerald-400" />
            <span>Operational Context</span>
          </div>
          <p className="text-[11px] text-slate-400 mt-1">
            Timezone: Asia/Kolkata (IST) &bull; Role: HOST
          </p>
        </div>
      </div>
    </aside>
  );
}
