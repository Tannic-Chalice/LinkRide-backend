package com.linkride.backend.discovery.meeting;

import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class NoHubs implements HubSource {

    @Override
    public List<LatLng> near(RouteGeometry road, LatLng rider) {
        return List.of();
    }
}
