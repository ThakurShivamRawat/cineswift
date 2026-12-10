package com.cineswift.payment.api;

import com.cineswift.payment.api.dto.AdminPaymentResponse;
import com.cineswift.payment.api.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/payments")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentController {

    private final PaymentService paymentService;

    @GetMapping
    public ResponseEntity<com.cineswift.common.dto.PageResponse<AdminPaymentResponse>> searchAdminPayments(
            @RequestParam(required = false) Long bookingId,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) com.cineswift.payment.api.model.PaymentStatus status,
            @RequestParam(required = false) com.cineswift.payment.api.model.PaymentStatus paymentStatus,
            @RequestParam(required = false) com.cineswift.payment.api.model.RefundStatus refundStatus,
            @RequestParam(defaultValue = "false") boolean failedRefundsOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        com.cineswift.payment.api.model.PaymentStatus effectiveStatus = status != null ? status : paymentStatus;
        return ResponseEntity.ok(paymentService.searchAdminPayments(
                bookingId, userId, effectiveStatus, refundStatus, failedRefundsOnly, page, size));
    }

    @PostMapping("/{paymentId}/refund/retry")
    public ResponseEntity<AdminPaymentResponse> retryRefund(
            @PathVariable Long paymentId,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminUserId = Long.valueOf(jwt.getSubject());
        AdminPaymentResponse response = paymentService.retryRefund(paymentId, adminUserId);
        return ResponseEntity.ok(response);
    }
}
