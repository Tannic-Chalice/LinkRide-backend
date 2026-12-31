package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TripLinkRepository extends JpaRepository<TripLink, String> {

    Optional<TripLink> findByRideIdAndCreatedBy(UUID rideId, UUID createdBy);

    void deleteByCreatedBy(UUID createdBy);

    void deleteByRideIdAndCreatedBy(UUID rideId, UUID createdBy);
}
