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

    private boolean onCampus(College college, GeoPointDto point) {
        return GeoMath.haversineMeters(college.getCampusLat(), college.getCampusLng(),
                point.getLatitude(), point.getLongitude()) <= radiusMeters;
    }
}
