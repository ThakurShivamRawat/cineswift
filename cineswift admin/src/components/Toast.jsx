import React, { useEffect } from 'react';
import { CheckCircle2, AlertTriangle, XCircle, Info, X } from 'lucide-react';

export const Toast = ({ toast, onClose }) => {
  if (!toast) return null;

  useEffect(() => {
    const timer = setTimeout(() => {
      onClose();
    }, toast.duration || 4000);
    return () => clearTimeout(timer);
  }, [toast, onClose]);

  const icons = {
    success: <CheckCircle2 className="w-5 h-5 text-emerald-400 shrink-0" />,
    error: <XCircle className="w-5 h-5 text-rose-500 shrink-0" />,
    warning: <AlertTriangle className="w-5 h-5 text-amber-400 shrink-0" />,
    info: <Info className="w-5 h-5 text-purple-400 shrink-0" />
  };

  const borders = {
    success: 'border-emerald-500/40 shadow-[0_0_20px_rgba(16,185,129,0.15)]',
    error: 'border-rose-500/40 shadow-[0_0_20px_rgba(244,63,94,0.15)]',
    warning: 'border-amber-500/40 shadow-[0_0_20px_rgba(245,158,11,0.15)]',
    info: 'border-purple-500/40 shadow-[0_0_20px_rgba(168,85,247,0.15)]'
  };

  const currentIcon = icons[toast.type] || icons.info;
  const currentBorder = borders[toast.type] || borders.info;

  return (
    <div
      role="status"
      aria-live="polite"
      className={`fixed top-5 right-5 z-50 flex items-start gap-3 p-4 rounded-xl bg-[#0d0d14]/95 backdrop-blur-xl border ${currentBorder} text-white max-w-md w-full transition-all duration-300 transform translate-y-0 opacity-100 shadow-2xl animate-in fade-in slide-in-from-top-4`}
    >
      <div className="mt-0.5">{currentIcon}</div>
      <div className="flex-1 pr-2">
        {toast.title && (
          <h4 className="text-sm font-semibold tracking-wide text-gray-100">
            {toast.title}
          </h4>
        )}
        <p className="text-xs text-gray-300 mt-0.5 leading-relaxed">
          {toast.message}
        </p>
      </div>
      <button
        onClick={onClose}
        aria-label="Close notification"
        className="text-gray-400 hover:text-white p-1 rounded-lg hover:bg-white/10 transition-colors"
      >
        <X className="w-4 h-4" />
      </button>
    </div>
  );
};

export default Toast;
