package com.cineswift.payment;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.observability.CineSwiftMetrics;
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.gateway.PaymentGateway;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.payment.internal.service.PaymentRefundWorker;
import com.cineswift.payment.internal.service.PaymentServiceImpl;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.ticket.api.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private BookingService bookingService;

    @Mock
    private ShowService showService;

    @Mock
    private PaymentGateway paymentGateway;

    @Mock
    private TicketService ticketService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private PaymentRefundWorker paymentRefundWorker;

    @Mock
    private CineSwiftMetrics cineSwiftMetrics;

    @Mock
    private Clock clock;

    @InjectMocks
    private PaymentServiceImpl paymentService;

    private Long paymentId;
    private Long bookingId;
    private Long showId;
    private Long ownerUserId;
    private Long otherUserId;
    private Long adminUserId;

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenAnswer(inv -> Instant.now());
        paymentId = 100L;
        bookingId = 200L;
        showId = 300L;
        ownerUserId = 10L;
        otherUserId = 20L;
        adminUserId = 99L;
    }

    private BookingResponse createBookingResponse(Long userId, BookingStatus status, Instant deadline) {
        return BookingResponse.builder()
                .bookingId(bookingId)
                .bookingReference("BKG-TEST")
                .showId(showId)
                .userId(userId)
                .bookingStatus(status)
                .paymentDeadline(deadline)
                .totalAmount(new BigDecimal("500.00"))
                .build();
    }

    private Payment createPendingPayment(Long userId) {
        return Payment.builder()
                .paymentId(paymentId)
                .bookingId(bookingId)
                .userId(userId)
                .amount(new BigDecimal("500.00"))
                .currency("INR")
                .status(PaymentStatus.PENDING)
                .gatewayReference("GW-REF-123")
                .appliedToBooking(false)
                .refundStatus(RefundStatus.NONE)
                .build();
    }

    @Test
    @DisplayName("1. Booking owner successfully simulates payment outcome")
    void simulatePaymentOutcome_bookingOwner_succeeds() {
        Instant deadline = Instant.now().plusSeconds(300);
        BookingResponse booking = createBookingResponse(ownerUserId, BookingStatus.PENDING_PAYMENT, deadline);
        Payment payment = createPendingPayment(ownerUserId);

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(booking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(booking);
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentGateway.charge(eq("GW-REF-123"), eq(payment.getAmount()), eq("INR"), eq(PaymentOutcome.SUCCESS)))
                .thenReturn(new PaymentGateway.GatewayPaymentResult(PaymentStatus.SUCCEEDED, "GW-TXN-1", null));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();
        PaymentResponse response = paymentService.simulatePaymentOutcome(paymentId, request, ownerUserId, false);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(response.isAppliedToBooking()).isTrue();
        verify(showService).lockShowForBooking(showId);
        verify(bookingService).confirmBooking(bookingId);
        verify(ticketService).issueTicket(bookingId);
    }

    @Test
    @DisplayName("2. ADMIN successfully simulates payment for another user's booking")
    void simulatePaymentOutcome_adminUser_differentOwner_succeeds() {
        Instant deadline = Instant.now().plusSeconds(300);
        BookingResponse booking = createBookingResponse(ownerUserId, BookingStatus.PENDING_PAYMENT, deadline);
        Payment payment = createPendingPayment(ownerUserId);

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(booking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(booking);
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentGateway.charge(eq("GW-REF-123"), eq(payment.getAmount()), eq("INR"), eq(PaymentOutcome.SUCCESS)))
                .thenReturn(new PaymentGateway.GatewayPaymentResult(PaymentStatus.SUCCEEDED, "GW-TXN-ADMIN", null));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();
        PaymentResponse response = paymentService.simulatePaymentOutcome(paymentId, request, adminUserId, true);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(response.isAppliedToBooking()).isTrue();
        verify(showService).lockShowForBooking(showId);
        verify(bookingService).confirmBooking(bookingId);
    }

    @Test
    @DisplayName("3. CUSTOMER cannot simulate payment for another user's booking")
    void simulatePaymentOutcome_nonAdminNonOwner_throwsHoldAccessDeniedException() {
        BookingResponse booking = createBookingResponse(ownerUserId, BookingStatus.PENDING_PAYMENT, Instant.now().plusSeconds(300));

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(booking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(booking);

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();

        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(paymentId, request, otherUserId, false))
                .isInstanceOf(HoldAccessDeniedException.class)
                .hasMessageContaining("Payment does not belong to authenticated user");

        verify(paymentGateway, never()).charge(any(), any(), any(), any());
    }

    @Test
    @DisplayName("4. HOST cannot simulate payment for another user's booking")
    void simulatePaymentOutcome_hostNonOwner_throwsHoldAccessDeniedException() {
        Long hostUserId = 55L;
        BookingResponse booking = createBookingResponse(ownerUserId, BookingStatus.PENDING_PAYMENT, Instant.now().plusSeconds(300));

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(booking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(booking);

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();

        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(paymentId, request, hostUserId, false))
                .isInstanceOf(HoldAccessDeniedException.class)
                .hasMessageContaining("Payment does not belong to authenticated user");

        verify(paymentGateway, never()).charge(any(), any(), any(), any());
    }

    @Test
    @DisplayName("5. Three-parameter overload delegates explicitly with isAdmin = false")
    void simulatePaymentOutcome_threeParamOverload_delegatesWithAdminFalse() {
        BookingResponse booking = createBookingResponse(ownerUserId, BookingStatus.PENDING_PAYMENT, Instant.now().plusSeconds(300));

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(booking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(booking);

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();

        // Calling 3-parameter overload as a non-owner must fail with HoldAccessDeniedException because isAdmin defaults to false
        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(paymentId, request, otherUserId))
                .isInstanceOf(HoldAccessDeniedException.class);
    }

    @Test
    @DisplayName("6. Existing payment-state validation still works for ADMIN (terminal status returns early)")
    void simulatePaymentOutcome_adminOnTerminalPayment_respectsTerminalStatus() {
        BookingResponse booking = createBookingResponse(ownerUserId, BookingStatus.CONFIRMED, Instant.now().plusSeconds(300));
        Payment payment = Payment.builder()
                .paymentId(paymentId)
                .bookingId(bookingId)
                .userId(ownerUserId)
                .amount(new BigDecimal("500.00"))
                .currency("INR")
                .status(PaymentStatus.SUCCEEDED)
                .gatewayReference("GW-REF-ALREADY-DONE")
                .appliedToBooking(true)
                .refundStatus(RefundStatus.NONE)
                .build();

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(booking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(booking);
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();
        PaymentResponse response = paymentService.simulatePaymentOutcome(paymentId, request, adminUserId, true);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        verify(paymentGateway, never()).charge(any(), any(), any(), any());
    }

    @Test
    @DisplayName("simulatePaymentOutcome: enforces payment deadline against injected Clock")
    void simulatePaymentOutcome_usesInjectedClockForDeadlineCheck() {
        Instant fixedNow = Instant.parse("2026-10-10T04:30:00Z");
        when(clock.instant()).thenReturn(fixedNow);

        // 1. Deadline equal to fixedNow => treated as expired (late payment, refund required)
        BookingResponse expiredBooking = createBookingResponse(ownerUserId, BookingStatus.PENDING_PAYMENT, fixedNow);
        Payment pendingPayment = createPendingPayment(ownerUserId);

        when(paymentRepository.findBookingIdByPaymentId(paymentId)).thenReturn(Optional.of(bookingId));
        when(bookingService.getBookingById(bookingId)).thenReturn(expiredBooking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(expiredBooking);
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(pendingPayment));
        when(paymentGateway.charge(eq("GW-REF-123"), eq(pendingPayment.getAmount()), eq("INR"), eq(PaymentOutcome.SUCCESS)))
                .thenReturn(new PaymentGateway.GatewayPaymentResult(PaymentStatus.SUCCEEDED, "GW-TXN-CLOCK", null));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SimulatePaymentRequest request = SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build();
        PaymentResponse expiredResponse = paymentService.simulatePaymentOutcome(paymentId, request, ownerUserId, false);

        assertThat(expiredResponse.isAppliedToBooking()).isFalse();
        assertThat(expiredResponse.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);
        verify(bookingService, never()).confirmBooking(bookingId);

        // 2. Deadline 1s after fixedNow => valid relative to injected Clock even though before wall clock
        BookingResponse activeBooking = createBookingResponse(
                ownerUserId, BookingStatus.PENDING_PAYMENT, fixedNow.plusSeconds(1));
        Payment freshPending = createPendingPayment(ownerUserId);
        when(bookingService.getBookingById(bookingId)).thenReturn(activeBooking);
        when(bookingService.lockBookingForUpdate(bookingId)).thenReturn(activeBooking);
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(freshPending));

        PaymentResponse activeResponse = paymentService.simulatePaymentOutcome(paymentId, request, ownerUserId, false);
        assertThat(activeResponse.isAppliedToBooking()).isTrue();
        assertThat(activeResponse.getRefundStatus()).isEqualTo(RefundStatus.NONE);
        verify(bookingService).confirmBooking(bookingId);
    }
}
