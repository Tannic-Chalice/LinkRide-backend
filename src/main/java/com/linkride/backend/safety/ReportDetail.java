package com.linkride.backend.safety;

import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.ride.RideStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A report with the one trip it names: the only trip a college admin ever sees. */
public record ReportDetail(ReportSummary summary, String reason, Trip trip, OffsetDateTime closedAt,
                           StudentStatus reportedStatus, OffsetDateTime reportedSuspendedUntil) {

    public record Trip(UUID rideId, GeoPointDto pickup, GeoPointDto destination, OffsetDateTime departureTime,
                       RideStatus rideStatus, BookingStatus bookingStatus) {
    }
}
