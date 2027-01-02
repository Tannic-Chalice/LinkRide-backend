package com.linkride.backend.discovery.meeting;

import com.linkride.backend.college.College;
import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.discovery.PassengerSearchContext;
import com.linkride.backend.discovery.TripSearchRequest;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.route.RouteResult;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.NearestPointOnRoute;
import com.linkride.backend.route.geometry.RouteEtaCalculator;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * For each ride that passes near enough, where this rider should meet it. Points are ranked by estimate,
 * and only the best few are checked with the router, which alone decides what a detour costs.
 */
@Component
@RequiredArgsConstructor
public class MeetingPointFinder {

    /**
     * @param point the end of the rider's trip that is not campus: the pickup, or going home the drop
     * @param road the ride's road with this stop in it
     * @param further outside the usual limits, shown only when there is little else
     */
    public record MeetingOffer(Ride ride, LatLng point, boolean riderEndIsPickup, RiderTime.RiderLeg leg,
                               int addedSeconds, int driverTotalExtraSeconds, OffsetDateTime meetTime,
                               OffsetDateTime reachTime, LatLng pickup, LatLng drop, RouteGeometry road,
                               double pickupAlong, double dropAlong, boolean further) {

        public OffsetDateTime pickupTime() {
            return RouteEtaCalculator.etaAt(ride.getDepartureTime(), road, pickupAlong);
        }

        public OffsetDateTime dropTime() {
            return RouteEtaCalculator.etaAt(ride.getDepartureTime(), road, dropAlong);
        }

        public double cost(double driverMinuteWeight) {
            return leg.minutes() + driverMinuteWeight * addedSeconds / 60.0;
        }
    }

    private record Candidate(LatLng point, RiderTime.RiderLeg leg, boolean further, double estimate) {
    }

    private record Promising(Ride ride, NearestPointOnRoute campusEnd, List<Candidate> candidates) {
    }

    /** How much more one search may ask of the router. */
    private static final class RouterBudget {

        private final long deadline;
        private final int maxFailures;
        private int calls;
        private int failures;

        private RouterBudget(MatchingProperties properties) {
            deadline = System.nanoTime() + Duration.ofSeconds(properties.getRoutingBudgetSeconds()).toNanos();
            maxFailures = properties.getMaxRouterFailures();
            calls = properties.getMaxRouterCalls();
        }

        private boolean spent() {
            return calls <= 0 || failures >= maxFailures || System.nanoTime() > deadline;
        }

        private void used(boolean answered) {
            calls--;
            // Only failures in a row say the router is down.
            failures = answered ? 0 : failures + 1;
        }
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    // The campus end of a rider's trip has to be on the driver's road.
    private static final double CAMPUS_END_METERS = 1000;
    private static final double ON_ROAD_METERS = 30;

    private final StopRouter stopRouter;
    private final HubSource hubs;
    private final MatchingProperties properties;
    private final UserRepository users;
    private final RouteGeometryBuilder geometryBuilder;

    public List<MeetingOffer> find(PassengerSearchContext context, List<Ride> rides) {
        TripSearchRequest request = context.getRequest();
        College college = users.findById(context.getPassengerId()).map(user -> user.getCollege())
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));
        LatLng origin = point(request.getOrigin());
        LatLng destination = point(request.getDestination());
        boolean toCampus = StopRouter.fromCampus(college, origin) >= StopRouter.fromCampus(college, destination);
        LatLng riderEnd = toCampus ? origin : destination;
        LatLng campusEnd = toCampus ? destination : origin;

