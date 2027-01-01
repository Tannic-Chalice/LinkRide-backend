package com.linkride.backend.booking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface BookingRepository extends JpaRepository<Booking, UUID> {

    List<Booking> findByRide_RideId(UUID rideId);

    List<Booking> findByRide_Driver_Id(UUID driverId);

    /** Devtools only: every booking on any of these rides, for {@code reset()} to enumerate before deleting. */
    List<Booking> findByRide_RideIdIn(Collection<UUID> rideIds);

    /**
     * Devtools only: bulk cleanup for {@code reset()} — deletes every booking on any of these
     * rides. {@code clearAutomatically = true}: see {@code VehicleRepository#deleteByOwnerIdIn}.
     */
    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM Booking b WHERE b.ride.rideId IN :rideIds")
    int deleteByRide_RideIdIn(@Param("rideIds") Collection<UUID> rideIds);

    /** A cancellation the rider did not choose (suspension, report, account deletion). */
    @Modifying
    @Query(value = "UPDATE bookings SET system_cancelled = true WHERE booking_id = :bookingId", nativeQuery = true)
    void markSystemCancelled(@Param("bookingId") UUID bookingId);

    List<Booking> findByRide_RideIdAndStatus(UUID rideId, BookingStatus status);

    List<Booking> findByPassenger_Id(UUID passengerId);

    List<Booking> findByPassenger_IdAndStatus(UUID passengerId, BookingStatus status);

    /**
     * Backs the duplicate-active-request pre-check (Phase 3.2) — the authoritative guard is
     * {@code uq_bookings_active_ride_passenger} (V5 migration); this is the friendlier error path,
     * so "active" here must stay exactly {@code PENDING}/{@code ACCEPTED} to match that index.
     * Deliberately not a {@code ...StatusIn(List<BookingStatus>)} derived query — that would let a
     * call site pass the wrong set of statuses; hardcoding here makes "active" mean one thing.
     */
    @Query("""
            SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
            FROM Booking b
            WHERE b.ride.rideId = :rideId
              AND b.passenger.id = :passengerId
              AND b.status IN (com.linkride.backend.booking.BookingStatus.PENDING,
                                com.linkride.backend.booking.BookingStatus.ACCEPTED)
            """)
    boolean existsActiveBookingForRideAndPassenger(@Param("rideId") UUID rideId, @Param("passengerId") UUID passengerId);

    /**
     * Driver cancelled the whole ride (RideService.cancelRide, Phase 3.6; widened to
     * {@code CHECKED_IN} in Phase 4.6) — every still-live request, acceptance, or already-boarded
     * passenger is cancelled too. Seats aren't released here: the ride is dead, so its
     * available_seats no longer matters.
     */
    @Modifying
    @Query("""
            UPDATE Booking b SET b.status = com.linkride.backend.booking.BookingStatus.CANCELLED, b.version = b.version + 1,
                   b.cancelledAt = CURRENT_TIMESTAMP,
                   b.cancelledBy = com.linkride.backend.booking.CancelInitiator.DRIVER
            WHERE b.ride.rideId = :rideId
              AND b.status IN (com.linkride.backend.booking.BookingStatus.PENDING,
                                com.linkride.backend.booking.BookingStatus.ACCEPTED,
                                com.linkride.backend.booking.BookingStatus.CHECKED_IN)
            """)
    int cancelAllActiveBookingsForRide(@Param("rideId") UUID rideId);

    /**
     * Driver explicitly started the ride (RideService.startRide, Phase 3.6) — any request still
     * PENDING at that moment never got a decision in time. Distinct from REJECTED: the driver
     * didn't decline it, the driver's own start() call simply overtook it. Never triggered by
     * departureTime passing — ride status only ever changes via explicit driver action.
     */
    @Modifying
    @Query("""
            UPDATE Booking b SET b.status = com.linkride.backend.booking.BookingStatus.EXPIRED, b.version = b.version + 1
            WHERE b.ride.rideId = :rideId
              AND b.status = com.linkride.backend.booking.BookingStatus.PENDING
            """)
    int expireAllPendingBookingsForRide(@Param("rideId") UUID rideId);

    /**
     * Ride completion: riders never picked up become {@code NO_SHOW}. Must run before
     * {@link #completeAllCheckedInBookingsForRide}: if a check-in is still committing, this update
     * waits for it and skips the row, and the later statement then completes it.
     */
    @Modifying
    @Query("""
            UPDATE Booking b SET b.status = com.linkride.backend.booking.BookingStatus.NO_SHOW, b.version = b.version + 1
            WHERE b.ride.rideId = :rideId
              AND b.status = com.linkride.backend.booking.BookingStatus.ACCEPTED
            """)
    int markNoShowAllAcceptedBookingsForRide(@Param("rideId") UUID rideId);

    /**
     * Driver explicitly completed the ride (RideService.completeRide, Phase 3.6; retargeted from
     * {@code ACCEPTED} to {@code CHECKED_IN} in Phase 4.6) — every checked-in passenger's booking
     * completes with it. Targets {@code CHECKED_IN}, not {@code ACCEPTED}: by completion time
     * nothing should still be bare {@code ACCEPTED} — {@code startRide}'s own cascade
     * ({@link #markNoShowAllAcceptedBookingsForRide}) already resolved every {@code ACCEPTED}
     * booking to either {@code CHECKED_IN} or {@code NO_SHOW} before the ride ever reached
     * {@code IN_PROGRESS}.
     */
    @Modifying
    @Query("""
            UPDATE Booking b SET b.status = com.linkride.backend.booking.BookingStatus.COMPLETED, b.version = b.version + 1
            WHERE b.ride.rideId = :rideId
              AND b.status = com.linkride.backend.booking.BookingStatus.CHECKED_IN
            """)
    int completeAllCheckedInBookingsForRide(@Param("rideId") UUID rideId);

    /**
     * Every passenger currently relevant to a ride's boarding progress (Phase 4.5) —
     * accepted-and-not-yet-boarded plus already-boarded. Deliberately hardcoded to this exact
     * pair rather than a generic {@code ...StatusIn(List<BookingStatus>)} method, same reasoning
     * as {@link #existsActiveBookingForRideAndPassenger}: a named, single-purpose query can't be
     * called with the wrong status set by accident.
     */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.ride.rideId = :rideId
              AND b.status IN (com.linkride.backend.booking.BookingStatus.ACCEPTED,
                                com.linkride.backend.booking.BookingStatus.CHECKED_IN)
            """)
    List<Booking> findBoardingCandidatesForRide(@Param("rideId") UUID rideId);

    /**
     * Everyone who may be in the car, for SOS and trip links. Includes {@code NO_SHOW}: that is the
     * driver's word, and taking it would let a driver silence someone sitting next to them.
     */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.ride.rideId = :rideId
              AND b.status IN (com.linkride.backend.booking.BookingStatus.ACCEPTED,
                                com.linkride.backend.booking.BookingStatus.CHECKED_IN,
                                com.linkride.backend.booking.BookingStatus.COMPLETED,
                                com.linkride.backend.booking.BookingStatus.NO_SHOW)
            """)
    List<Booking> findRidersForSafety(@Param("rideId") UUID rideId);

    /** Whether one of the two is riding with the other: still open, or completed since {@code since}. */
    @Query("""
            SELECT COUNT(b) > 0 FROM Booking b
            WHERE ((b.passenger.id = :one AND b.ride.driver.id = :other)
                    OR (b.passenger.id = :other AND b.ride.driver.id = :one))
              AND (b.status IN (com.linkride.backend.booking.BookingStatus.PENDING,
                                com.linkride.backend.booking.BookingStatus.ACCEPTED,
                                com.linkride.backend.booking.BookingStatus.CHECKED_IN)
                   OR (b.status = com.linkride.backend.booking.BookingStatus.COMPLETED AND b.ride.endedAt > :since))
            """)
    boolean shareARide(@Param("one") UUID one, @Param("other") UUID other, @Param("since") OffsetDateTime since);
}
