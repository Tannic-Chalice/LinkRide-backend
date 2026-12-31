package com.linkride.backend.rating;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.UUID;

public interface RatingRepository extends JpaRepository<Rating, UUID> {

    boolean existsByBooking_BookingIdAndRater_Id(UUID bookingId, UUID raterId);

    @Query("SELECT AVG(r.stars) FROM Rating r WHERE r.ratee.id = :userId")
    Double averageFor(@Param("userId") UUID userId);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM Rating r WHERE r.booking.bookingId IN :bookingIds")
    int deleteByBookingIds(@Param("bookingIds") Collection<UUID> bookingIds);
}
