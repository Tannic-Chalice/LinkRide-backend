package com.linkride.backend.booking;

import com.linkride.backend.location.GeoPoint;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.route.geometry.NearestPointOnRoute;
import com.linkride.backend.route.geometry.RouteEtaCalculator;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.vehicle.VehicleResponseDTO;
import com.linkride.backend.ride.Ride;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Data
@Builder
public class BookingResponse {

    private UUID bookingId;
    private UUID rideId;
    private UUID passengerId;
    /** Only set while the booking is ACCEPTED or CHECKED_IN. */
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

    /** Only for the ride's driver, on a request still waiting for their answer. */
    private RiderRecord riderRecord;

    private String passengerName;
    private BigDecimal passengerRating;
    /** How far the pickup is from the driver's route. */
    private Integer pickupOffRouteMeters;
    /** Minutes this rider's stop adds to the drive. */
    private Integer addedMinutes;
    /** When the driver would reach the end of the ride with this rider aboard. */
    private OffsetDateTime driverArrivalTime;
    /** When the driver should reach the pickup. */
    private OffsetDateTime pickupTime;
    private OffsetDateTime riderPaidAt;
    private OffsetDateTime paymentReceivedAt;
    private PaymentMethod paymentMethod;
    private String paymentReference;
    private BigDecimal paidAmount;
    private OffsetDateTime paymentDisputedAt;
    /** The rating the person asking has already given for this booking, or null. */
    private GivenRating myRating;

    public record GivenRating(int stars, List<String> tags) {
        static GivenRating from(Rating rating) {
            return new GivenRating(rating.getStars(),
                    rating.getTags() == null || rating.getTags().isEmpty() ? List.of() : List.of(rating.getTags().split(", ")));
        }
    }

    public static BookingResponse from(Booking booking) {
        // Phone numbers are shared only while the two still have a ride to coordinate.
        boolean active = booking.getStatus() == BookingStatus.ACCEPTED || booking.getStatus() == BookingStatus.CHECKED_IN;

        RouteGeometry geometry = booking.getRide().getRouteGeometry();
        NearestPointOnRoute pickup = geometry == null ? null
                : geometry.nearestPoint(booking.getPickupLat(), booking.getPickupLng());

        Integer added = booking.getAddedSeconds();
        OffsetDateTime leaves = booking.getRide().getDepartureTime();
        Integer drive = booking.getRide().getEstimatedDurationSeconds();
        // A request still waiting is not in the ride's road yet.
        int notYetOnRoad = booking.getStatus() == BookingStatus.PENDING && added != null ? added : 0;

        return BookingResponse.builder()
                .addedMinutes(added == null ? null : (int) Math.ceil(added / 60.0))
                .driverArrivalTime(leaves == null || drive == null ? null : leaves.plusSeconds(drive + notYetOnRoad))
                .passengerName(booking.getPassenger().getFullName())
                .passengerRating(booking.getPassenger().getAverageRating())
                .pickupOffRouteMeters(pickup == null ? null : (int) Math.round(pickup.distanceMeters()))
                .pickupTime(pickup == null || booking.getRide().getDepartureTime() == null ? booking.getRide().getDepartureTime() : RouteEtaCalculator.etaAt(
                        booking.getRide().getDepartureTime(), geometry, pickup.cumulativeDistanceMeters()))
                .riderPaidAt(booking.getRiderPaidAt())
                .paymentReceivedAt(booking.getPaymentReceivedAt())
                .paymentMethod(booking.getPaymentMethod())
                .paymentReference(booking.getPaymentReference())
                .paidAmount(booking.getPaidAmount())
                .paymentDisputedAt(booking.getPaymentDisputedAt())
                .bookingId(booking.getBookingId())
                .rideId(booking.getRide().getRideId())
                .passengerId(booking.getPassenger().getId())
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
                .fareEstimate(fare(booking))
                .build();
    }

    static BigDecimal fare(Booking booking) {
        RouteGeometry road = booking.getRide().getRouteGeometry();
        if (road != null && booking.getAgreedMeters() != null) {
            return FareCalculator.estimate(road, 0, booking.getAgreedMeters(), booking.getSeatsRequested(),
                    FareSettings.driverCostPerKm(booking.getRide().getDriver()));
        }
        return FareCalculator.estimate(booking.getRide().getRouteGeometry(), booking,
                FareSettings.driverCostPerKm(booking.getRide().getDriver()));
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
                .driverRating(ride.getDriver().getAverageRating())
                .pickup(place(ride.getPickup()))
                .destination(place(ride.getDestination()))
                .routePolyline(ride.getRoutePolyline())
                .estimatedDurationSeconds(ride.getEstimatedDurationSeconds())
                .vehicle(ride.getVehicle() == null ? null : VehicleResponseDTO.from(ride.getVehicle()))
                .build();
    }

    private static GeoPointDto place(GeoPoint point) {
        return point == null || point.getPoint() == null ? null : GeoPoints.toDto(point);
    }
}
