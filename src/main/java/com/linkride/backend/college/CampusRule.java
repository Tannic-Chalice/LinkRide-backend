package com.linkride.backend.college;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.route.geometry.GeoMath;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** A commute has exactly one end on campus. */
@Component
public class CampusRule {

    private final double radiusMeters;

    public CampusRule(@Value("${linkride.campus.radius-meters:800}") double radiusMeters) {
        this.radiusMeters = radiusMeters;
    }

    /** Empty when neither end is on campus, or both are. */
    public Optional<Direction> directionOf(College college, GeoPointDto pickup, GeoPointDto destination) {
        boolean startsThere = onCampus(college, pickup);
        if (startsThere == onCampus(college, destination)) {
            return Optional.empty();
        }
        return Optional.of(startsThere ? Direction.FROM_CAMPUS : Direction.TO_CAMPUS);
    }

    /** Within the college's distance of its campus point or of any of its gates. */
    private boolean onCampus(College college, GeoPointDto point) {
        double radius = college.getCampusRadiusMeters() != null ? college.getCampusRadiusMeters() : radiusMeters;
        return near(college.getCampusLat(), college.getCampusLng(), point, radius)
                || college.getGates().stream()
                .anyMatch(gate -> near(gate.getLat(), gate.getLng(), point, radius));
    }

    private static boolean near(double lat, double lng, GeoPointDto point, double radius) {
        return GeoMath.haversineMeters(lat, lng, point.getLatitude(), point.getLongitude()) <= radius;
    }
}
