package com.linkride.backend.discovery;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Tunable constants for the Trip Discovery matching pipeline, following the same
 * {@code @ConfigurationProperties} pattern as {@link com.linkride.backend.route.google.GoogleMapsProperties}.
 */
@Data
@Component
@ConfigurationProperties(prefix = "linkride.matching")
public class MatchingProperties {

    /**
     * How far (in minutes, each direction) a driver's departure time may be from the passenger's
     * desired departure time to be considered a candidate at all — deliberately wide (design doc
     * §2.4), since actual feasibility is decided later by detour-time math, not this filter.
     */
    private int departureWindowMinutes = 90;

    /**
     * How far (in minutes, each direction) the driver's estimated arrival at the derived pickup
     * point may be from the passenger's desired departure time for a corridor match to survive
     * hard-constraint validation (design doc §5.4 "Time compatibility", Phase 2B.6). Deliberately
     * tighter than {@link #departureWindowMinutes}, which only bounds the ride's overall
     * departure time before any pickup point is known — this checks the driver's ETA at the
     * specific point along the route the passenger would actually board.
     */
    private int pickupTimeToleranceMinutes = 30;

    /**
     * Maximum number of ranked matches returned to the client (design doc §7, "top-K, e.g.
     * 10–20") — truncation happens after sorting, so this never changes which candidate ranks
     * best, only how many of the tail get dropped.
     */
    private int maxRankedMatches = 15;

    // Meet in the middle: see docs/superpowers/specs/2027-01-02-meet-in-the-middle-design.md.
    private int searchRadiusMeters = 5000;
    private int maxMinutesPerRider = 5;
    private int walkLimitMeters = 900;
    private int maxRiderMinutes = 25;
    private int autoWaitMinutes = 4;
    private double autoSpeedKmh = 18;
    private double driverMinuteWeight = 1.5;
    private int roadCandidates = 5;
    private int routedCandidatesPerRide = 3;
    private int maxRoutedRides = 5;
    // Search has to answer before the app gives up at 30 seconds, whatever the router is doing.
    private int maxRouterCalls = 15;
    private int maxRouterFailures = 2;
    private int routingBudgetSeconds = 8;
    private int minResults = 5;
    private int furtherRiderMinutes = 90;
    private int furtherTimeToleranceMinutes = 180;
}
