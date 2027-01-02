package com.linkride.backend.discovery.meeting;

import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.route.geometry.LatLng;

/** How long a rider takes to get to a meeting point: a walk when it is near, otherwise an auto. */
public final class RiderTime {

    public enum Mode { WALK, AUTO }

    public record RiderLeg(Mode mode, double minutes, int meters) {
    }

    // Streets are longer than the straight line, and people walk at 4.8 km/h.
    private static final double STREET_FACTOR = 1.3;
    private static final double WALK_METERS_PER_MINUTE = 80;

    private RiderTime() {
    }

    public static RiderLeg to(LatLng rider, LatLng point, int walkLimitMeters, MatchingProperties p) {
        double road = STREET_FACTOR * GeoMath.haversineMeters(rider.lat(), rider.lng(), point.lat(), point.lng());
        int meters = (int) Math.round(road);
        if (road <= walkLimitMeters) {
            return new RiderLeg(Mode.WALK, road / WALK_METERS_PER_MINUTE, meters);
        }
        double minutes = p.getAutoWaitMinutes() + road / 1000 / p.getAutoSpeedKmh() * 60;
        return new RiderLeg(Mode.AUTO, minutes, meters);
    }
}
