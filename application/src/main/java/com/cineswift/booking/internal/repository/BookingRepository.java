package com.cineswift.booking.internal.repository;

import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.internal.entity.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BookingRepository extends JpaRepository<Booking, Long>, JpaSpecificationExecutor<Booking> {

    Optional<Booking> findByBookingReference(String bookingReference);

    Optional<Booking> findByHoldId(String holdId);

    List<Booking> findByUserIdOrderByBookingTimeDesc(Long userId);

    List<Booking> findByShowId(Long showId);

    List<Booking> findByShowIdAndBookingStatus(Long showId, BookingStatus bookingStatus);

    boolean existsByShowId(Long showId);

    boolean existsByShowIdAndBookingStatus(Long showId, BookingStatus bookingStatus);

    boolean existsByShowIdAndBookingStatusIn(Long showId, List<BookingStatus> statuses);

    List<Booking> findByShowIdAndBookingStatusIn(Long showId, List<BookingStatus> statuses);

    boolean existsByHoldId(String holdId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT b FROM Booking b WHERE b.bookingId = :bookingId")
    Optional<Booking> findByIdForUpdate(@org.springframework.data.repository.query.Param("bookingId") Long bookingId);

    @org.springframework.data.jpa.repository.Query("SELECT b.showId FROM Booking b WHERE b.bookingId = :bookingId")
    Optional<Long> findShowIdByBookingId(@org.springframework.data.repository.query.Param("bookingId") Long bookingId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT b FROM Booking b WHERE b.showId = :showId AND b.bookingStatus IN :statuses ORDER BY b.bookingId ASC")
    List<Booking> findByShowIdAndBookingStatusInOrderByBookingIdAscForUpdate(
            @org.springframework.data.repository.query.Param("showId") Long showId,
            @org.springframework.data.repository.query.Param("statuses") java.util.Collection<BookingStatus> statuses);

    @org.springframework.data.jpa.repository.Query(
            value = "SELECT b.booking_id FROM bookings b WHERE b.booking_status = 'PENDING_PAYMENT' AND b.payment_deadline <= :now ORDER BY b.booking_id ASC FOR UPDATE SKIP LOCKED LIMIT :limit",
            nativeQuery = true)
    List<Long> findExpiredPendingBookingIdsForUpdate(
            @org.springframework.data.repository.query.Param("now") java.time.Instant now,
            @org.springframework.data.repository.query.Param("limit") int limit);

    @org.springframework.data.jpa.repository.Query(value = """
            SELECT CASE WHEN COUNT(b.booking_id) > 0 THEN TRUE ELSE FALSE END
            FROM bookings b
            JOIN shows s ON b.show_id = s.show_id
            WHERE s.auditorium_id IN :auditoriumIds
              AND s.show_status = 'SCHEDULED'
              AND b.booking_status IN ('PENDING_PAYMENT', 'CONFIRMED')
            """, nativeQuery = true)
    boolean existsBlockingBookingsForAuditoriums(
            @org.springframework.data.repository.query.Param("auditoriumIds") List<Long> auditoriumIds);

    @org.springframework.data.jpa.repository.Query(value = """
            SELECT CASE WHEN EXISTS (
                SELECT 1 FROM bookings b
                JOIN shows s ON b.show_id = s.show_id
                WHERE s.schedule_id = :scheduleId
            ) OR EXISTS (
                SELECT 1 FROM show_inventory si
                JOIN shows s ON si.show_id = s.show_id
                WHERE s.schedule_id = :scheduleId
                  AND si.status = 'HELD'
                  AND si.hold_expires_at > :now
            ) THEN TRUE ELSE FALSE END
            """, nativeQuery = true)
    boolean existsCustomerActivityForSchedule(
            @org.springframework.data.repository.query.Param("scheduleId") Long scheduleId,
            @org.springframework.data.repository.query.Param("now") java.time.Instant now);

    @org.springframework.data.jpa.repository.Query(value = """
            SELECT b.*
            FROM bookings b
            JOIN shows s ON b.show_id = s.show_id
            WHERE s.schedule_id = :scheduleId
              AND b.booking_status = 'CONFIRMED'
            ORDER BY b.booking_id ASC
            """, nativeQuery = true)
    List<Booking> findConfirmedBookingsByScheduleIdOrderByBookingIdAsc(
            @org.springframework.data.repository.query.Param("scheduleId") Long scheduleId);

    @org.springframework.data.jpa.repository.Query(value = """
            SELECT CASE WHEN COUNT(b.booking_id) > 0 THEN TRUE ELSE FALSE END
            FROM bookings b
            JOIN shows s ON b.show_id = s.show_id
            WHERE s.movie_id = :movieId
              AND b.booking_status IN ('PENDING_PAYMENT', 'CONFIRMED')
            """, nativeQuery = true)
    boolean existsBlockingBookingsForMovie(
            @org.springframework.data.repository.query.Param("movieId") Long movieId);

    @org.springframework.data.jpa.repository.Query(value = """
            SELECT CASE WHEN COUNT(b.booking_id) > 0 THEN TRUE ELSE FALSE END
            FROM bookings b
            JOIN shows s ON b.show_id = s.show_id
            WHERE s.movie_id = :movieId
              AND s.movie_release_id = :movieReleaseId
              AND b.booking_status IN ('PENDING_PAYMENT', 'CONFIRMED')
            """, nativeQuery = true)
    boolean existsBlockingBookingsForMovieRelease(
            @org.springframework.data.repository.query.Param("movieId") Long movieId,
            @org.springframework.data.repository.query.Param("movieReleaseId") Long movieReleaseId);
}

