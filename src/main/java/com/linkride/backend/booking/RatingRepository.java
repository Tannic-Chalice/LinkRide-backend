package com.linkride.backend.booking;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RatingRepository extends JpaRepository<Rating, UUID> {

    boolean existsByBookingIdAndRaterId(UUID bookingId, UUID raterId);

    Optional<Rating> findByBookingIdAndRaterId(UUID bookingId, UUID raterId);

    List<Rating> findByRaterId(UUID raterId);
}
