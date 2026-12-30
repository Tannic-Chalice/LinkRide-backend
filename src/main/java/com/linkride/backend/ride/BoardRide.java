package com.linkride.backend.ride;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One line on a campus board. Deliberately no phone number: that is shared only once a booking is accepted. */
public record BoardRide(UUID rideId, String driverName, GeoPointDto pickup, GeoPointDto destination,
                        OffsetDateTime departureTime, int availableSeats, boolean sameGenderOnly) {

    static BoardRide from(Ride ride) {
        return new BoardRide(ride.getRideId(), ride.getDriver().getFullName(), GeoPoints.toDto(ride.getPickup()),
                GeoPoints.toDto(ride.getDestination()), ride.getDepartureTime(), ride.getAvailableSeats(),
                ride.isSameGenderOnly());
    }
}
