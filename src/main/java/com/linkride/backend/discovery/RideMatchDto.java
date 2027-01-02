package com.linkride.backend.discovery;

import com.linkride.backend.booking.FareCalculator;
import com.linkride.backend.booking.FareSettings;
import com.linkride.backend.discovery.meeting.MeetingPointFinder;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.vehicle.VehicleResponseDTO;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import lombok.Builder;
import lombok.Data;

import java.util.UUID;

/**
 * A single search result: a ride and where this rider would meet it. {@code pickup} and {@code drop} carry the
 * meeting point, so booking is the same as it was. The older scoring fields stay for installed apps.
 */
@Data
@Builder
public class RideMatchDto {

    private UUID rideId;
    private LatLngDto pickup;
    private LatLngDto drop;
    private double overlapFraction;
    private double driverDetourTimeSeconds;
    private double passengerDetourRatio;
    private double walkFraction;
    private double benefitRatio;
    private double timeWindowOffsetMinutes;
    private double score;
    private boolean paretoOptimal;

    // What the app shows on a ride card.
    private String driverName;
    private BigDecimal driverRating;
    private VehicleResponseDTO vehicle;
    private String originName;
    private String destinationName;
    private OffsetDateTime departureTime;
    private OffsetDateTime pickupTime;
    private OffsetDateTime dropTime;
    private Integer availableSeats;
    private Integer walkToPickupMeters;
    private Integer walkFromDropMeters;
    private BigDecimal fareEstimate;

    // Meet in the middle.
    private LatLngDto meetPoint;
    private String meetBy;
    private int meetMinutes;
    private int driverExtraMinutes;
    private OffsetDateTime reachTime;
    /** Outside the usual limits, shown because there is little else. */
    private boolean further;

    public static RideMatchDto from(MeetingPointFinder.MeetingOffer offer, TripSearchRequest request,
                                    MatchingProperties properties) {
        Ride ride = offer.ride();
        int walk = offer.leg().meters();
        OffsetDateTime pickupTime = offer.pickupTime();
        return RideMatchDto.builder()
                .rideId(ride.getRideId())
                .driverName(ride.getDriver().getFullName())
                .driverRating(ride.getDriver().getAverageRating())
                .vehicle(ride.getVehicle() == null ? null : VehicleResponseDTO.from(ride.getVehicle()))
                .originName(ride.getPickup().getName())
                .destinationName(ride.getDestination().getName())
                .departureTime(ride.getDepartureTime())
                .pickupTime(pickupTime)
                .dropTime(offer.dropTime())
                .availableSeats(ride.getAvailableSeats())
                .walkToPickupMeters(offer.riderEndIsPickup() ? walk : 0)
                .walkFromDropMeters(offer.riderEndIsPickup() ? 0 : walk)
                .fareEstimate(FareCalculator.estimate(offer.road(), offer.pickupAlong(), offer.dropAlong(),
                        request.getPassengerCount(), FareSettings.driverCostPerKm(ride.getDriver())))
                .pickup(new LatLngDto(offer.pickup().lat(), offer.pickup().lng()))
                .drop(new LatLngDto(offer.drop().lat(), offer.drop().lng()))
                .driverDetourTimeSeconds(offer.addedSeconds())
                .timeWindowOffsetMinutes(
                        Math.abs(Duration.between(request.getDesiredDepartureTime(), pickupTime).toMinutes()))
                .score(offer.cost(properties.getDriverMinuteWeight()))
                .meetPoint(new LatLngDto(offer.point().lat(), offer.point().lng()))
                .meetBy(offer.leg().mode().name())
                .meetMinutes((int) Math.ceil(offer.leg().minutes()))
                .driverExtraMinutes((int) Math.ceil(offer.addedSeconds() / 60.0))
                .reachTime(offer.reachTime())
                .further(offer.further())
                .build();
    }
}
