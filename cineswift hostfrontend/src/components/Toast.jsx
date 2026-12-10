import React, { useEffect } from 'react';
import { CheckCircle2, AlertTriangle, AlertCircle, Info, X } from 'lucide-react';

export default function Toast({ toast, onClose }) {
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => {
      onClose();
    }, 3000);
    return () => clearTimeout(timer);
  }, [toast, onClose]);

  if (!toast) return null;

  const { message, type = 'success' } = toast;

  const typeConfig = {
    success: {
      border: 'border-emerald-500/30',
      bg: 'bg-[#0F1420]/95',
      glow: 'shadow-[0_10px_30px_rgba(16,185,129,0.15)]',
      icon: <CheckCircle2 className="w-5 h-5 text-emerald-400 shrink-0" />,
      badge: 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20',
      label: 'Success',
    },
    error: {
      border: 'border-rose-500/30',
      bg: 'bg-[#0F1420]/95',
      glow: 'shadow-[0_10px_30px_rgba(244,63,94,0.15)]',
      icon: <AlertCircle className="w-5 h-5 text-rose-400 shrink-0" />,
      badge: 'bg-rose-500/10 text-rose-400 border border-rose-500/20',
      label: 'Error',
    },
    warning: {
      border: 'border-amber-500/30',
      bg: 'bg-[#0F1420]/95',
      glow: 'shadow-[0_10px_30px_rgba(245,158,11,0.15)]',
      icon: <AlertTriangle className="w-5 h-5 text-amber-400 shrink-0" />,
      badge: 'bg-amber-500/10 text-amber-400 border border-amber-500/20',
      label: 'Notice',
    },
    info: {
      border: 'border-indigo-500/30',
      bg: 'bg-[#0F1420]/95',
      glow: 'shadow-[0_10px_30px_rgba(99,102,241,0.15)]',
      icon: <Info className="w-5 h-5 text-indigo-400 shrink-0" />,
      badge: 'bg-indigo-500/10 text-indigo-400 border border-indigo-500/20',
      label: 'Update',
    },
  };

  const current = typeConfig[type] || typeConfig.success;

  return (
    <div
      role="status"
      aria-live="polite"
      className={`fixed bottom-6 right-6 z-50 flex items-center gap-3 p-4 rounded-2xl border backdrop-blur-xl ${current.bg} ${current.border} ${current.glow} max-w-md shadow-2xl transition-all duration-300 transform translate-y-0 opacity-100 animate-in fade-in slide-in-from-bottom-3`}
    >
      {current.icon}
      <div className="flex-1 text-sm font-medium text-slate-100 pr-2 leading-relaxed">
        {message}
      </div>
      <button
        type="button"
        onClick={onClose}
        aria-label="Close notification"
        className="text-slate-400 hover:text-slate-100 p-1 rounded-lg hover:bg-white/10 transition-colors"
      >
        <X className="w-4 h-4" />
      </button>
    </div>
  );
}
