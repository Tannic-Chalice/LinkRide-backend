package com.linkride.backend.discovery.meeting;

import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.PolylineCodec;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;

import java.util.List;

/** A straight road going north from 12.90, 77.50, for tests. */
public final class Roads {

    static LatLng at(double northMeters, double eastMeters) {
        double lat = 12.90 + northMeters / 111_195.0;
        return new LatLng(lat, 77.50 + eastMeters / (111_195.0 * Math.cos(Math.toRadians(12.90))));
    }

    public static String polyline(LatLng... points) {
        return PolylineCodec.encode(List.of(points));
    }

    static RouteGeometry road(int meters, int seconds) {
        return new RouteGeometryBuilder().build(polyline(at(0, 0), at(meters, 0)), meters, seconds);
    }
}
