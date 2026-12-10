package com.cineswift.theatre.internal.repository;

import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Theatre;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TheatreRepository extends JpaRepository<Theatre, Long>, JpaSpecificationExecutor<Theatre> {

    List<Theatre> findByTheatreStatus(TheatreStatus theatreStatus);

    @Query("SELECT DISTINCT t.city FROM Theatre t WHERE t.theatreStatus = com.cineswift.theatre.api.model.TheatreStatus.ACTIVE ORDER BY t.city ASC")
    List<String> findDistinctActiveCities();

    List<Theatre> findByOwnerUserId(Long ownerUserId);

    List<Theatre> findByOwnerUserIdAndTheatreStatus(Long ownerUserId, TheatreStatus theatreStatus);

    List<Theatre> findByOwnerUserIdAndTheatreStatusNotOrderByTheatreIdAsc(Long ownerUserId, TheatreStatus theatreStatus);

    Optional<Theatre> findByTheatreIdAndOwnerUserId(Long theatreId, Long ownerUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Theatre t WHERE t.theatreId = :theatreId")
    Optional<Theatre> findByIdForUpdate(@Param("theatreId") Long theatreId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT t FROM Theatre t WHERE t.theatreId = :theatreId")
    Optional<Theatre> findByIdForShare(@Param("theatreId") Long theatreId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Theatre t WHERE t.ownerUserId = :ownerUserId ORDER BY t.theatreId ASC")
    List<Theatre> findByOwnerUserIdOrderByTheatreIdAscForUpdate(@Param("ownerUserId") Long ownerUserId);

    @Query(value = """
            WITH theatre_calc AS (
                SELECT 
                    t.theatre_id,
                    t.theatre_name,
                    t.theatre_latitude,
                    t.theatre_longitude,
                    t.theatre_status,
                    t.address_line,
                    t.locality,
                    t.city,
                    t.state,
                    t.pincode,
                    LEAST(1.0, GREATEST(0.0,
                        power(sin(radians(t.theatre_latitude - :userLat) / 2.0), 2) +
                        cos(radians(:userLat)) * cos(radians(t.theatre_latitude)) *
                        power(sin(radians(t.theatre_longitude - :userLng) / 2.0), 2)
                    )) AS haversine_a
                FROM theatres t
                WHERE t.theatre_status = 'ACTIVE'
            ),
            theatre_haversine AS (
                SELECT 
                    tc.theatre_id,
                    tc.theatre_name,
                    tc.theatre_latitude,
                    tc.theatre_longitude,
                    tc.theatre_status,
                    tc.address_line,
                    tc.locality,
                    tc.city,
                    tc.state,
                    tc.pincode,
                    (2.0 * 6371.0 * atan2(sqrt(tc.haversine_a), sqrt(1.0 - tc.haversine_a))) AS raw_distance_km
                FROM theatre_calc tc
            )
            SELECT 
                th.theatre_id AS theatreId,
                th.theatre_name AS theatreName,
                th.theatre_latitude AS theatreLatitude,
                th.theatre_longitude AS theatreLongitude,
                th.theatre_status AS theatreStatus,
                th.address_line AS addressLine,
                th.locality AS locality,
                th.city AS city,
                th.state AS state,
                th.pincode AS pincode,
                ROUND(CAST(th.raw_distance_km AS numeric), 2) AS distanceKm
            FROM theatre_haversine th
            WHERE th.raw_distance_km <= :radiusKm
            ORDER BY th.raw_distance_km ASC, th.theatre_id ASC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<NearbyTheatreProjection> findNearbyActiveTheatres(
            @Param("userLat") double userLat,
            @Param("userLng") double userLng,
            @Param("radiusKm") double radiusKm,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Query(value = """
            WITH theatre_calc AS (
                SELECT 
                    t.theatre_id,
                    LEAST(1.0, GREATEST(0.0,
                        power(sin(radians(t.theatre_latitude - :userLat) / 2.0), 2) +
                        cos(radians(:userLat)) * cos(radians(t.theatre_latitude)) *
                        power(sin(radians(t.theatre_longitude - :userLng) / 2.0), 2)
                    )) AS haversine_a
                FROM theatres t
                WHERE t.theatre_status = 'ACTIVE'
            ),
            theatre_haversine AS (
                SELECT 
                    tc.theatre_id,
                    (2.0 * 6371.0 * atan2(sqrt(tc.haversine_a), sqrt(1.0 - tc.haversine_a))) AS raw_distance_km
                FROM theatre_calc tc
            )
            SELECT COUNT(*) 
            FROM theatre_haversine th
            WHERE th.raw_distance_km <= :radiusKm
            """, nativeQuery = true)
    long countNearbyActiveTheatres(
            @Param("userLat") double userLat,
            @Param("userLng") double userLng,
            @Param("radiusKm") double radiusKm);
}
