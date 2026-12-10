import React, { useState } from 'react';
import {
  X,
  AlertTriangle,
  RotateCcw,
  CheckCircle2,
  Ticket,
} from 'lucide-react';

const QUICK_REASONS = [
  'Change of travel plans',
  'Booked wrong date/time',
  'Personal emergency',
];

/**
 * CancelBookingModal
 * Authoritative Cancel Booking & Refund Request Modal aligning with CancelBookingRequest
 */
export default function CancelBookingModal({
  isOpen,
  onClose,
  booking,
  onConfirmCancel,
}) {
  const [reason, setReason] = useState('Change of travel plans');
  const [error, setError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  if (!isOpen || !booking) return null;

  const totalRefund =
    booking.totalPaid || booking.totalAmount || booking.ticketsSubtotal || 0;

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');

    const trimmed = reason.trim();
    if (!trimmed) {
      setError('Cancellation reason is required');
      return;
    }

    if (trimmed.length > 100) {
      setError('Cancellation reason cannot exceed 100 characters');
      return;
    }

    setIsSubmitting(true);
    try {
      await onConfirmCancel(booking.bookingId || booking.id || booking.bookingReference, trimmed);
      onClose();
    } catch (err) {
      setError(err.message || 'Failed to cancel booking');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-[120] flex items-center justify-center p-4 bg-black/85 backdrop-blur-md overflow-y-auto"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-labelledby="cancel-booking-title"
    >
      <div
        className="relative w-full max-w-lg my-8 rounded-3xl bg-slate-900 border border-white/10 shadow-2xl shadow-black/80 p-6 sm:p-7 space-y-5 text-slate-100"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-rose-500/20 border border-rose-500/30 flex items-center justify-center text-rose-400">
              <RotateCcw className="w-5 h-5" />
            </div>
            <div>
              <h2
                id="cancel-booking-title"
                className="text-base sm:text-lg font-black text-white tracking-wide"
              >
                Cancel Booking &amp; Request Refund
              </h2>
              <p className="text-xs text-slate-400">
                Booking Reference: {booking.bookingReference || booking.id}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close cancellation modal"
            className="p-2 rounded-xl text-slate-400 hover:text-white hover:bg-white/10 transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Booking Details Summary */}
        <div className="rounded-2xl bg-white/5 border border-white/10 p-4 space-y-2 text-xs">
          <div className="flex items-center justify-between">
            <span className="font-extrabold text-white text-sm">
              {booking.movieTitle}
            </span>
            <span className="text-emerald-400 font-bold text-sm">
              Refund: ₹{totalRefund}
            </span>
          </div>
          <p className="text-slate-400">
            {booking.cinemaName} • {booking.showtimeTime} • Seats:{' '}
            <span className="text-slate-200 font-semibold">
              {(booking.seatIds || []).join(', ')}
            </span>
          </p>
          <p className="text-[11px] text-slate-400">
            All held seats will be released back to general availability immediately.
          </p>
        </div>

        {/* Cancellation Reason Form */}
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="space-y-2">
            <label
              htmlFor="cancellation-reason-input"
              className="text-xs font-bold uppercase tracking-wider text-slate-300 block"
            >
              Reason for Cancellation <span className="text-rose-400">*</span>
            </label>

            {/* Quick-selection pills */}
            <div className="flex flex-wrap gap-2">
              {QUICK_REASONS.map((r) => (
                <button
                  key={r}
                  type="button"
                  onClick={() => {
                    setReason(r);
                    setError('');
                  }}
                  className={`px-3 py-1.5 rounded-xl text-xs font-semibold transition-all cursor-pointer ${
                    reason === r
                      ? 'bg-rose-500 text-white shadow-md shadow-rose-500/25 border border-rose-400'
                      : 'bg-white/5 text-slate-300 hover:bg-white/10 border border-white/10'
                  }`}
                >
                  {r}
                </button>
              ))}
            </div>

            {/* Input with character counter */}
            <div className="relative">
              <input
                id="cancellation-reason-input"
                type="text"
                value={reason}
                maxLength={100}
                onChange={(e) => {
                  setReason(e.target.value);
                  if (error) setError('');
                }}
                placeholder="Type reason for cancellation..."
                className="w-full px-3.5 py-2.5 rounded-xl bg-black/40 border border-white/15 text-white placeholder-slate-500 text-xs focus:outline-none focus:border-rose-500 transition-colors pr-16"
              />
              <span className="absolute right-3 top-2.5 text-[10px] font-mono text-slate-500">
                {reason.length}/100
              </span>
            </div>

            {error && (
              <p className="text-xs text-rose-400 font-medium">{error}</p>
            )}
          </div>

          <div className="rounded-xl bg-amber-500/10 border border-amber-500/20 p-3 text-[11px] text-amber-300 flex items-start gap-2">
            <AlertTriangle className="w-4 h-4 shrink-0 text-amber-400 mt-0.5" />
            <span>
              Cancellation is irrevocable. A 100% full refund of ₹{totalRefund}{' '}
              will be credited immediately under Refund Status: COMPLETED.
            </span>
          </div>

          <div className="flex items-center justify-end gap-2.5 pt-2 border-t border-white/10">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 rounded-xl text-xs font-semibold text-slate-300 hover:text-white bg-white/5 hover:bg-white/10 transition-colors"
            >
              Keep Booking
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-5 py-2 rounded-xl text-xs font-bold text-white bg-rose-600 hover:bg-rose-700 transition-colors shadow-lg shadow-rose-600/30 flex items-center gap-1.5"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Confirm &amp; Refund ₹{totalRefund}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
