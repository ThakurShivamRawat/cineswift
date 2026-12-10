package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.booking.HostBookingResponse;
import com.cineswift.booking.api.dto.booking.ShowOccupancyResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.HostBookingService;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.common.dto.PageResponse;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.service.UserService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class HostBookingServiceImpl implements HostBookingService {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final ShowInventoryRepository showInventoryRepository;
    private final ShowInventoryStatusHelper inventoryStatusHelper;
    private final ShowService showService;
    private final AuditoriumService auditoriumService;
    private final TheatreService theatreService;
    private final SeatService seatService;
    private final UserService userService;
    private final MovieService movieService;
    private final ObjectProvider<Clock> clockProvider;

    @PersistenceContext
    private EntityManager entityManager;

    private Clock effectiveClock() {
        Clock c = clockProvider.getIfAvailable();
        return c != null ? c : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<HostBookingResponse> getHostBookings(
            Long hostUserId,
            Long theatreId,
            Long showId,
            BookingStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size) {
        if (hostUserId == null) {
            throw new IllegalArgumentException("Host User ID must not be null");
        }
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        List<TheatreManagementResponse> hostTheatres = theatreService.getMyTheatres(hostUserId);
        if (hostTheatres.isEmpty()) {
            return PageResponse.<HostBookingResponse>builder()
                    .content(List.of())
                    .page(page)
                    .size(size)
                    .totalElements(0)
                    .totalPages(0)
                    .build();
        }

        List<Long> ownedTheatreIds = hostTheatres.stream().map(TheatreManagementResponse::getTheatreId).toList();
        if (theatreId != null) {
            if (!ownedTheatreIds.contains(theatreId)) {
                throw new TheatreAccessDeniedException("Host does not own theatre " + theatreId);
            }
            ownedTheatreIds = List.of(theatreId);
        }

        if (showId != null) {
            ShowResponse show = showService.getShowById(showId);
            AuditoriumResponse audi = auditoriumService.getAuditorium(show.getAuditoriumId());
            if (!ownedTheatreIds.contains(audi.getTheatreId())) {
                throw new TheatreAccessDeniedException("Host does not own theatre for show " + showId);
            }
        }

        StringBuilder whereBuilder = new StringBuilder(" WHERE a.theatre_id IN (:theatreIds) ");
        Map<String, Object> params = new HashMap<>();
        params.put("theatreIds", ownedTheatreIds);

        if (showId != null) {
            whereBuilder.append(" AND b.show_id = :showId ");
            params.put("showId", showId);
        }
        if (status != null) {
            whereBuilder.append(" AND b.booking_status = :status ");
            params.put("status", status.name());
        }
        if (fromDate != null) {
            whereBuilder.append(" AND s.show_date >= :fromDate ");
            params.put("fromDate", fromDate);
        }
        if (toDate != null) {
            whereBuilder.append(" AND s.show_date <= :toDate ");
            params.put("toDate", toDate);
        }

        String baseWhere = whereBuilder.toString();

        String countSql = """
                SELECT COUNT(b.booking_id)
                FROM bookings b
                JOIN shows s ON b.show_id = s.show_id
                JOIN auditoriums a ON s.auditorium_id = a.auditorium_id
                """ + baseWhere;

        var countQuery = entityManager.createNativeQuery(countSql);
        params.forEach(countQuery::setParameter);
        long totalElements = ((Number) countQuery.getSingleResult()).longValue();

        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;
        if (totalElements == 0) {
            return PageResponse.<HostBookingResponse>builder()
                    .content(List.of())
                    .page(page)
                    .size(size)
                    .totalElements(0)
                    .totalPages(0)
                    .build();
        }

        String bookingIdSql = """
                SELECT b.booking_id
                FROM bookings b
                JOIN shows s ON b.show_id = s.show_id
                JOIN auditoriums a ON s.auditorium_id = a.auditorium_id
                """ + baseWhere + """
                ORDER BY b.booking_time DESC, b.booking_id DESC
                """;

        var idQuery = entityManager.createNativeQuery(bookingIdSql);
        params.forEach(idQuery::setParameter);
        idQuery.setFirstResult(page * size);
        idQuery.setMaxResults(size);

        @SuppressWarnings("unchecked")
        List<Number> bookingIdNumbers = (List<Number>) idQuery.getResultList();
        List<Long> pagedBookingIds = bookingIdNumbers.stream().map(Number::longValue).toList();

        Map<Long, TheatreManagementResponse> theatreCache = new HashMap<>();
        for (TheatreManagementResponse t : hostTheatres) {
            theatreCache.put(t.getTheatreId(), t);
        }

        Map<Long, AuditoriumResponse> audiCache = new HashMap<>();
        Map<Long, ShowResponse> showCache = new HashMap<>();
        Map<Long, MovieResponse> movieCache = new HashMap<>();
        Map<Long, UserResponse> userCache = new HashMap<>();
        Map<Long, SeatResponse> seatCache = new HashMap<>();

        List<HostBookingResponse> content = new ArrayList<>();
        for (Long bId : pagedBookingIds) {
            Booking b = bookingRepository.findById(bId).orElse(null);
            if (b == null) continue;

            ShowResponse s = showCache.computeIfAbsent(b.getShowId(), id -> {
                try {
                    return showService.getShowById(id);
                } catch (Exception e) {
                    return null;
                }
            });
            if (s == null) continue;

            AuditoriumResponse a = audiCache.computeIfAbsent(s.getAuditoriumId(), id -> {
                try {
                    return auditoriumService.getAuditorium(id);
                } catch (Exception e) {
                    return null;
                }
            });
            if (a == null) continue;

            TheatreManagementResponse t = theatreCache.computeIfAbsent(a.getTheatreId(), id -> {
                try {
                    return theatreService.getManagementTheatre(id, hostUserId, true);
                } catch (Exception e) {
                    return null;
                }
            });
            String tName = t != null ? t.getTheatreName() : "Unknown";

            MovieResponse m = movieCache.computeIfAbsent(s.getMovieId(), id -> {
                try {
                    return movieService.getMovieById(id);
                } catch (Exception e) {
                    return null;
                }
            });
            String mTitle = m != null ? m.getMovieTitle() : "Unknown";

            UserResponse u = userCache.computeIfAbsent(b.getUserId(), id -> {
                try {
                    return userService.getUserById(id);
                } catch (Exception e) {
                    return null;
                }
            });
            String customerName = u != null ? u.getFullName() : "Customer";

            List<BookingSeat> bSeats = bookingSeatRepository.findByBookingId(b.getBookingId());
            List<String> seatLabels = new ArrayList<>();
            for (BookingSeat bs : bSeats) {
                SeatResponse seat = seatCache.computeIfAbsent(bs.getSeatId(), id -> {
                    try {
                        return seatService.getSeat(id);
                    } catch (Exception e) {
                        return null;
                    }
                });
                if (seat != null) {
                    seatLabels.add(seat.getRowName() + seat.getSeatPosition());
                } else {
                    seatLabels.add("Seat-" + bs.getSeatId());
                }
            }

            content.add(HostBookingResponse.builder()
                    .bookingId(b.getBookingId())
                    .bookingReference(b.getBookingReference())
                    .showId(s.getShowId())
                    .showDate(s.getShowDate())
                    .showStartTime(s.getShowStartTime())
                    .movieTitle(mTitle)
                    .theatreId(a.getTheatreId())
                    .theatreName(tName)
                    .auditoriumId(a.getAuditoriumId())
                    .auditoriumName(a.getAuditoriumName())
                    .customerFullName(customerName)
                    .seatLabels(seatLabels)
                    .totalAmount(b.getTotalAmount())
                    .bookingStatus(b.getBookingStatus())
                    .bookingTime(b.getBookingTime())
                    .build());
        }

        return PageResponse.<HostBookingResponse>builder()
                .content(content)
                .page(page)
                .size(size)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public ShowOccupancyResponse getShowOccupancy(Long authenticatedUserId, Long showId, boolean isAdmin) {
        if (authenticatedUserId == null) {
            throw new IllegalArgumentException("User ID must not be null");
        }
        if (showId == null) {
            throw new IllegalArgumentException("Show ID must not be null");
        }

        ShowResponse show = showService.getShowById(showId);
        AuditoriumResponse audi = auditoriumService.getAuditorium(show.getAuditoriumId());
        TheatreManagementResponse theatre = theatreService.getManagementTheatre(audi.getTheatreId(), authenticatedUserId, true);

        if (!isAdmin && !theatre.getOwnerUserId().equals(authenticatedUserId)) {
            throw new TheatreAccessDeniedException("Host does not own the theatre for show " + showId);
        }

        List<ShowInventory> inventory = showInventoryRepository.findByShowIdOrderBySeatIdAsc(showId);
        int totalSeats = inventory.size();

        Map<Long, ShowInventoryStatus> restorableMap = inventoryStatusHelper.resolveRestorableStatuses(showId);
        Instant now = Instant.now(effectiveClock());

        int bookedSeats = 0;
        int heldSeats = 0;
        int availableSeats = 0;
        int inactiveSeats = 0;

        for (ShowInventory row : inventory) {
            if (row.getStatus() == ShowInventoryStatus.BOOKED) {
                bookedSeats++;
            } else if (row.getStatus() == ShowInventoryStatus.HELD) {
                boolean isExpired = row.getHoldExpiresAt() != null && !now.isBefore(row.getHoldExpiresAt());
                if (isExpired) {
                    ShowInventoryStatus resolved = restorableMap.getOrDefault(row.getSeatId(), ShowInventoryStatus.INACTIVE);
                    if (resolved == ShowInventoryStatus.AVAILABLE) {
                        availableSeats++;
                    } else {
                        inactiveSeats++;
                    }
                } else {
                    heldSeats++;
                }
            } else if (row.getStatus() == ShowInventoryStatus.AVAILABLE) {
                availableSeats++;
            } else {
                inactiveSeats++;
            }
        }

        int eligibleCapacity = bookedSeats + heldSeats + availableSeats;
        double occupancyPercentage = eligibleCapacity > 0
                ? Math.round(((double) bookedSeats / eligibleCapacity * 100.0) * 100.0) / 100.0
                : 0.0;

        return ShowOccupancyResponse.builder()
                .showId(showId)
                .totalSeats(totalSeats)
                .eligibleCapacity(eligibleCapacity)
                .bookedSeats(bookedSeats)
                .heldSeats(heldSeats)
                .availableSeats(availableSeats)
                .inactiveSeats(inactiveSeats)
                .occupancyPercentage(occupancyPercentage)
                .build();
    }
}
