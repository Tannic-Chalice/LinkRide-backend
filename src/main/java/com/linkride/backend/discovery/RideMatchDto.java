package com.linkride.backend.discovery;

import java.time.OffsetDateTime;
import java.math.BigDecimal;
import com.linkride.backend.vehicle.VehicleResponseDTO;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RouteEtaCalculator;
import com.linkride.backend.route.geometry.NearestPointOnRoute;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.ride.RidePreferencesDto;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.booking.FareSettings;
import com.linkride.backend.booking.FareCalculator;
import com.linkride.backend.discovery.ranking.RankedMatchCandidate;
import com.linkride.backend.discovery.scoring.ScoredMatchCandidate;
import lombok.Builder;
import lombok.Data;

import java.util.UUID;

/**
 * A single search result — a ride sharing a meaningful enough leg of the passenger's journey
 * (Phase 2B.5's {@code minOverlapFraction} gate), with pickup/drop derived from the shared
 * corridor, surviving hard-constraint validation (Phase 2B.6: seat capacity re-check, pickup
 * time-window, drop-before-destination), carrying a scoring breakdown (Phase 2B.7, design doc §6
 * — {@code score} is a cost figure, lower is better), and ranked (Phase 2B.8, design doc §7).
 * Order in {@link TripSearchResponse#getMatches()} is now meaningful — best match first, sorted
 * by {@code score} ascending with documented tie-breaks — and the list is truncated to the
 * configured top-K, so a ride appearing here is one of the best available, not merely a feasible
 * one. {@code paretoOptimal} flags whether any other returned match is at least as good on every
 * cost/benefit component and strictly better on at least one (§7.1).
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
    private String driverName;
    private BigDecimal driverRating;
    private VehicleResponseDTO vehicle;
    private String originName;
    private String destinationName;
    private OffsetDateTime departureTime;
    /** When the driver should reach the pickup, by the planned route. */
    private OffsetDateTime pickupTime;
    private OffsetDateTime dropTime;
    private Integer availableSeats;
    private int walkToPickupMeters;
    private int walkFromDropMeters;
    private BigDecimal fareEstimate;
    private RidePreferencesDto preferences;

    public static RideMatchDto from(RankedMatchCandidate ranked, TripSearchRequest request) {
        ScoredMatchCandidate scored = ranked.scored();
        Ride ride = scored.match().ride();
        RouteGeometry route = ride.getRouteGeometry();
        NearestPointOnRoute pickup = scored.match().pickup();
        NearestPointOnRoute drop = scored.match().drop();
        RidePreferencesDto preferences = new RidePreferencesDto();
        preferences.setQuietRide(ride.getQuietRide());
        preferences.setAc(ride.getAcPreference());
        preferences.setTrunkSpace(ride.getTrunkSpace());
        return RideMatchDto.builder()
                .driverName(ride.getDriver().getFullName())
                .driverRating(ride.getDriver().getRating())
                .vehicle(VehicleResponseDTO.from(ride.getVehicle()))
                .originName(ride.getPickup().getName())
                .destinationName(ride.getDestination().getName())
                .departureTime(ride.getDepartureTime())
                .pickupTime(RouteEtaCalculator.etaAt(ride.getDepartureTime(), route, pickup.cumulativeDistanceMeters()))
                .dropTime(RouteEtaCalculator.etaAt(ride.getDepartureTime(), route, drop.cumulativeDistanceMeters()))
                .availableSeats(ride.getAvailableSeats())
                .walkToPickupMeters(metersBetween(request.getOrigin(), pickup))
                .walkFromDropMeters(metersBetween(request.getDestination(), drop))
                .fareEstimate(FareCalculator.estimate(
                        pickup.cumulativeDistanceMeters(), drop.cumulativeDistanceMeters(),
                        request.getPassengerCount(), FareSettings.driverCostPerKm()))
                .preferences(preferences)
                .rideId(scored.match().ride().getRideId())
                .pickup(new LatLngDto(scored.match().pickup().lat(), scored.match().pickup().lng()))
                .drop(new LatLngDto(scored.match().drop().lat(), scored.match().drop().lng()))
                .overlapFraction(scored.match().corridorRun().overlapFraction())
                .driverDetourTimeSeconds(scored.score().driverDetourTimeSeconds())
                .passengerDetourRatio(scored.score().passengerDetourRatio())
                .walkFraction(scored.score().walkFraction())
                .benefitRatio(scored.score().benefitRatio())
                .timeWindowOffsetMinutes(scored.score().timeWindowOffsetMinutes())
                .score(scored.score().compositeScore())
                .paretoOptimal(ranked.paretoOptimal())
                .build();
    }

    private static int metersBetween(GeoPointDto from, NearestPointOnRoute to) {
        return (int) Math.round(GeoMath.haversineMeters(from.getLatitude(), from.getLongitude(), to.lat(), to.lng()));
    }
}
