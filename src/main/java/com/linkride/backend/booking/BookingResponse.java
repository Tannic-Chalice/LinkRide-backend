package com.linkride.backend.booking;

import com.linkride.backend.vehicle.VehicleResponseDTO;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RouteEtaCalculator;
import com.linkride.backend.route.geometry.NearestPointOnRoute;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.ride.Ride;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
public class BookingResponse {

    private UUID bookingId;
    private UUID rideId;
    private UUID passengerId;
    /** Only set while the booking is ACCEPTED or CHECKED_IN. */
    private String passengerName;
    private String passengerPhone;
    private Integer seatsRequested;

    private double pickupLat;
    private double pickupLng;
    private String pickupLabel;
    private double dropLat;
    private double dropLng;
    private String dropLabel;

    private BookingStatus status;

    private OffsetDateTime requestedAt;
    private OffsetDateTime decidedAt;
    private OffsetDateTime cancelledAt;
    private CancelInitiator cancelledBy;

    private BookingRideSummaryDto ride;

    /** Whole rupees for this rider's stretch, or null when the ride has no route. Display only. */
    private BigDecimal fareEstimate;
    private BigDecimal passengerRating;
    /** How far the pickup is from the driver's route. Null when the route is not known. */
    private Integer pickupOffRouteMeters;
    /** When the driver should reach the pickup, by the planned route. */
    private OffsetDateTime pickupTime;
    private String cancelReason;
    private OffsetDateTime riderPaidAt;
    private OffsetDateTime paymentReceivedAt;

    public static BookingResponse from(Booking booking) {
        // Phone numbers are shared only while the two still have a ride to coordinate.
        boolean active = booking.getStatus() == BookingStatus.ACCEPTED || booking.getStatus() == BookingStatus.CHECKED_IN;

        RouteGeometry route = booking.getRide().getRouteGeometry();
        NearestPointOnRoute pickup = route == null
                ? null : route.nearestPoint(booking.getPickupLat(), booking.getPickupLng());
        return BookingResponse.builder()
                .passengerRating(booking.getPassenger().getRating())
                .pickupOffRouteMeters(pickup == null ? null : (int) Math.round(pickup.distanceMeters()))
                .pickupTime(pickup == null ? booking.getRide().getDepartureTime() : RouteEtaCalculator.etaAt(
                        booking.getRide().getDepartureTime(), route, pickup.cumulativeDistanceMeters()))
                .cancelReason(booking.getCancelReason())
                .riderPaidAt(booking.getRiderPaidAt())
                .paymentReceivedAt(booking.getPaymentReceivedAt())
                .bookingId(booking.getBookingId())
                .rideId(booking.getRide().getRideId())
                .passengerId(booking.getPassenger().getId())
                .passengerName(booking.getPassenger().getFullName())
                .passengerPhone(active ? booking.getPassenger().getPhoneNumber() : null)
                .seatsRequested(booking.getSeatsRequested())
                .pickupLat(booking.getPickupLat())
                .pickupLng(booking.getPickupLng())
                .pickupLabel(booking.getPickupLabel())
                .dropLat(booking.getDropLat())
                .dropLng(booking.getDropLng())
                .dropLabel(booking.getDropLabel())
                .status(booking.getStatus())
                .requestedAt(booking.getCreatedAt())
                .decidedAt(booking.getDecidedAt())
                .cancelledAt(booking.getCancelledAt())
                .cancelledBy(booking.getCancelledBy())
                .ride(rideSummary(booking.getRide(), active))
                .fareEstimate(FareCalculator.estimate(
                        booking.getRide().getRouteGeometry(), booking, FareSettings.driverCostPerKm()))
                .build();
    }

    private static BookingRideSummaryDto rideSummary(Ride ride, boolean active) {
        return BookingRideSummaryDto.builder()
                .rideId(ride.getRideId())
                .driverId(ride.getDriver().getId())
                .driverName(ride.getDriver().getFullName())
                .driverPhone(active ? ride.getDriver().getPhoneNumber() : null)
                .pickupName(ride.getPickup().getName())
                .destinationName(ride.getDestination().getName())
                .departureTime(ride.getDepartureTime())
                .status(ride.getStatus())
                .driverRating(ride.getDriver().getRating())
                .pickup(GeoPoints.toDto(ride.getPickup()))
                .destination(GeoPoints.toDto(ride.getDestination()))
                .routePolyline(ride.getRoutePolyline())
                .estimatedDurationSeconds(ride.getEstimatedDurationSeconds())
                .vehicle(ride.getVehicle() == null ? null : VehicleResponseDTO.from(ride.getVehicle()))
                .build();
    }
}
