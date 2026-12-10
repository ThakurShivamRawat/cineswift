import React, { useState, useEffect, useMemo } from 'react';
import {
  ArrowLeft,
  Clock,
  ShieldCheck,
  Zap,
  Loader2,
  CheckCircle,
  AlertCircle,
  Check,
  Lock,
} from 'lucide-react';
import api from '../services/api';

function formatCountdown(seconds) {
  const safe = Math.max(0, Number(seconds) || 0);
  const mins = String(Math.floor(safe / 60)).padStart(2, '0');
  const secs = String(safe % 60).padStart(2, '0');
  return `${mins}:${secs}`;
}

function generateBookingReference() {
  const chars = '0123456789ABCDEF';
  let ref = '';
  for (let i = 0; i < 8; i++) {
    ref += chars[Math.floor(Math.random() * chars.length)];
  }
  return `CS-BKG-${ref}`;
}

function generateTicketNumber() {
  const chars = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  let tkt = '';
  for (let i = 0; i < 32; i++) {
    tkt += chars[Math.floor(Math.random() * chars.length)];
  }
  return `TKT-${tkt}`;
}

function generateUUID() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

/**
 * CineSwift Customer Checkout Modal
 * Clean, single-option Instant Payment flow with immediate permanent reservation
 */
export default function CheckoutModal({
  draft,
  currentUser,
  onBackToSeatMap,
  onConfirmPaymentComplete,
  onShowToast,
  onLockExpired,
  onReleaseHold,
}) {
  const [lockTimeRemaining, setLockTimeRemaining] = useState(
    Math.max(10, draft?.lockTimeRemaining || 599)
  );
  const [isProcessing, setIsProcessing] = useState(false);
  const [paymentError, setPaymentError] = useState(null);
  const [existingBookingId, setExistingBookingId] = useState(() => draft?.bookingId || null);

  // Authoritative IDs & State Flow
  const [bookingReference] = useState(() => draft?.bookingReference || generateBookingReference());
  const [holdId] = useState(() => draft?.holdId || generateUUID());
  const [bookingStatus, setBookingStatus] = useState('PENDING_PAYMENT');
  const [idempotencyKey] = useState(() => generateUUID());

  // Exact sum of seat section prices
  const totalAmount = useMemo(() => {
    if (!draft) return 0;
    if (typeof draft.totalAmount === 'number') return draft.totalAmount;
    if (typeof draft.ticketsSubtotal === 'number') return draft.ticketsSubtotal;
    if (Array.isArray(draft.selectedSeats)) {
      return draft.selectedSeats.reduce((sum, s) => sum + (s.price || 0), 0);
    }
    return 0;
  }, [draft]);

  // Formatted human-readable seat summary (e.g. SILVER - A1, SILVER - A2)
  const formattedSeatSummary = useMemo(() => {
    if (Array.isArray(draft?.selectedSeats) && draft.selectedSeats.length > 0) {
      return draft.selectedSeats
        .map((s) => {
          const seatName = s.id || (s.row && s.number ? `${s.row}${s.number}` : `Seat ${s.realSeatId || ''}`);
          return s.tierTitle ? `${s.tierTitle} - ${seatName}` : seatName;
        })
        .join(', ');
    }
    if (Array.isArray(draft?.seatIds) && draft.seatIds.length > 0) {
      return draft.seatIds.join(', ');
    }
    return 'None selected';
  }, [draft]);

  // Sync timer when fresh draft arrives
  useEffect(() => {
    setLockTimeRemaining(Math.max(10, draft?.lockTimeRemaining || 599));
    setIsProcessing(false);
  }, [draft?.lockedAtIso]);

  // Keep Redis seat hold countdown ticking live inside Checkout
  useEffect(() => {
    if (!draft) return undefined;
    const timer = setInterval(() => {
      setLockTimeRemaining((prev) => {
        if (prev <= 1) return 0;
        return prev - 1;
      });
    }, 1000);
    return () => clearInterval(timer);
  }, [draft]);

  // Handle Redis expiry during checkout
  useEffect(() => {
    if (lockTimeRemaining === 0 && draft) {
      if (onLockExpired) {
        onLockExpired();
      }
    }
  }, [lockTimeRemaining, draft, onLockExpired]);

  if (!draft) return null;

  const handleManualReleaseHold = async () => {
    try {
      const showId =
        draft.showId ||
        draft.show?.showId ||
        draft.show?.id ||
        draft.selectedShow?.showId ||
        draft.showtime?.showId ||
        1;
      const currentHoldId = draft.holdId || holdId;
      await api.bookings.releaseHold(showId, currentHoldId);
    } catch {
      // Ignore network / offline errors
    }
    if (onReleaseHold) {
      onReleaseHold();
    } else if (onBackToSeatMap) {
      onBackToSeatMap();
    }
    if (onShowToast) {
      onShowToast('Seat hold released.', 'info');
    }
  };

  const executeSuccess = (activeRef = bookingReference, ticketNum = null, bkgId = null, backendBooking = null) => {
    const tierNames = Array.from(
      new Set((draft.selectedSeats || []).map((s) => s.tierKey || s.tierTitle))
    ).filter(Boolean).join(', ');

    const ticketNumber = ticketNum || generateTicketNumber();

    const formattedSeatIds = Array.isArray(backendBooking?.seats) && backendBooking.seats.length > 0
      ? backendBooking.seats.map((s) => s.seatLabel || (s.rowName && s.seatPosition ? `${s.rowName}${s.seatPosition}` : `Seat ${s.seatId}`))
      : (draft.seatIds || []);

    const formattedSelectedSeats = Array.isArray(backendBooking?.seats) && backendBooking.seats.length > 0
      ? backendBooking.seats.map((s) => ({
          id: s.seatLabel || (s.rowName && s.seatPosition ? `${s.rowName}${s.seatPosition}` : `Seat ${s.seatId}`),
          realSeatId: s.seatId,
          tierTitle: s.sectionName || 'Standard',
          price: s.price,
        }))
      : (draft.selectedSeats || []);

    const bookingRecord = {
      id: activeRef,
      bookingId: bkgId,
      bookingReference: activeRef,
      ticketNumber,
      ticketStatus: 'ACTIVE',
      bookingStatus: 'CONFIRMED',
      status: 'CONFIRMED',
      paymentStatus: 'SUCCEEDED',
      refundStatus: 'NONE',
      holdId: draft.holdId || holdId,
      idempotencyKey,
      bookedAt: new Date().toISOString(),
      userEmail: currentUser?.email || '',
      userName: currentUser?.fullName || 'Guest',
      movieId: draft.movieId,
      movieTitle: draft.movieTitle,
      certification: draft.certification,
      posterImage: draft.posterImage,
      cinemaId: draft.cinemaId,
      cinemaName: draft.cinemaName,
      cinemaAddress: draft.cinemaAddress,
      city: draft.city,
      dateIso: draft.dateIso,
      dateLabel: draft.dateLabel,
      showtimeTime: draft.showtimeTime,
      format: draft.showtimeFormat || draft.format,
      language: draft.language,
      screenLabel: draft.screenLabel || `AUDI 0${((draft.cinemaName?.length || 2) % 4) + 1}`,
      selectedSeats: formattedSelectedSeats,
      seatIds: formattedSeatIds,
      seatTiersSummary: tierNames || 'STANDARD',
      ticketsSubtotal: totalAmount,
      totalAmount,
      totalPaid: totalAmount,
      paymentMethod: 'Instant Sandbox Payment (SUCCESS)',
    };

    if (onConfirmPaymentComplete) {
      onConfirmPaymentComplete(bookingRecord);
    }
  };

  const handleConfirmPayment = async () => {
    if (isProcessing) return;
    setIsProcessing(true);
    setPaymentError(null);

    try {
      // Robust showId resolution across possible draft structures
      const showId =
        draft.showId ||
        draft.show?.showId ||
        draft.show?.id ||
        draft.selectedShow?.showId ||
        draft.showtime?.showId ||
        9;

      if (!showId) {
        throw new Error('Show identifier is missing from reservation draft');
      }

      const currentHoldId = draft.holdId || holdId;
      if (!currentHoldId) {
        throw new Error('Hold session identifier is missing from reservation draft');
      }

      // Step 1: Create or reuse booking: POST /api/shows/{showId}/bookings
      let backendBooking = null;
      let activeBookingId = draft.bookingId || existingBookingId;

      if (!activeBookingId) {
        const bookingKey = generateUUID();
        backendBooking = await api.bookings.createBooking(showId, currentHoldId, bookingKey);
        if (!backendBooking || !backendBooking.bookingId) {
          throw new Error('Backend did not return a valid booking record');
        }
        activeBookingId = backendBooking.bookingId;
        setExistingBookingId(activeBookingId);
      } else {
        try {
          backendBooking = await api.bookings.getBookingById(activeBookingId);
        } catch {
          // ignore fallback
        }
      }

      const activeRef = backendBooking?.bookingReference || bookingReference;
      setBookingStatus(backendBooking?.bookingStatus || 'PENDING_PAYMENT');

      // Step 2: Initiate Payment: POST /api/payments
      const backendPayment = await api.payments.initiatePayment({
        bookingId: activeBookingId,
        idempotencyKey,
      });
      if (!backendPayment || !backendPayment.paymentId) {
        throw new Error('Backend did not return a valid payment record');
      }

      const activePaymentId = backendPayment.paymentId;

      // Step 3: Simulate Instant Payment: POST /api/payments/{paymentId}/simulate (SUCCESS)
      await api.payments.simulatePayment(activePaymentId, {
        outcome: 'SUCCESS',
      });

      // Step 4: Fetch confirmed ticket and fresh booking
      let ticketRes = null;
      try {
        ticketRes = await api.tickets.getTicketForBooking(activeBookingId);
      } catch (tErr) {
        console.warn('Ticket fetch after payment returned error, will use booking fallback:', tErr);
      }

      let confirmedBooking = backendBooking;
      try {
        confirmedBooking = await api.bookings.getBookingById(activeBookingId);
      } catch (bErr) {
        console.warn('Booking fetch after payment warning:', bErr);
      }

      // Step 5: Refresh inventory cache for show
      try {
        await api.shows.getShowInventory(showId);
      } catch (invErr) {
        console.warn('Post-payment inventory refresh warning:', invErr);
      }

      if (onShowToast) {
        onShowToast('Payment successful! Your seats are permanently booked.', 'success');
      }

      executeSuccess(activeRef, ticketRes?.ticketNumber, activeBookingId, confirmedBooking);
    } catch (err) {
      const errMsg = err?.message || 'Payment processing failed';
      setPaymentError(`Transaction Error: ${errMsg}`);
      if (onShowToast) {
        onShowToast(errMsg, 'error');
      }
    } finally {
      setIsProcessing(false);
    }
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Checkout for ${draft.movieTitle}`}
      className="fixed inset-0 z-50 bg-[#0A0D14] text-slate-100 flex flex-col"
    >
      {/* Top Checkout Header with Live Redis Timer & Release Hold */}
      <header className="bg-[#0F1420] border-b border-white/10 shrink-0">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-8 py-3.5 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3 sm:gap-5 min-w-0">
            <button
              type="button"
              disabled={isProcessing}
              onClick={() => onBackToSeatMap && onBackToSeatMap()}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-xs sm:text-sm font-semibold text-slate-200 hover:text-white transition-colors shrink-0 cursor-pointer disabled:opacity-50"
            >
              <ArrowLeft className="w-4 h-4" />
              <span>Back to Seats</span>
            </button>

            <div className="min-w-0">
              <h1 className="text-base sm:text-xl font-extrabold text-white truncate">
                Review &amp; Pay
              </h1>
              <p className="text-xs text-slate-400 truncate">
                {draft.movieTitle} • {draft.cinemaName} • {draft.showtimeTime}
              </p>
            </div>
          </div>

          {/* Right Header: Hold Timer + Release Hold */}
          <div className="flex items-center gap-2.5">
            <div
              aria-live="polite"
              className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl bg-amber-500/10 border border-amber-500/35 text-xs font-bold text-amber-300 shadow-lg shadow-amber-500/10"
            >
              <Clock className="w-4 h-4 text-amber-400 animate-pulse" />
              <span>
                Seats locked for you: {formatCountdown(lockTimeRemaining)}
              </span>
            </div>

            <button
              type="button"
              disabled={isProcessing}
              onClick={handleManualReleaseHold}
              aria-label="Release Hold"
              className="px-3.5 py-2 rounded-xl bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 text-xs font-bold text-rose-300 hover:text-white transition-all cursor-pointer disabled:opacity-50"
            >
              Release Hold
            </button>
          </div>
        </div>
      </header>

      {/* Main Two-Column Consumer Checkout Content */}
      <div className="flex-1 overflow-y-auto py-6 sm:py-8 px-4 sm:px-8">
        <div className="max-w-6xl mx-auto space-y-5">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 lg:gap-8 items-start">
            {/* LEFT COLUMN: Clean Single-Option Instant Payment Gateway Card */}
            <div className="lg:col-span-7 space-y-6">
              <section
                aria-label="Payment Gateway"
                className="rounded-3xl bg-[#0F1420] border border-white/10 p-5 sm:p-6 space-y-5"
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2.5">
                    <div className="w-10 h-10 rounded-xl bg-emerald-500/15 border border-emerald-500/30 flex items-center justify-center text-emerald-400">
                      <Zap className="w-5 h-5" />
                    </div>
                    <div>
                      <h2 className="text-base sm:text-lg font-extrabold text-white">
                        Instant Payment Gateway
                      </h2>
                      <p className="text-xs text-slate-400">
                        Secure 1-Click Instant Sandbox Checkout
                      </p>
                    </div>
                  </div>
                  <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-xs font-bold">
                    <CheckCircle className="w-3.5 h-3.5" />
                    <span>Instant Approval</span>
                  </span>
                </div>

                {/* Clean Consumer Payment Method Card */}
                <div className="p-4 rounded-2xl bg-[#161D2F]/80 border border-emerald-500/30 space-y-3">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-3">
                      <div className="w-10 h-10 rounded-xl bg-white/10 border border-white/10 flex items-center justify-center text-white font-bold text-xs tracking-wider">
                        UPI/CARD
                      </div>
                      <div>
                        <div className="text-sm font-bold text-white flex items-center gap-2">
                          <span>Instant UPI &amp; Credit / Debit Card</span>
                          <span className="px-1.5 py-0.5 rounded bg-emerald-500/20 text-emerald-300 text-[10px] font-bold">
                            Auto-Authorized
                          </span>
                        </div>
                        <p className="text-xs text-slate-400">
                          Zero delays • Immediate permanent seat confirmation &amp; QR ticket generation
                        </p>
                      </div>
                    </div>
                    <div className="w-6 h-6 rounded-full bg-emerald-500 flex items-center justify-center text-black shrink-0">
                      <Check className="w-4 h-4 stroke-[3]" />
                    </div>
                  </div>

                  <div className="pt-2 border-t border-white/10 flex flex-wrap items-center justify-between gap-2 text-[11px] text-slate-400">
                    <span className="flex items-center gap-1.5">
                      <Lock className="w-3.5 h-3.5 text-emerald-400" />
                      <span>256-Bit TLS Bank-Grade Encryption</span>
                    </span>
                    <span className="text-emerald-400 font-semibold">
                      Pre-approved Sandbox Gateway
                    </span>
                  </div>
                </div>

                {/* Informational Guidance Box */}
                <div className="p-4 rounded-2xl bg-white/5 border border-white/10 space-y-2 text-xs text-slate-300">
                  <p className="font-semibold text-white flex items-center gap-1.5">
                    <ShieldCheck className="w-4 h-4 text-emerald-400" />
                    <span>How Instant Booking Works</span>
                  </p>
                  <ul className="space-y-1.5 text-slate-400 text-[11px] list-disc list-inside">
                    <li>Your seats are currently locked under a live atomic hold session.</li>
                    <li>Clicking <strong>&quot;Pay ₹{totalAmount} &amp; Confirm Tickets&quot;</strong> triggers instant authorization.</li>
                    <li>Your booking is immediately marked <strong>CONFIRMED</strong> with a permanent active QR ticket.</li>
                    <li>Once confirmed, the seats are yours permanently and cannot be released or re-booked by anyone else.</li>
                  </ul>
                </div>

                {/* Transaction Error Alert */}
                {paymentError && (
                  <div
                    role="alert"
                    className="p-4 rounded-2xl bg-rose-500/10 border border-rose-500/40 text-rose-300 text-xs space-y-1.5"
                  >
                    <div className="flex items-center gap-2 font-bold text-rose-200">
                      <AlertCircle className="w-4 h-4 shrink-0 text-rose-400" />
                      <span>{paymentError}</span>
                    </div>
                    <p className="text-[11px] text-rose-300/80">
                      Please check your connection and click retry.
                    </p>
                  </div>
                )}
              </section>
            </div>

            {/* RIGHT COLUMN: Order Summary strictly equal to seat prices sum */}
            <aside className="lg:col-span-5 lg:sticky lg:top-6 rounded-3xl bg-[#0F1420] border border-white/15 p-5 sm:p-6 space-y-5 shadow-2xl">
              {/* Movie & Seat Card */}
              <div className="flex gap-3.5 pb-4 border-b border-white/10">
                <img
                  src={draft.posterImage}
                  alt={draft.movieTitle}
                  className="w-16 h-24 rounded-xl object-cover border border-white/10 shrink-0 bg-[#161D2F]"
                />
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <h2 className="text-base font-extrabold text-white leading-tight">
                      {draft.movieTitle}
                    </h2>
                    <span className="px-1.5 py-0.5 rounded bg-white/10 text-[10px] font-bold text-slate-200">
                      {draft.certification}
                    </span>
                  </div>
                  <p className="text-xs text-rose-400 font-semibold">
                    {draft.language} • {draft.showtimeFormat || draft.format}
                  </p>
                  <p className="text-xs text-slate-300">{draft.cinemaName}</p>
                  <p className="text-[11px] text-slate-400">
                    {draft.dateLabel} • {draft.showtimeTime}
                  </p>
                  <div className="pt-1">
                    <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-white/5 border border-white/10 text-xs font-bold text-white">
                      Seats: {formattedSeatSummary} ({draft.seatCount})
                    </span>
                  </div>
                </div>
              </div>

              {/* Authoritative Identifiers Box */}
              <div className="rounded-2xl bg-black/40 border border-white/10 p-3.5 space-y-2 text-xs">
                <div className="flex items-center justify-between">
                  <span className="text-slate-400 font-semibold">Booking Reference</span>
                  <span className="font-mono font-bold text-emerald-400">
                    {bookingReference}
                  </span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-slate-400 font-semibold">Status</span>
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-extrabold bg-amber-500/15 text-amber-300 border border-amber-500/30">
                    {bookingStatus}
                  </span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-slate-400 font-semibold">Payment Deadline</span>
                  <span className="font-mono font-bold text-amber-300">
                    {formatCountdown(lockTimeRemaining)}
                  </span>
                </div>
              </div>

              {/* Exact Amount Breakdown */}
              <div className="space-y-2.5 text-xs sm:text-sm">
                <div className="flex items-center justify-between text-slate-300">
                  <span>Tickets Subtotal ({draft.seatCount} seats)</span>
                  <span className="font-bold text-white">₹{totalAmount}</span>
                </div>

                <div className="pt-3 border-t border-white/10 flex items-center justify-between">
                  <span className="text-sm sm:text-base font-extrabold text-white">
                    Total Amount
                  </span>
                  <span className="text-lg sm:text-xl font-black text-emerald-400">
                    ₹{totalAmount}
                  </span>
                </div>
              </div>

              {/* Confirm Instant Payment CTA */}
              <button
                type="button"
                disabled={isProcessing}
                onClick={handleConfirmPayment}
                className="w-full py-3.5 px-4 rounded-2xl bg-gradient-to-r from-emerald-500 via-teal-500 to-indigo-600 hover:opacity-95 text-white font-bold text-sm shadow-xl shadow-emerald-500/25 transition-all flex items-center justify-center gap-2 cursor-pointer disabled:opacity-75 disabled:cursor-wait"
              >
                {isProcessing ? (
                  <>
                    <Loader2 className="w-4 h-4 animate-spin" />
                    <span>Authorizing Instant Payment...</span>
                  </>
                ) : (
                  <>
                    <Zap className="w-4 h-4" />
                    <span>Pay ₹{totalAmount} &amp; Confirm Tickets</span>
                  </>
                )}
              </button>
            </aside>
          </div>
        </div>
      </div>
    </div>
  );
}
