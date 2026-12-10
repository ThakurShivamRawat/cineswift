import React, { useEffect } from 'react';
import { CheckCircle2, AlertCircle, Info, X } from 'lucide-react';

/**
 * Consumer Notification Toast
 * Floating bottom-right glassmorphic notification with 3-second auto-dismiss.
 */
export default function Toast({ toast, onClose }) {
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => {
      onClose();
    }, 3000);
    return () => clearTimeout(timer);
  }, [toast, onClose]);

  if (!toast) return null;

  const message = typeof toast === 'string' ? toast : toast.message;
  const type = typeof toast === 'string' ? 'success' : toast.type || 'success';

  const isSuccess = type === 'success';
  const isError = type === 'error';
  const isInfo = type === 'info' || (!isSuccess && !isError);

  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed bottom-6 right-6 z-[130] max-w-sm sm:max-w-md transition-all duration-300"
    >
      <div className="flex items-center gap-3 px-4 py-3.5 rounded-2xl bg-[#0F1420]/95 backdrop-blur-xl border border-white/15 shadow-2xl shadow-black/60 text-slate-100">
        <div className="shrink-0">
          {isSuccess && <CheckCircle2 className="w-5 h-5 text-emerald-400" />}
          {isError && <AlertCircle className="w-5 h-5 text-rose-500" />}
          {isInfo && <Info className="w-5 h-5 text-indigo-400" />}
        </div>
        <p className="flex-1 text-xs sm:text-sm font-medium leading-snug pr-2">
          {message}
        </p>
        <button
          type="button"
          onClick={onClose}
          className="shrink-0 text-slate-400 hover:text-white transition-colors p-1 rounded-lg hover:bg-white/10 cursor-pointer"
          aria-label="Close notification"
        >
          <X className="w-4 h-4" />
        </button>
      </div>
    </div>
  );
}
