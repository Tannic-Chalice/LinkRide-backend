package com.linkride.backend.discovery.meeting;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideWaypointRepository;
import com.linkride.backend.route.RouteGenerationState;
import com.linkride.backend.route.RouteProvider;
import com.linkride.backend.route.RouteResult;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Asks the router for a driver's road through some rider stops, and what that costs them in time. */
@Component
@RequiredArgsConstructor
public class StopRouter {

    /** @param extraSeconds how much longer than the ride with no rider stops */
    public record StopRoute(RouteResult route, int extraSeconds) {
    }

    // With no detour allowed, a stop on the road still costs the router a few seconds.
    private static final int STOPPING_SECONDS = 60;

    private final RouteProvider routeProvider;
    private final RideWaypointRepository waypoints;
    private final BookingRepository bookings;
    private final RouteGeometryBuilder geometryBuilder;
    private final MatchingProperties properties;

    /** Whether one rider adding this much, taking the ride to this total, is what the driver agreed to. */
    public boolean fits(Ride ride, int addedSeconds, int totalExtraSeconds) {
        int limit = ride.getMaxDetourMinutes() == 0 ? STOPPING_SECONDS : ride.getMaxDetourMinutes() * 60;
        int perRider = ride.getMaxDetourMinutes() == 0 ? STOPPING_SECONDS : properties.getMaxMinutesPerRider() * 60;
        return addedSeconds <= perRider && totalExtraSeconds <= limit;
    }

    /** Draws the road again through whoever still has a seat. Left as it was if the router cannot answer. */
    public void reroute(Ride ride) {
        if (ride.getRouteGeometry() != null) {
            route(ride, agreedStops(ride)).ifPresent(stopRoute -> apply(ride, stopRoute));
        }
    }

    /** Seconds of the driver's detour already taken by riders with a seat. */
    public static int usedSeconds(Ride ride) {
        return ride.getEstimatedDurationSeconds() - baseSeconds(ride);
    }

    /** Empty when the router cannot answer. */
    public Optional<StopRoute> route(Ride ride, List<LatLng> stops) {
        List<GeoPointDto> through = new ArrayList<>();
        waypoints.findByRide_RideIdOrderBySequenceAsc(ride.getRideId())
                .forEach(waypoint -> through.add(GeoPoints.toDto(waypoint.getLocation())));
        stops.forEach(stop -> through.add(point(stop)));
        through.sort(Comparator.comparingDouble(place -> ride.getRouteGeometry()
                .nearestPoint(place.getLatitude(), place.getLongitude()).cumulativeDistanceMeters()));

        RouteResult route = routeProvider.computeRoute(GeoPoints.toDto(ride.getPickup()), through,
                GeoPoints.toDto(ride.getDestination()));
        if (route.getState() != RouteGenerationState.READY) {
            return Optional.empty();
        }
        return Optional.of(new StopRoute(route, route.getDurationSeconds() - baseSeconds(ride)));
    }

    /** Makes this the ride's road. The caller saves the ride. */
    public void apply(Ride ride, StopRoute stopRoute) {
        RouteResult route = stopRoute.route();
        if (ride.getBaseDurationSeconds() == null) {
            ride.setBaseDurationSeconds(ride.getEstimatedDurationSeconds());
        }
        ride.setRoutePolyline(route.getPolyline());
        ride.setEstimatedDistanceMeters(route.getDistanceMeters());
        ride.setEstimatedDurationSeconds(route.getDurationSeconds());
        ride.setRouteGeometry(geometryBuilder.build(
                route.getPolyline(), route.getDistanceMeters(), route.getDurationSeconds()));
    }

    public static int baseSeconds(Ride ride) {
        return ride.getBaseDurationSeconds() != null
                ? ride.getBaseDurationSeconds() : ride.getEstimatedDurationSeconds();
    }

    /** The riders who have a seat. */
    public List<Booking> riders(Ride ride) {
        return bookings.findByRide_RideId(ride.getRideId()).stream()
                .filter(booking -> booking.getStatus() == BookingStatus.ACCEPTED
                        || booking.getStatus() == BookingStatus.CHECKED_IN)
                .toList();
    }

    /** The meeting points of riders who have a seat. */
    public List<LatLng> agreedStops(Ride ride) {
        return riders(ride).stream()
                .map(booking -> meetingPoint(ride, booking))
                .toList();
    }

    /** The end of a rider's trip that is not the campus. */
    public static LatLng meetingPoint(Ride ride, Booking booking) {
        LatLng pickup = new LatLng(booking.getPickupLat(), booking.getPickupLng());
        LatLng drop = new LatLng(booking.getDropLat(), booking.getDropLng());
        College college = ride.getDriver().getCollege();
        return fromCampus(college, pickup) >= fromCampus(college, drop) ? pickup : drop;
    }

    static double fromCampus(College college, LatLng point) {
        return GeoMath.haversineMeters(college.getCampusLat(), college.getCampusLng(), point.lat(), point.lng());
    }

    private static GeoPointDto point(LatLng at) {
        GeoPointDto point = new GeoPointDto();
        point.setName("Rider stop");
        point.setAddress("Rider stop");
        point.setLatitude(at.lat());
        point.setLongitude(at.lng());
        return point;
    }
}
