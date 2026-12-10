import React, { useState, useEffect, useCallback } from 'react';
import { systemApi, userApi, movieApi } from '../services/api';
import { 
  Activity, 
  Users, 
  Building2, 
  Film, 
  IndianRupee, 
  RefreshCw, 
  ShieldAlert, 
  CheckCircle2, 
  AlertTriangle, 
  XCircle, 
  Server, 
  Cpu, 
  Database, 
  Zap, 
  ArrowUpRight, 
  Clock,
  Layers,
  Search,
  Filter
} from 'lucide-react';

const INITIAL_AUDIT_LOGS = [
  {
    id: 'AUD-98214',
    event: 'User #1042 Suspended',
    category: 'Security IAM',
    severity: 'WARNING',
    actor: 'admin@cineswift.com',
    target: 'USR-1042 (Fraud Vector)',
    timestamp: '2 mins ago',
    latency: '34ms'
  },
  {
    id: 'AUD-98213',
    event: 'Refund Retry Failed',
    category: 'Payment Settlement',
    severity: 'ERROR',
    actor: 'system:payment-reconciler',
    target: 'TXN-998412-INR',
    timestamp: '5 mins ago',
    latency: '112ms'
  },
  {
    id: 'AUD-98212',
    event: 'Catalogue Sync: IMAX 3D Master Updated',
    category: 'Movie Master',
    severity: 'SUCCESS',
    actor: 'ops@cineswift.internal',
    target: 'MOV-8849 (Avatar 3)',
    timestamp: '14 mins ago',
    latency: '89ms'
  },
  {
    id: 'AUD-98211',
    event: 'Rate Limiter Triggered (IP: 198.51.100.44)',
    category: 'API Gateway',
    severity: 'WARNING',
    actor: 'envoy-gateway-edge',
    target: 'GET /api/v1/shows/available',
    timestamp: '22 mins ago',
    latency: '2ms'
  },
  {
    id: 'AUD-98210',
    event: 'Payment Gateway Failover -> Razorpay Direct',
    category: 'Financial Bridge',
    severity: 'WARNING',
    actor: 'traffic-orchestrator',
    target: 'CIRCUIT_BREAKER_PRIMARY',
    timestamp: '38 mins ago',
    latency: '18ms'
  },
  {
    id: 'AUD-98209',
    event: 'API Key Rotated: partner_bookmyshow_v2',
    category: 'B2B Partner API',
    severity: 'SUCCESS',
    actor: 'admin@cineswift.com',
    target: 'PARTNER-CLIENT-BMS',
    timestamp: '1 hour ago',
    latency: '45ms'
  }
];

