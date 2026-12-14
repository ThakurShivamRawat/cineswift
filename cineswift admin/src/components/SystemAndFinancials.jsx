import React, { useState, useEffect, useCallback } from 'react';
import { 
  Settings, 
  Clock, 
  RotateCw, 
  CheckCircle2, 
  AlertTriangle, 
  XCircle, 
  ShieldAlert, 
  Save, 
  IndianRupee, 
  CreditCard, 
  Zap, 
  X, 
  RefreshCw, 
  Sliders, 
  DollarSign, 
  TrendingUp, 
  AlertCircle 
} from 'lucide-react';
import { systemApi } from '../services/api';

const normalizePayment = (p) => ({
  paymentId: String(p.paymentId),
  rawId: p.paymentId,
  bookingId: p.bookingId ? `BKG-${p.bookingId}` : '—',
  amount: `₹${Number(p.amount || 0).toFixed(2)}`,
  autoRefundAttempts: `${p.automaticRefundAttempts || 0}/3`,
  manualRefundAttempts: p.manualRefundAttempts || 0,
  lastFailureReason: p.lastRefundFailureReason || p.failureReason || 'GATEWAY_TIMEOUT',
  refundStatus: p.refundStatus || 'FAILED',
  customerEmail: p.userId ? `User #${p.userId}` : '—',
  gatewayRef: p.gatewayReference || p.idempotencyKey || '—',
});