        Comparator<Candidate> best = Comparator.comparing(Candidate::further)
                .thenComparingDouble(Candidate::estimate);
        List<Promising> nearest = rides.stream()
                .filter(ride -> ride.getAvailableSeats() >= request.getPassengerCount())
                .map(ride -> promising(ride, request, riderEnd, campusEnd, toCampus, best))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing((Promising found) -> found.candidates().get(0), best))
                .toList();

        // A ride that turns out not to fit does not use up one of the places.
        RouterBudget budget = new RouterBudget(properties);
        List<MeetingOffer> offers = new ArrayList<>();
        for (Promising found : nearest) {
            if (offers.size() == properties.getMaxRoutedRides() || budget.spent()) {
                break;
            }
            offer(found, campusEnd, toCampus, budget).ifPresent(offers::add);
        }

        Comparator<MeetingOffer> soonest = Comparator.comparing(MeetingOffer::reachTime);
        List<MeetingOffer> results = new ArrayList<>(
                offers.stream().filter(offer -> !offer.further()).sorted(soonest).toList());
        if (results.size() < properties.getMinResults()) {
            results.addAll(offers.stream().filter(MeetingOffer::further).sorted(soonest).toList());
        }
        return results;
    }

    // The places worth asking the router about for one ride, judged without it.
    private Optional<Promising> promising(Ride ride, TripSearchRequest request, LatLng riderEnd, LatLng campusEnd,
                                          boolean toCampus, Comparator<Candidate> best) {
        RouteGeometry road = ride.getRouteGeometry();
        if (road == null) {
            return Optional.empty();
        }
        NearestPointOnRoute campus = road.nearestPoint(campusEnd.lat(), campusEnd.lng());
        if (campus.distanceMeters() > CAMPUS_END_METERS) {
            return Optional.empty();
        }
        Integer asked = toCampus ? request.getMaxWalkToPickupMeters() : request.getMaxWalkFromDropMeters();
        int walkLimit = asked != null ? asked : properties.getWalkLimitMeters();
        Integer tolerance = request.getTimeToleranceMinutes();
        int usualMinutes = tolerance != null ? tolerance : properties.getPickupTimeToleranceMinutes();
        OffsetDateTime wanted = request.getDesiredDepartureTime();

        List<LatLng> points = new ArrayList<>(CandidatePoints.of(road, riderEnd, List.of(), properties));
        points.addAll(hubs.near(road, riderEnd));

        List<Candidate> candidates = new ArrayList<>();
        for (LatLng at : points) {
            NearestPointOnRoute onRoad = road.nearestPoint(at.lat(), at.lng());
            boolean rightWay = toCampus
                    ? onRoad.cumulativeDistanceMeters() < campus.cumulativeDistanceMeters()
                    : onRoad.cumulativeDistanceMeters() > campus.cumulativeDistanceMeters();
            if (!rightWay || (ride.getMaxDetourMinutes() == 0 && onRoad.distanceMeters() > ON_ROAD_METERS)) {
                continue;
            }
            RiderTime.RiderLeg leg = RiderTime.to(riderEnd, at, walkLimit, properties);
            // The rider picked when to set out: at their pickup, or going home when leaving campus.
            OffsetDateTime boards = RouteEtaCalculator.etaAt(ride.getDepartureTime(), road,
                    (toCampus ? onRoad : campus).cumulativeDistanceMeters());
            long off = Math.abs(Duration.between(wanted, boards).toMinutes());
            boolean sameDay = boards.atZoneSameInstant(INDIA).toLocalDate()
                    .equals(wanted.atZoneSameInstant(INDIA).toLocalDate());
            boolean usual = leg.minutes() <= properties.getMaxRiderMinutes() && off <= usualMinutes;
            boolean further = leg.minutes() <= properties.getFurtherRiderMinutes()
                    && (off <= usualMinutes
                    || (off <= properties.getFurtherTimeToleranceMinutes() && sameDay));
            if (!usual && !further) {
                continue;
            }
            // The rider has to be able to get there before the driver does.
            if (boards.isBefore(OffsetDateTime.now().plusSeconds(
                    toCampus ? Math.round(leg.minutes() * 60) : 0))) {
                continue;
            }
            // An older app calls every match a walk from the rider's own door.
            if (!Boolean.TRUE.equals(request.getMeetingPoints())
                    && (leg.mode() != RiderTime.Mode.WALK || !usual)) {
                continue;
            }
            // Off the road and back at about 20 km/h.
            double detourGuess = 2 * onRoad.distanceMeters() / 1000 / 20 * 60;
            candidates.add(new Candidate(at, leg, !usual,
                    leg.minutes() + properties.getDriverMinuteWeight() * detourGuess));
        }
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        candidates.sort(best);
        return Optional.of(new Promising(ride, campus, candidates));
    }

    private Optional<MeetingOffer> offer(Promising found, LatLng campusEnd, boolean toCampus,
                                         RouterBudget budget) {
        Ride ride = found.ride();
        int used = StopRouter.usedSeconds(ride);
        List<LatLng> agreed = stopRouter.agreedStops(ride);
        // With no detour time left, one try is enough to see whether the nearest point is free.
        boolean full = ride.getMaxDetourMinutes() > 0 && used >= ride.getMaxDetourMinutes() * 60;
        List<MeetingOffer> offers = new ArrayList<>();
        for (Candidate candidate : found.candidates().stream()
                .limit(full ? 1 : properties.getRoutedCandidatesPerRide()).toList()) {
            if (budget.spent()) {
                break;
            }
            List<LatLng> stops = new ArrayList<>(agreed);
            stops.add(candidate.point());
            StopRouter.StopRoute routed = stopRouter.route(ride, stops).orElse(null);
            budget.used(routed != null);
            if (routed == null) {
                continue;
            }
            int added = Math.max(0, routed.extraSeconds() - used);
            if (!stopRouter.fits(ride, added, routed.extraSeconds())) {
                continue;
            }
            offers.add(offer(ride, candidate, routed, added, campusEnd, toCampus));
        }
        return offers.stream().min(Comparator.comparing(MeetingOffer::further)
                .thenComparingDouble(offer -> offer.cost(properties.getDriverMinuteWeight())));
    }

    private MeetingOffer offer(Ride ride, Candidate candidate, StopRouter.StopRoute routed, int added,
                               LatLng campusEnd, boolean toCampus) {
        RouteResult route = routed.route();
        RouteGeometry road = geometryBuilder.build(
                route.getPolyline(), route.getDistanceMeters(), route.getDurationSeconds());
        NearestPointOnRoute campus = road.nearestPoint(campusEnd.lat(), campusEnd.lng());
        NearestPointOnRoute meet = road.nearestPoint(candidate.point().lat(), candidate.point().lng());
        LatLng campusOnRoad = new LatLng(campus.lat(), campus.lng());
        double pickupAlong = (toCampus ? meet : campus).cumulativeDistanceMeters();
        double dropAlong = (toCampus ? campus : meet).cumulativeDistanceMeters();
        OffsetDateTime meetTime = RouteEtaCalculator.etaAt(ride.getDepartureTime(), road,
                meet.cumulativeDistanceMeters());
        OffsetDateTime reachTime = toCampus
                ? RouteEtaCalculator.etaAt(ride.getDepartureTime(), road, dropAlong)
                : meetTime.plusSeconds(Math.round(candidate.leg().minutes() * 60));
        return new MeetingOffer(ride, candidate.point(), toCampus, candidate.leg(), added, routed.extraSeconds(),
                meetTime, reachTime,
                toCampus ? candidate.point() : campusOnRoad, toCampus ? campusOnRoad : candidate.point(),
                road, pickupAlong, dropAlong, candidate.further());
    }

    private static LatLng point(GeoPointDto place) {
        return new LatLng(place.getLatitude(), place.getLongitude());
    }
}
