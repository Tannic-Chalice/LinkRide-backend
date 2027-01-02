package com.linkride.backend.discovery.meeting;

import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RoutePoint;
import com.linkride.backend.route.geometry.RouteGeometry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Where this rider and this driver could meet, before any of it is checked with the router: points on the
 * driver's road, halfway, the rider's door and the stops already agreed. Empty when the road is too far.
 */
public final class CandidatePoints {

    private static final double SAMPLE_METERS = 100;
    private static final double SPACING_METERS = 500;

    private CandidatePoints() {
    }

    public static List<LatLng> of(RouteGeometry road, LatLng rider, List<LatLng> agreedStops, MatchingProperties p) {
        List<LatLng> near = samples(road).stream()
                .filter(point -> meters(rider, point) <= p.getSearchRadiusMeters())
                .sorted(Comparator.comparingDouble(point -> meters(rider, point)))
                .toList();
        if (near.isEmpty()) {
            return List.of();
        }
        List<LatLng> points = new ArrayList<>();
        for (LatLng point : near) {
            if (points.size() < p.getRoadCandidates()
                    && points.stream().allMatch(taken -> meters(taken, point) >= SPACING_METERS)) {
                points.add(point);
            }
        }
        LatLng nearest = near.get(0);
        points.add(new LatLng((rider.lat() + nearest.lat()) / 2, (rider.lng() + nearest.lng()) / 2));
        points.add(rider);
        points.addAll(agreedStops);
        return points;
    }

    // A route's own points can be far apart, so fill in between them.
    private static List<LatLng> samples(RouteGeometry road) {
        List<RoutePoint> points = road.points();
        List<LatLng> samples = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            LatLng from = new LatLng(points.get(i).lat(), points.get(i).lng());
            samples.add(from);
            if (i + 1 < points.size()) {
                RoutePoint to = points.get(i + 1);
                int steps = (int) (GeoMath.haversineMeters(from.lat(), from.lng(), to.lat(), to.lng()) / SAMPLE_METERS);
                for (int step = 1; step < steps; step++) {
                    double part = (double) step / steps;
                    samples.add(new LatLng(from.lat() + (to.lat() - from.lat()) * part,
                            from.lng() + (to.lng() - from.lng()) * part));
                }
            }
        }
        return samples;
    }

    private static double meters(LatLng a, LatLng b) {
        return GeoMath.haversineMeters(a.lat(), a.lng(), b.lat(), b.lng());
    }
}
