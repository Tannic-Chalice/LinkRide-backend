package com.linkride.backend.transit;

import com.linkride.backend.discovery.meeting.HubSource;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/** Metro stations the driver passes: easy places for a rider to get to and be found at. */
@Component
@RequiredArgsConstructor
public class MetroHubs implements HubSource {

    private static final double OFF_ROAD_METERS = 500;
    private static final int OFFERED = 3;

    private final TransitData data;

    @Override
    public List<LatLng> near(RouteGeometry road, LatLng rider) {
        return data.metro().stops().stream()
                .map(stop -> new LatLng(stop.lat(), stop.lng()))
                .filter(at -> road.nearestPoint(at.lat(), at.lng()).distanceMeters() <= OFF_ROAD_METERS)
                .sorted(Comparator.comparingDouble(
                        at -> GeoMath.haversineMeters(rider.lat(), rider.lng(), at.lat(), at.lng())))
                .limit(OFFERED)
                .toList();
    }
}
