package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> {

    /** Everyone this user reported or was reported by, unless an admin dismissed the report. */
    @Query("""
            SELECT CASE WHEN r.reporterId = :userId THEN r.reportedId ELSE r.reporterId END
            FROM Report r
            WHERE (r.reporterId = :userId OR r.reportedId = :userId)
              AND r.status <> com.linkride.backend.safety.ReportStatus.DISMISSED
            """)
    Set<UUID> hiddenFrom(@Param("userId") UUID userId);

    /** Rides carrying, as a passenger, someone this user never sees again. */
    @Query("""
            SELECT b.ride.rideId FROM Booking b, Report r
            WHERE b.status IN (com.linkride.backend.booking.BookingStatus.ACCEPTED,
                               com.linkride.backend.booking.BookingStatus.CHECKED_IN)
              AND r.status <> com.linkride.backend.safety.ReportStatus.DISMISSED
              AND ((r.reporterId = :userId AND r.reportedId = b.passenger.id)
                OR (r.reportedId = :userId AND r.reporterId = b.passenger.id))
            """)
    Set<UUID> ridesWithSomeoneHiddenFrom(@Param("userId") UUID userId);

    List<Report> findByCollegeIdOrderByCreatedAtDesc(UUID collegeId);

    @Modifying
    @Query("UPDATE Report r SET r.reporterId = :to WHERE r.reporterId = :from")
    void moveReporter(@Param("from") UUID from, @Param("to") UUID to);

    @Modifying
    @Query("UPDATE Report r SET r.reportedId = :to WHERE r.reportedId = :from")
    void moveReported(@Param("from") UUID from, @Param("to") UUID to);
}
