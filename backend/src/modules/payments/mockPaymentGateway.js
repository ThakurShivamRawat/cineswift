import crypto from 'node:crypto';

let simulateRefundFailure = false;
let simulatedFailureReason = 'Simulated gateway refund failure';

export function setSimulateRefundFailure(flag, reason = 'Simulated gateway refund failure') {
  simulateRefundFailure = Boolean(flag);
  simulatedFailureReason = reason || 'Simulated gateway refund failure';
}

export function resetMockPaymentGateway() {
  simulateRefundFailure = false;
  simulatedFailureReason = 'Simulated gateway refund failure';
}

export function generateInitialGatewayReference() {
  const token = crypto.randomBytes(5).toString('hex').toUpperCase();
  return `MOCK-GW-INIT-${token}`;
}

export function chargePayment(paymentReference, amount, currency, outcome = 'SUCCESS') {
  const token = crypto.randomBytes(6).toString('hex').toUpperCase();
  const gatewayReference = `MOCK-GW-${token}`;

  switch (outcome) {
    case 'SUCCESS':
      return { status: 'SUCCEEDED', gatewayReference, errorMessage: null };
    case 'FAILURE':
      return {
        status: 'FAILED',
        gatewayReference,
        errorMessage: 'Declined by issuing bank (Mock)'
      };
    case 'PENDING':
      return { status: 'PENDING', gatewayReference, errorMessage: null };
    case 'EXPIRED':
      return {
        status: 'EXPIRED',
        gatewayReference,
        errorMessage: 'Payment window expired (Mock)'
      };
    default:
      return { status: 'SUCCEEDED', gatewayReference, errorMessage: null };
  }
}

export function refundPayment(gatewayReference, amount, currency) {
  if (simulateRefundFailure) {
    return {
      status: 'FAILED',
      refundReference: null,
      errorMessage: simulatedFailureReason
    };
  }
  const token = crypto.randomBytes(6).toString('hex').toUpperCase();
  return {
    status: 'COMPLETED',
    refundReference: `MOCK-RFD-${token}`,
    errorMessage: null
  };
}
