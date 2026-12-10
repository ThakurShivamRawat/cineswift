package com.cineswift.payment.internal.repository;

import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.internal.entity.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    Optional<Payment> findByBookingIdAndStatusIn(Long bookingId, Collection<PaymentStatus> statuses);

    boolean existsByBookingIdAndStatusIn(Long bookingId, Collection<PaymentStatus> statuses);

    List<Payment> findByBookingIdOrderByPaymentIdAsc(Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.paymentId = :paymentId")
    Optional<Payment> findByIdForUpdate(@Param("paymentId") Long paymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.bookingId = :bookingId ORDER BY p.paymentId ASC")
    List<Payment> findByBookingIdForUpdate(@Param("bookingId") Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.bookingId = :bookingId ORDER BY p.paymentId ASC")
    List<Payment> findByBookingIdOrderByPaymentIdAscForUpdate(@Param("bookingId") Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.bookingId IN :bookingIds ORDER BY p.paymentId ASC")
    List<Payment> findByBookingIdInOrderByPaymentIdAscForUpdate(@Param("bookingIds") Collection<Long> bookingIds);

    @Query("SELECT p.bookingId FROM Payment p WHERE p.paymentId = :paymentId")
    Optional<Long> findBookingIdByPaymentId(@Param("paymentId") Long paymentId);

    @Query("SELECT p.paymentId FROM Payment p WHERE p.refundStatus = :refundStatus ORDER BY p.paymentId ASC")
    List<Long> findPaymentIdsByRefundStatus(@Param("refundStatus") com.cineswift.payment.api.model.RefundStatus refundStatus);

    @Query(value = "SELECT p.payment_id FROM payments p WHERE p.refund_status = :refundStatus AND p.automatic_refund_attempts < :maxAttempts ORDER BY p.payment_id ASC LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<Long> findEligibleRefundPaymentIdsForUpdateSkipLocked(
            @Param("refundStatus") String refundStatus,
            @Param("maxAttempts") int maxAttempts,
            @Param("limit") int limit);
}

