package com.linkride.backend.commute;

import com.linkride.backend.ride.Ride;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The queries behind regular commutes. Plain SQL: these tables have no entities of their own. */
public interface CommuteRepository extends Repository<Ride, UUID> {

    /** The rides that carry a schedule. Generated rides never do, so each schedule appears once. */
    @Query(value = "SELECT ride_id FROM rides WHERE jsonb_typeof(repeat_schedule) = 'object' ORDER BY created_at",
            nativeQuery = true)
    List<UUID> findScheduleIds();

    /**
     * Held until the transaction ends, so a driver's rides are generated, paused and stopped one at a
     * time, also across two copies of the server.
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(CAST(:driverId AS text), 0))) l",
            nativeQuery = true)
    long lockDriver(@Param("driverId") UUID driverId);

    /** Read from the database, not from what this transaction has already loaded. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM rides
            WHERE ride_id = :scheduleId AND jsonb_typeof(repeat_schedule) = 'object')
            """, nativeQuery = true)
    boolean isRunning(@Param("scheduleId") UUID scheduleId);

    @Query(value = """
            SELECT ride_id FROM rides
            WHERE driver_id = :driverId AND jsonb_typeof(repeat_schedule) = 'object' ORDER BY created_at
            """, nativeQuery = true)
    List<UUID> findScheduleIdsOf(@Param("driverId") UUID driverId);

    /** Returns 0 when that date of that schedule was already dealt with. */
    @Modifying
    @Query(value = """
            INSERT INTO schedule_occurrences (series_ride_id, occurrence_date)
            VALUES (:seriesId, :date) ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int claim(@Param("seriesId") UUID seriesId, @Param("date") LocalDate date);

    @Modifying
    @Query(value = """
            UPDATE schedule_occurrences SET ride_id = :rideId
            WHERE series_ride_id = :seriesId AND occurrence_date = :date
            """, nativeQuery = true)
    void recordRide(@Param("seriesId") UUID seriesId, @Param("date") LocalDate date, @Param("rideId") UUID rideId);

    /** Whether the driver already has a ride, in any state, leaving at this moment. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM rides WHERE driver_id = :driverId AND departure_time = :departure)",
            nativeQuery = true)
    boolean hasRideAt(@Param("driverId") UUID driverId, @Param("departure") OffsetDateTime departure);

    /** The schedule's own ride and everything generated from it that has not left or been cancelled. */
    @Query(value = """
            SELECT r.ride_id FROM rides r
            WHERE r.status = 'SCHEDULED' AND r.departure_time > now()
              AND (r.ride_id = :seriesId OR r.ride_id IN
                   (SELECT o.ride_id FROM schedule_occurrences o WHERE o.series_ride_id = :seriesId))
            """, nativeQuery = true)
    List<UUID> findUpcomingRideIds(@Param("seriesId") UUID seriesId);

    /** A targeted update: saving the entity could overwrite a seat count changed meanwhile. */
    @Modifying
    @Query(value = "UPDATE rides SET repeat_schedule = NULL, updated_at = now() WHERE ride_id = :seriesId",
            nativeQuery = true)
    void stop(@Param("seriesId") UUID seriesId);

    /** Returns 0 when this person already sent one for this booking. */
    @Modifying
    @Query(value = """
            INSERT INTO ride_follow_ups (booking_id, sender_id) VALUES (:bookingId, :senderId)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int claimFollowUp(@Param("bookingId") UUID bookingId, @Param("senderId") UUID senderId);

    /**
     * A late cancellation is the rider pulling out of an accepted seat less than {@code hours} before
     * departure, without the system having forced it. Giving up after departure (the driver never came) and
     * pulling out of a seat only granted inside the window are not counted.
     */
    @Query(value = """
            SELECT count(*) FILTER (WHERE b.status = 'CANCELLED'
                       AND b.cancelled_by = 'PASSENGER'
                       AND b.decided_at IS NOT NULL
                       AND NOT b.system_cancelled
                       AND b.cancelled_at > r.departure_time - make_interval(hours => :hours)
                       AND b.cancelled_at < r.departure_time
                       AND b.decided_at <= r.departure_time - make_interval(hours => :hours)) AS "lateCancellations",
                   count(*) FILTER (WHERE b.status = 'NO_SHOW') AS "noShows"
            FROM bookings b JOIN rides r ON r.ride_id = b.ride_id
            WHERE b.passenger_id = :passengerId
            """, nativeQuery = true)
    Counts countsFor(@Param("passengerId") UUID passengerId, @Param("hours") int hours);

    interface Counts {
        long getLateCancellations();

        long getNoShows();
    }
}
