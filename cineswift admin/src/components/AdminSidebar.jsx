import React from 'react';
import { 
  LayoutDashboard, 
  Users, 
  Film, 
  Database, 
  Settings, 
  ChevronRight,
  ShieldAlert,
  Server
} from 'lucide-react';

export const ADMIN_TABS = [
  {
    id: 'dashboard',
    label: 'Platform Dashboard',
    shortLabel: 'Dashboard',
    icon: LayoutDashboard,
    badge: 'ACTUATOR'
  },
  {
    id: 'users',
    label: 'User & Access Control',
    shortLabel: 'Users & IAM',
    icon: Users,
    badge: 'RBAC'
  },
  {
    id: 'catalog',
    label: 'Master Movie Catalog',
    shortLabel: 'Movie Catalog',
    icon: Film,
    badge: 'MASTER'
  },
  {
    id: 'metadata',
    label: 'Metadata & Releases',
    shortLabel: 'Metadata',
    icon: Database,
    badge: 'SYNC'
  },
  {
    id: 'settings',
    label: 'System & Financials',
    shortLabel: 'Settings',
    icon: Settings,
    badge: 'GATEWAYS'
  }
];

export const AdminSidebar = ({ activeTab, onSelectTab }) => {
  return (
    <aside className="w-64 shrink-0 border-r border-white/[0.08] bg-[#07070b]/95 backdrop-blur-xl flex flex-col justify-between min-h-[calc(100vh-4rem)]">
      {/* Navigation List */}
      <div className="p-4 space-y-1.5">
        <div className="px-3 pt-2 pb-3">
          <p className="text-[10px] font-mono font-semibold uppercase tracking-wider text-gray-500">
            Navigation Modules
          </p>
        </div>

        {ADMIN_TABS.map((tab) => {
          const Icon = tab.icon;
          const isActive = activeTab === tab.id;

          return (
            <button
              key={tab.id}
              data-tab={tab.id}
              onClick={() => onSelectTab(tab.id)}
              className={`w-full flex items-center justify-between px-3.5 py-3 rounded-xl text-xs font-medium transition-all duration-200 group relative ${
                isActive
                  ? 'bg-gradient-to-r from-red-600/20 via-purple-600/15 to-transparent text-white border border-red-500/30 shadow-[0_0_15px_rgba(229,9,20,0.12)]'
                  : 'text-gray-400 hover:text-gray-200 hover:bg-white/[0.03] border border-transparent'
              }`}
            >
              {/* Active left indicator glow */}
              {isActive && (
                <div className="absolute left-0 top-2 bottom-2 w-1 rounded-r bg-gradient-to-b from-red-500 to-purple-500 shadow-[0_0_8px_#ef4444]" />
              )}

              <div className="flex items-center gap-3">
                <Icon
                  className={`w-4 h-4 transition-colors ${
                    isActive
                      ? 'text-red-400 group-hover:text-red-300'
                      : 'text-gray-500 group-hover:text-gray-300'
                  }`}
                />
                <span className="font-semibold tracking-wide text-left">
                  {tab.label}
                </span>
              </div>

              <div className="flex items-center gap-1.5">
                <span
                  className={`text-[9px] font-mono px-1.5 py-0.5 rounded ${
                    isActive
                      ? 'bg-red-500/20 text-red-300 border border-red-500/30'
                      : 'bg-white/[0.04] text-gray-500'
                  }`}
                >
                  {tab.badge}
                </span>
                <ChevronRight
                  className={`w-3.5 h-3.5 transition-transform ${
                    isActive ? 'text-red-400 translate-x-0.5' : 'text-gray-600 opacity-0 group-hover:opacity-100'
                  }`}
                />
              </div>
            </button>
          );
        })}
      </div>

      {/* Sidebar Footer Info */}
      <div className="p-4 m-3 rounded-xl bg-white/[0.02] border border-white/[0.06]">
        <div className="flex items-center gap-2 mb-2">
          <Server className="w-4 h-4 text-emerald-400" />
          <span className="text-xs font-semibold text-gray-200">Actuator Feed</span>
        </div>
        <p className="text-[11px] text-gray-400 leading-relaxed">
          Real-time cluster telemetry wired to CineSwift microservices gateway.
        </p>
        <div className="mt-3 pt-2.5 border-t border-white/[0.05] flex items-center justify-between text-[10px] font-mono text-gray-500">
          <span>PORTAL v1.0.0</span>
          <span className="text-emerald-400">STATUS: HEALTHY</span>
        </div>
      </div>
    </aside>
  );
};

export default AdminSidebar;
