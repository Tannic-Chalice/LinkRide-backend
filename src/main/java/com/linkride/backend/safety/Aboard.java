package com.linkride.backend.safety;

import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;

import java.util.List;
import java.util.UUID;

/**
 * Who is in a car right now. People board before the driver presses start, so a checked-in rider counts
 * from that moment.
 */
public final class Aboard {

    private Aboard() {
    }

    public static boolean onARideNow(UUID userId, RideRepository rides, BookingRepository bookings) {
        return rides.findByDriver_IdIn(List.of(userId)).stream()
                .anyMatch(ride -> ride.getStatus() == RideStatus.IN_PROGRESS || hasBoardedRiders(ride, bookings))
                || bookings.findByPassenger_Id(userId).stream()
                .anyMatch(booking -> {
                    RideStatus ride = booking.getRide().getStatus();
                    return ride == RideStatus.IN_PROGRESS && (booking.getStatus() == BookingStatus.ACCEPTED
                            || booking.getStatus() == BookingStatus.CHECKED_IN)
                            || ride == RideStatus.SCHEDULED && booking.getStatus() == BookingStatus.CHECKED_IN;
                });
    }

    /** A ride not yet started that already has someone in it. */
    public static boolean hasBoardedRiders(Ride ride, BookingRepository bookings) {
        return ride.getStatus() == RideStatus.SCHEDULED
                && bookings.findByRide_RideId(ride.getRideId()).stream()
                .anyMatch(booking -> booking.getStatus() == BookingStatus.CHECKED_IN);
    }
}
