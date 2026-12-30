package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The dashboard's read-only counts. "Students" are the college's accounts that are not admins. */
public interface DashboardRepository extends Repository<CollegeAdmin, UUID> {

    @Query("""
            SELECT u.id FROM User u
            WHERE u.college.collegeId = :collegeId
              AND u.deletedAt IS NULL
              AND u.removedAt IS NULL
              AND u.id NOT IN (SELECT a.userId FROM CollegeAdmin a)
            """)
    List<UUID> studentIds(@Param("collegeId") UUID collegeId);

    @Query("""
            SELECT COUNT(DISTINCT r.rideId) FROM Booking b JOIN b.ride r
            WHERE r.driver.college.collegeId = :collegeId
              AND r.status = com.linkride.backend.ride.RideStatus.COMPLETED
              AND b.status = com.linkride.backend.booking.BookingStatus.COMPLETED
              AND r.departureTime BETWEEN :from AND :to
            """)
    long ridesShared(@Param("collegeId") UUID collegeId,
                     @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);

    @Query("""
            SELECT COALESCE(SUM(b.seatsRequested), 0) FROM Booking b JOIN b.ride r
            WHERE r.driver.college.collegeId = :collegeId
              AND b.status = com.linkride.backend.booking.BookingStatus.COMPLETED
              AND r.departureTime BETWEEN :from AND :to
            """)
    long seatsFilled(@Param("collegeId") UUID collegeId,
                     @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);
}
