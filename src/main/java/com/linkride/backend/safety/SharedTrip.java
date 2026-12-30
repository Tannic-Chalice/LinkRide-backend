package com.linkride.backend.safety;

import com.linkride.backend.ride.RideStatus;

import java.time.Instant;

/** Everything a trip link shows. No ids and no phone numbers: the reader has not logged in. */
public record SharedTrip(RideStatus status, String driverName, String vehiclePlate, Location location) {

    public record Location(double latitude, double longitude, Instant updatedAt) {
    }
}
