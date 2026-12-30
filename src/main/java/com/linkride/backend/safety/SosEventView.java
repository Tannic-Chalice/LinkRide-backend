package com.linkride.backend.safety;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.ride.RideStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One SOS as the college sees it. {@code currentDriverLocation} is there only while the ride is still in
 * progress.
 */
public record SosEventView(UUID sosId, OffsetDateTime createdAt, Person raisedBy, UUID rideId, RideStatus rideStatus,
                           Person driver, String vehiclePlate, GeoPointDto destination,
                           Position driverLocation, Position raiserLocation, Position currentDriverLocation) {

    public record Person(UUID id, String name, String phone) {
    }

    public record Position(double latitude, double longitude, OffsetDateTime at) {
    }
}