export const SystemAndFinancials = ({ triggerToast }) => {
  // Global Reservation Settings State (GET / PUT /api/admin/reservation-settings)
  const [holdDurationSeconds, setHoldDurationSeconds] = useState(600);
  const [paymentDeadlineSeconds, setPaymentDeadlineSeconds] = useState(600);
  const [isSavingSettings, setIsSavingSettings] = useState(false);
  const [isLoadingSettings, setIsLoadingSettings] = useState(false);

  // Manual Refund Recovery & Payment Reports State (GET /api/admin/payments & POST /refund/retry)
  const [failedPayments, setFailedPayments] = useState([]);
  const [failedRefundsOnly, setFailedRefundsOnly] = useState(true);
  const [retryTargetPayment, setRetryTargetPayment] = useState(null);
  const [isRetrying, setIsRetrying] = useState(false);

  const fetchSettingsAndPayments = useCallback(async () => {
    setIsLoadingSettings(true);
    try {
      const [settingsRes, paymentsRes] = await Promise.allSettled([
        systemApi.getReservationSettings(),
        systemApi.getAdminPayments({ failedRefundsOnly, size: 20 }),
      ]);

      if (settingsRes.status === 'fulfilled' && settingsRes.value) {
        if (settingsRes.value.holdDurationSeconds) {
          setHoldDurationSeconds(settingsRes.value.holdDurationSeconds);
        }
        if (settingsRes.value.paymentDeadlineSeconds) {
          setPaymentDeadlineSeconds(settingsRes.value.paymentDeadlineSeconds);
        }
      }

      if (paymentsRes.status === 'fulfilled') {
        const list = paymentsRes.value?.content || (Array.isArray(paymentsRes.value) ? paymentsRes.value : []);
        setFailedPayments(list.map(normalizePayment));
      }
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Settings Sync Failed',
        message: err.message || 'Could not load platform settings'
      });
    } finally {
      setIsLoadingSettings(false);
    }
  }, [triggerToast, failedRefundsOnly]);

  useEffect(() => {
    fetchSettingsAndPayments();
  }, [fetchSettingsAndPayments]);

  // Handler: Save Reservation Settings
  const handleSaveReservationSettings = async (e) => {
    e.preventDefault();
    setIsSavingSettings(true);

    try {
      await systemApi.updateReservationSettings({
        holdDurationSeconds: Number(holdDurationSeconds),
        paymentDeadlineSeconds: Number(paymentDeadlineSeconds),
      });

      triggerToast?.({
        type: 'success',
        title: 'Settings Saved',
        message: 'Reservation settings updated globally.'
      });
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Save Failed',
        message: err.message || 'Could not update reservation timers.'
      });
    } finally {
      setIsSavingSettings(false);
    }
  };

  // Handler: Confirm Manual Refund Retry
  const handleConfirmRetryRefund = async () => {
    if (!retryTargetPayment) return;
    setIsRetrying(true);

    try {
      await systemApi.retryRefund(retryTargetPayment.rawId || retryTargetPayment.paymentId);
      await fetchSettingsAndPayments();

      triggerToast?.({
        type: 'success',
        title: 'Refund Processed',
        message: 'Refund processed successfully.'
      });

      setRetryTargetPayment(null);
    } catch (err) {
      triggerToast?.({
        type: 'error',
        title: 'Retry Failed',
        message: err.message || 'Manual refund retry failed. Gateway error.'
      });
    } finally {
      setIsRetrying(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Top Banner */}
      <div className="p-6 rounded-2xl bg-[#090910]/90 border border-white/[0.08] backdrop-blur-xl shadow-xl flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full bg-purple-500/10 border border-purple-500/20 text-[10px] font-mono uppercase text-purple-300 font-semibold mb-2">
            <Settings className="w-3.5 h-3.5" />
            <span>Platform Governance • Financial Bridges</span>
          </div>
          <h2 className="text-xl sm:text-2xl font-bold tracking-tight text-white flex items-center gap-2.5">
            System Settings & Financials Manager
          </h2>
          <p className="text-xs text-gray-400 mt-1">
            Global seat lock timeouts, payment deadlines, gateway retry circuits, and automated refund reconciliation.
          </p>
        </div>

        {/* Live Settlement Status Pill */}
        <div className="flex items-center gap-2.5">
          <div className="px-3.5 py-2 rounded-xl bg-white/[0.03] border border-white/[0.06] flex items-center gap-2">
            <Zap className="w-4 h-4 text-emerald-400" />
            <div>
              <div className="text-[10px] font-mono uppercase text-gray-500">Gateway Pipeline</div>
              <div className="text-xs font-mono font-bold text-white">RAZORPAY DIRECT: ONLINE</div>
            </div>
          </div>
        </div>
      </div>

      {/* SECTION 1: GLOBAL RESERVATION SETTINGS */}
      <div className="p-6 rounded-2xl bg-[#090910]/90 border border-white/[0.08] backdrop-blur-xl shadow-xl">
        <div className="flex items-center justify-between mb-4 pb-4 border-b border-white/[0.06]">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-purple-500/10 border border-purple-500/20 flex items-center justify-center text-purple-400">
              <Clock className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-white tracking-wide">
                Global Reservation Timers
              </h3>
              <p className="text-xs text-gray-400">
                Seat hold durations and checkout expiration thresholds across all connected cinema theatres.
              </p>
            </div>
          </div>

          <span className="hidden sm:inline-flex px-2.5 py-1 rounded-md bg-white/[0.04] border border-white/[0.08] text-[11px] font-mono text-gray-400">
            PUT /api/admin/reservation-settings
          </span>
        </div>

        <form onSubmit={handleSaveReservationSettings} className="space-y-5">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
            {/* holdDurationSeconds */}
            <div className="p-4 rounded-xl bg-white/[0.02] border border-white/[0.06]">
              <div className="flex items-center justify-between mb-2">
                <label 
                  htmlFor="hold-duration-input"
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300"
                >
                  Hold Duration (Seconds) *
                </label>
                <span className="text-[11px] font-mono text-purple-400 font-semibold">
                  {Math.floor(holdDurationSeconds / 60)}m {holdDurationSeconds % 60}s
                </span>
              </div>
              <p className="text-[11px] text-gray-400 mb-3">
                Duration a customer holds temporary seat lock during seat selection before auto-release.
              </p>
              <input
                id="hold-duration-input"
                type="number"
                min={1}
                required
                value={holdDurationSeconds}
                onChange={(e) => setHoldDurationSeconds(Number(e.target.value))}
                className="w-full px-3.5 py-2.5 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-purple-500/80 font-mono"
              />
            </div>

            {/* paymentDeadlineSeconds */}
            <div className="p-4 rounded-xl bg-white/[0.02] border border-white/[0.06]">
              <div className="flex items-center justify-between mb-2">
                <label 
                  htmlFor="payment-deadline-input"
                  className="block text-xs font-semibold uppercase tracking-wider text-gray-300"
                >
                  Payment Deadline (Seconds) *
                </label>
                <span className="text-[11px] font-mono text-purple-400 font-semibold">
                  {Math.floor(paymentDeadlineSeconds / 60)}m {paymentDeadlineSeconds % 60}s
                </span>
              </div>
              <p className="text-[11px] text-gray-400 mb-3">
                Maximum allowed window to complete payment gateway handshake before booking expires.
              </p>
              <input
                id="payment-deadline-input"
                type="number"
                min={1}
                required
                value={paymentDeadlineSeconds}
                onChange={(e) => setPaymentDeadlineSeconds(Number(e.target.value))}
                className="w-full px-3.5 py-2.5 bg-[#050508] border border-white/[0.1] rounded-xl text-xs text-white focus:outline-none focus:border-purple-500/80 font-mono"
              />
            </div>
          </div>

          <div className="flex items-center justify-end pt-2">
            <button
              type="submit"
              disabled={isSavingSettings}
              className="px-5 py-2.5 rounded-xl font-semibold text-xs tracking-wide bg-gradient-to-r from-red-600 via-rose-600 to-purple-600 hover:from-red-500 hover:to-purple-500 active:scale-95 text-white shadow-[0_0_20px_rgba(229,9,20,0.3)] transition-all disabled:opacity-50 flex items-center gap-2"
            >
              {isSavingSettings ? (
                <>
                  <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                  <span>Saving Settings...</span>
                </>
              ) : (
                <>
                  <Save className="w-3.5 h-3.5" />
                  <span>Save Changes</span>
                </>
              )}
            </button>
          </div>
        </form>
      </div>

      {/* SECTION 2: MANUAL REFUND RECOVERY CENTER */}
      <div className="rounded-2xl bg-[#090910]/90 border border-white/[0.08] overflow-hidden shadow-2xl backdrop-blur-xl">
        <div className="p-6 border-b border-white/[0.08] flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400">
              <RotateCw className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-white tracking-wide">
                Manual Refund Recovery Center
              </h3>
              <p className="text-xs text-gray-400 mt-0.5">
                Investigate and re-trigger payment gateway refunds that exhausted automated retries.
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              id="btn-toggle-failed-refunds"
              onClick={() => setFailedRefundsOnly((prev) => !prev)}
              className="px-3 py-1 rounded-xl bg-white/[0.04] hover:bg-white/[0.08] border border-white/[0.1] text-xs font-mono text-gray-300"
            >
              {failedRefundsOnly ? 'Showing: Failed Refunds Only' : 'Showing: All Payments'}
            </button>
            <span className="px-3 py-1 rounded-full bg-rose-500/15 border border-rose-500/30 text-xs font-mono font-semibold text-rose-300">
              {failedPayments.filter(p => p.refundStatus === 'FAILED').length} FAILED REFUNDS
            </span>
          </div>
        </div>

        {/* Failed Refunds Table */}
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse text-xs">
            <thead>
              <tr className="border-b border-white/[0.08] bg-white/[0.02] text-gray-400 font-mono text-[11px] uppercase tracking-wider">
                <th className="py-3.5 px-5 font-semibold">Payment ID</th>
                <th className="py-3.5 px-5 font-semibold">Booking ID</th>
                <th className="py-3.5 px-5 font-semibold">Amount</th>
                <th className="py-3.5 px-5 font-semibold">Auto Attempts</th>
                <th className="py-3.5 px-5 font-semibold">Manual Attempts</th>
                <th className="py-3.5 px-5 font-semibold">Last Failure Reason</th>
                <th className="py-3.5 px-5 font-semibold text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.04]">
              {failedPayments.map((payment) => (
                <tr key={payment.paymentId} data-payment-id={payment.paymentId} className="hover:bg-white/[0.02] transition-colors">
                  {/* Payment ID */}
                  <td className="py-3.5 px-5 font-mono text-purple-400 font-semibold">
                    {payment.paymentId}
                  </td>

                  {/* Booking ID */}
                  <td className="py-3.5 px-5 font-mono text-gray-300">
                    {payment.bookingId}
                  </td>

                  {/* Amount */}
                  <td className="py-3.5 px-5 font-mono font-bold text-white">
                    {payment.amount}
                  </td>

                  {/* Auto Attempts */}
                  <td className="py-3.5 px-5 font-mono text-rose-400">
                    <span className="px-2 py-0.5 rounded bg-rose-500/10 border border-rose-500/20 font-semibold">
                      {payment.autoRefundAttempts}
                    </span>
                  </td>

                  {/* Manual Attempts */}
                  <td className="py-3.5 px-5 font-mono text-gray-300">
                    {payment.manualRefundAttempts}
                  </td>

                  {/* Last Failure Reason */}
                  <td className="py-3.5 px-5">
                    {payment.refundStatus === 'COMPLETED' ? (
                      <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
                        <CheckCircle2 className="w-3 h-3 text-emerald-400" />
                        COMPLETED
                      </span>
                    ) : (
                      <span className="text-[11px] font-mono text-gray-400 block max-w-xs truncate" title={payment.lastFailureReason}>
                        {payment.lastFailureReason}
                      </span>
                    )}
                  </td>

                  {/* Actions */}
                  <td className="py-3.5 px-5 text-right">
                    {payment.refundStatus === 'COMPLETED' ? (
                      <span className="text-xs font-mono text-emerald-400 font-medium">
                        Reconciled
                      </span>
                    ) : (
                      <button
                        onClick={() => setRetryTargetPayment(payment)}
                        aria-label={`Manual Retry for ${payment.paymentId}`}
                        className="px-3 py-1.5 rounded-xl bg-rose-500/10 hover:bg-rose-500/20 border border-rose-500/30 text-xs font-medium text-rose-300 hover:text-white transition-all active:scale-95 inline-flex items-center gap-1.5"
                      >
                        <RefreshCw className="w-3.5 h-3.5" />
                        <span>Manual Retry</span>
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* CONFIRMATION MODAL: Manual Refund Retry */}
      {retryTargetPayment && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/75 backdrop-blur-md animate-in fade-in">
          <div className="w-full max-w-md rounded-2xl bg-[#0e0e16] border border-rose-500/30 shadow-[0_25px_50px_rgba(0,0,0,0.9)] p-6 relative overflow-hidden">
            <div className="absolute top-0 left-0 right-0 h-1 bg-gradient-to-r from-rose-600 to-red-600" />

            <div className="flex items-start gap-4 mb-4">
              <div className="w-10 h-10 rounded-xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400 shrink-0">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div className="flex-1">
                <h3 className="text-base font-bold text-white tracking-wide">
                  Force Refund Retry
                </h3>
                <p className="text-xs text-gray-300 mt-1 leading-relaxed">
                  Are you sure you want to force retry refund for Payment ID {retryTargetPayment.paymentId}?
                </p>
                <div className="mt-3 p-3 rounded-xl bg-white/[0.02] border border-white/[0.06] text-[11px] font-mono space-y-1">
                  <div className="flex justify-between text-gray-400">
                    <span>Booking Reference:</span>
                    <span className="text-white">{retryTargetPayment.bookingId}</span>
                  </div>
                  <div className="flex justify-between text-gray-400">
                    <span>Refund Sum:</span>
                    <span className="text-emerald-400 font-bold">{retryTargetPayment.amount}</span>
                  </div>
                </div>
              </div>
            </div>

            <div className="mt-6 flex items-center justify-end gap-3 pt-3 border-t border-white/[0.08]">
              <button
                type="button"
                onClick={() => setRetryTargetPayment(null)}
                disabled={isRetrying}
                className="px-4 py-2 rounded-xl bg-white/[0.05] hover:bg-white/[0.1] text-xs font-medium text-gray-300 transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmRetryRefund}
                disabled={isRetrying}
                className="px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-500 active:scale-95 text-xs font-semibold text-white transition-all shadow-[0_0_15px_rgba(244,63,94,0.35)] disabled:opacity-50 flex items-center gap-1.5"
              >
                {isRetrying ? (
                  <>
                    <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
                    <span>Executing Gateway Call...</span>
                  </>
                ) : (
                  <>
                    <RefreshCw className="w-3.5 h-3.5" />
                    <span>Confirm Retry</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default SystemAndFinancials;
