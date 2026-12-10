package com.cineswift.booking.internal.repository;

import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.internal.entity.BookingSeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BookingSeatRepository extends JpaRepository<BookingSeat, Long> {

    List<BookingSeat> findByBookingId(Long bookingId);

    List<BookingSeat> findByShowId(Long showId);

    List<BookingSeat> findByShowIdAndSeatStatus(Long showId, BookingSeatStatus seatStatus);

    boolean existsByShowIdAndSeatIdAndSeatStatus(Long showId, Long seatId, BookingSeatStatus seatStatus);

    boolean existsByShowId(Long showId);

    @org.springframework.data.jpa.repository.Query(value = """
            SELECT CASE WHEN COUNT(bs.booking_seat_id) > 0 THEN TRUE ELSE FALSE END
            FROM booking_seats bs
            JOIN bookings b ON bs.booking_id = b.booking_id
            JOIN shows s ON b.show_id = s.show_id
            WHERE bs.seat_id IN :seatIds
              AND s.show_status = 'SCHEDULED'
              AND b.booking_status IN ('PENDING_PAYMENT', 'CONFIRMED')
              AND bs.seat_status = 'BOOKED'
            """, nativeQuery = true)
    boolean existsBlockingBookingsForSeats(@org.springframework.data.repository.query.Param("seatIds") java.util.Collection<Long> seatIds);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT bs FROM BookingSeat bs WHERE bs.bookingId = :bookingId ORDER BY bs.seatId ASC")
    List<BookingSeat> findByBookingIdOrderBySeatIdAscForUpdate(@org.springframework.data.repository.query.Param("bookingId") Long bookingId);
}