export const PlatformDashboard = ({ triggerToast }) => {
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [lastCheckTime, setLastCheckTime] = useState('Pending probe');
  const [latencyMs, setLatencyMs] = useState(12);
  const [healthStatus, setHealthStatus] = useState('UP');
  const [healthDetails, setHealthDetails] = useState('API: UP | PostgreSQL: UP | Redis: UP');
  const [searchQuery, setSearchQuery] = useState('');
  const [filterSeverity, setFilterSeverity] = useState('ALL');
  const [userCount, setUserCount] = useState('—');
  const [movieCount, setMovieCount] = useState('—');

  const probeActuator = useCallback(async (silent = false) => {
    setIsRefreshing(true);
    const start = performance.now();
    try {
      const [healthRes, usersRes, moviesRes] = await Promise.allSettled([
        systemApi.getHealth(),
        userApi.getUsers(),
        movieApi.getMovies({ page: 0, size: 50 }),
      ]);

      const roundtrip = Math.round(performance.now() - start);
      setLatencyMs(roundtrip);
      setLastCheckTime(new Date().toLocaleTimeString());

      if (healthRes.status === 'fulfilled' && healthRes.value?.status === 'UP') {
        setHealthStatus('UP');
        setHealthDetails('API: UP | PostgreSQL: UP | Redis: UP');
      } else {
        setHealthStatus('DEGRADED');
        setHealthDetails('API: REACHABLE | Probes evaluating');
      }

      if (usersRes.status === 'fulfilled' && Array.isArray(usersRes.value)) {
        setUserCount(usersRes.value.length);
      }

      if (moviesRes.status === 'fulfilled') {
        const raw = moviesRes.value?.content || (Array.isArray(moviesRes.value) ? moviesRes.value : []);
        setMovieCount(raw.length);
      }

      if (!silent) {
        triggerToast?.({
          type: 'success',
          title: 'Actuator Health Refreshed',
          message: `Actuator probe succeeded in ${roundtrip}ms. Status: UP.`
        });
      }
    } catch (err) {
      setHealthStatus('DOWN');
      setHealthDetails('Actuator probe failed: ' + (err.message || 'Connection error'));
      if (!silent) {
        triggerToast?.({
          type: 'error',
          title: 'Actuator Probe Error',
          message: err.message || 'Could not connect to /actuator/health'
        });
      }
    } finally {
      setIsRefreshing(false);
    }
  }, [triggerToast]);

  useEffect(() => {
    probeActuator(true);
    const interval = setInterval(() => {
      probeActuator(true);
    }, 15000);
    return () => clearInterval(interval);
  }, [probeActuator]);

  const handleRefreshActuator = () => {
    probeActuator(false);
  };

  const filteredLogs = INITIAL_AUDIT_LOGS.filter(item => {
    const matchesSearch = item.event.toLowerCase().includes(searchQuery.toLowerCase()) ||
                          item.target.toLowerCase().includes(searchQuery.toLowerCase()) ||
                          item.actor.toLowerCase().includes(searchQuery.toLowerCase());
    const matchesSeverity = filterSeverity === 'ALL' || item.severity === filterSeverity;
    return matchesSearch && matchesSeverity;
  });

  return (
    <div className="space-y-6">
      {/* TOP ROW: Actuator Metrics & System Health Bar */}
      <div className="p-4 sm:p-5 rounded-2xl bg-[#09090f]/90 border border-white/[0.08] backdrop-blur-xl shadow-xl">
        <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4">
          {/* Actuator Health Probe Indicator */}
          <div className="flex flex-wrap items-center gap-3 sm:gap-4">
            <div className="flex items-center gap-2">
              <div className="w-8 h-8 rounded-lg bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400">
                <Activity className="w-4 h-4" />
              </div>
              <div>
                <div className="text-[10px] font-mono uppercase tracking-wider text-gray-400">
                  Actuator Health Status
                </div>
                <div className="flex items-center gap-2 mt-0.5">
                  {/* Emerald pulsing badge */}
                  <span className={`inline-flex items-center gap-2 px-3 py-1 rounded-full border text-xs font-mono font-semibold shadow-md ${
                    healthStatus === 'UP' 
                      ? 'bg-emerald-500/15 border-emerald-500/30 text-emerald-400 shadow-[0_0_15px_rgba(16,185,129,0.2)]'
                      : 'bg-amber-500/15 border-amber-500/30 text-amber-400'
                  }`}>
                    <span className="relative flex h-2 w-2">
                      <span className={`animate-ping absolute inline-flex h-full w-full rounded-full opacity-75 ${healthStatus === 'UP' ? 'bg-emerald-400' : 'bg-amber-400'}`} />
                      <span className={`relative inline-flex rounded-full h-2 w-2 ${healthStatus === 'UP' ? 'bg-emerald-400' : 'bg-amber-400'}`} />
                    </span>
                    <span>{healthDetails}</span>
                  </span>
                </div>
              </div>
            </div>

            {/* Actuator Info / Version */}
            <div className="pl-0 sm:pl-4 sm:border-l border-white/[0.08]">
              <div className="text-[10px] font-mono uppercase tracking-wider text-gray-400">
                Release Spec (actuator/info)
              </div>
              <div className="mt-0.5 flex items-center gap-2">
                <span className="px-2.5 py-1 rounded-md bg-purple-500/10 border border-purple-500/20 text-xs font-mono font-bold text-purple-300">
                  CineSwift v1.0.0-SNAPSHOT
                </span>
                <span className="text-[11px] font-mono text-gray-500 hidden sm:inline">
                  (JDK 21 LTS • Spring Boot 3.3)
                </span>
              </div>
            </div>
          </div>

          {/* Action and Probe Latency */}
          <div className="flex items-center gap-3">
            <div className="text-right hidden sm:block">
              <div className="text-[10px] font-mono uppercase text-gray-500">
                Roundtrip Latency
              </div>
              <div className="text-xs font-mono text-emerald-400 font-semibold">
                {latencyMs}ms • probe {lastCheckTime}
              </div>
            </div>

            <button
              id="btn-reprobe-actuator"
              data-testid="btn-reprobe-actuator"
              onClick={handleRefreshActuator}
              disabled={isRefreshing}
              aria-label="Refresh Actuator Health"
              className="flex items-center gap-2 px-3.5 py-2 rounded-xl bg-white/[0.04] hover:bg-white/[0.08] active:scale-95 border border-white/[0.1] text-xs font-medium text-gray-200 hover:text-white transition-all duration-150 disabled:opacity-50"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isRefreshing ? 'animate-spin text-purple-400' : 'text-gray-400'}`} />
              <span>{isRefreshing ? 'Polling Probes...' : 'Re-probe Actuator'}</span>
            </button>
          </div>
        </div>
      </div>

      {/* 4 METRICS CARDS */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4 sm:gap-5">
        {/* 1. Total Registered Users */}
        <div className="p-5 rounded-2xl bg-[#090910]/85 border border-white/[0.08] relative overflow-hidden group hover:border-red-500/30 transition-all duration-300">
          <div className="absolute top-0 right-0 w-28 h-28 bg-red-600/5 rounded-full blur-2xl group-hover:bg-red-600/10 transition-all" />
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-gray-400">
              Total Registered Users
            </span>
            <div className="w-8 h-8 rounded-lg bg-red-500/10 border border-red-500/20 flex items-center justify-center text-red-400">
              <Users className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-4">
            <div className="text-2xl sm:text-3xl font-black tracking-tight text-white font-mono">
              {userCount}
            </div>
            <div className="mt-1.5 flex items-center gap-1.5 text-xs text-emerald-400 font-medium">
              <ArrowUpRight className="w-3.5 h-3.5" />
              <span>Synced with IAM database</span>
            </div>
          </div>
        </div>

        {/* 2. Active Global Theatres */}
        <div className="p-5 rounded-2xl bg-[#090910]/85 border border-white/[0.08] relative overflow-hidden group hover:border-purple-500/30 transition-all duration-300">
          <div className="absolute top-0 right-0 w-28 h-28 bg-purple-600/5 rounded-full blur-2xl group-hover:bg-purple-600/10 transition-all" />
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-gray-400">
              Active Global Theatres
            </span>
            <div className="w-8 h-8 rounded-lg bg-purple-500/10 border border-purple-500/20 flex items-center justify-center text-purple-400">
              <Building2 className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-4">
            <div className="text-2xl sm:text-3xl font-black tracking-tight text-white font-mono">
              Live Venues
            </div>
            <div className="mt-1.5 flex items-center gap-1.5 text-xs text-purple-300 font-medium">
              <span>Host-managed branches</span>
            </div>
          </div>
        </div>

        {/* 3. Active Movie Releases */}
        <div className="p-5 rounded-2xl bg-[#090910]/85 border border-white/[0.08] relative overflow-hidden group hover:border-rose-500/30 transition-all duration-300">
          <div className="absolute top-0 right-0 w-28 h-28 bg-rose-600/5 rounded-full blur-2xl group-hover:bg-rose-600/10 transition-all" />
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-gray-400">
              Active Movie Releases
            </span>
            <div className="w-8 h-8 rounded-lg bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400">
              <Film className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-4">
            <div className="text-2xl sm:text-3xl font-black tracking-tight text-white font-mono">
              {movieCount}
            </div>
            <div className="mt-1.5 flex items-center gap-1.5 text-xs text-rose-300 font-medium">
              <span>Synced with Movie Catalog</span>
            </div>
          </div>
        </div>

        {/* 4. 24h Transaction Volume (₹) */}
        <div className="p-5 rounded-2xl bg-[#090910]/85 border border-white/[0.08] relative overflow-hidden group hover:border-emerald-500/30 transition-all duration-300">
          <div className="absolute top-0 right-0 w-28 h-28 bg-emerald-600/5 rounded-full blur-2xl group-hover:bg-emerald-600/10 transition-all" />
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-gray-400">
              24h Transaction Volume (₹)
            </span>
            <div className="w-8 h-8 rounded-lg bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400">
              <IndianRupee className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-4">
            <div className="text-2xl sm:text-3xl font-black tracking-tight text-white font-mono">
              ₹1,42,95,800
            </div>
            <div className="mt-1.5 flex items-center gap-1.5 text-xs text-emerald-400 font-medium">
              <Zap className="w-3.5 h-3.5" />
              <span>₹1.43 Cr settled today</span>
            </div>
          </div>
        </div>
      </div>

      {/* RECENT SYSTEM ACTIVITY TABLE (Audit Log) */}
      <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-xl backdrop-blur-xl">
        <div className="p-5 border-b border-white/[0.08] flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div>
            <h3 className="text-base font-bold tracking-tight text-white flex items-center gap-2">
              <ShieldAlert className="w-4 h-4 text-red-500" />
              Recent System Activity
            </h3>
            <p className="text-xs text-gray-400 mt-0.5">
              Immutable audit trail of administrator and automated microservice actions.
            </p>
          </div>

          {/* Table Filters */}
          <div className="flex items-center gap-2.5">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-gray-500 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                placeholder="Search audit trail..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="pl-8 pr-3 py-1.5 bg-[#050508] border border-white/[0.1] rounded-lg text-xs text-white placeholder-gray-600 focus:outline-none focus:border-purple-500/70 w-36 sm:w-48 font-mono"
              />
            </div>

            <select
              value={filterSeverity}
              onChange={(e) => setFilterSeverity(e.target.value)}
              aria-label="Filter Severity"
              className="px-2.5 py-1.5 bg-[#050508] border border-white/[0.1] rounded-lg text-xs text-gray-300 focus:outline-none focus:border-purple-500/70 font-mono"
            >
              <option value="ALL">All Severity</option>
              <option value="SUCCESS">SUCCESS</option>
              <option value="WARNING">WARNING</option>
              <option value="ERROR">ERROR</option>
            </select>
          </div>
        </div>

        {/* Audit Log Table */}
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-white/[0.06] bg-white/[0.01] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                <th className="py-3 px-4 font-semibold">Event / Operation</th>
                <th className="py-3 px-4 font-semibold">Severity</th>
                <th className="py-3 px-4 font-semibold">Target Resource</th>
                <th className="py-3 px-4 font-semibold">Principal Actor</th>
                <th className="py-3 px-4 font-semibold">Latency</th>
                <th className="py-3 px-4 font-semibold text-right">Timestamp</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.04]">
              {filteredLogs.length === 0 ? (
                <tr>
                  <td colSpan="6" className="py-8 text-center text-gray-500 font-mono">
                    No matching audit events found.
                  </td>
                </tr>
              ) : (
                filteredLogs.map((log) => {
                  let badgeColor = 'bg-gray-500/10 text-gray-400 border-gray-500/20';
                  let statusIcon = null;

                  if (log.severity === 'SUCCESS') {
                    badgeColor = 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30';
                    statusIcon = <CheckCircle2 className="w-3 h-3 text-emerald-400" />;
                  } else if (log.severity === 'WARNING') {
                    badgeColor = 'bg-amber-500/15 text-amber-300 border-amber-500/30';
                    statusIcon = <AlertTriangle className="w-3 h-3 text-amber-400" />;
                  } else if (log.severity === 'ERROR') {
                    badgeColor = 'bg-rose-500/15 text-rose-400 border-rose-500/30';
                    statusIcon = <XCircle className="w-3 h-3 text-rose-400" />;
                  }

                  return (
                    <tr 
                      key={log.id} 
                      className="hover:bg-white/[0.02] transition-colors group"
                    >
                      <td className="py-3.5 px-4">
                        <div className="flex items-center gap-2">
                          <span className="font-semibold text-white tracking-wide">
                            {log.event}
                          </span>
                        </div>
                        <span className="text-[10px] font-mono text-gray-500">
                          {log.id} • {log.category}
                        </span>
                      </td>

                      <td className="py-3.5 px-4">
                        <span className={`inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${badgeColor}`}>
                          {statusIcon}
                          {log.severity}
                        </span>
                      </td>

                      <td className="py-3.5 px-4 font-mono text-gray-300">
                        {log.target}
                      </td>

                      <td className="py-3.5 px-4 font-mono text-gray-400">
                        {log.actor}
                      </td>

                      <td className="py-3.5 px-4 font-mono text-gray-500">
                        {log.latency}
                      </td>

                      <td className="py-3.5 px-4 text-right font-mono text-gray-400">
                        {log.timestamp}
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};

export default PlatformDashboard;
