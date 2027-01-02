package com.linkride.backend.discovery.meeting;

import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;

import java.util.List;

/** Places a rider can reach by public transport and be picked up at. Empty until the journey options plan. */
public interface HubSource {

    List<LatLng> near(RouteGeometry road, LatLng rider);
}
