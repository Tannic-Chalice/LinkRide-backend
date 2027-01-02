package com.linkride.backend.transit;

import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;
import com.linkride.backend.transit.TransitData.Network;
import com.linkride.backend.transit.TransitData.Stop;
import com.linkride.backend.discovery.meeting.Roads;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MetroHubsTest {

    @Test
    void offersStationsTheDriverPasses() {
        LatLng start = new LatLng(12.90, 77.50);
        LatLng end = new LatLng(12.90, 77.60);
        RouteGeometry road = new RouteGeometryBuilder().build(Roads.polyline(start, end), 11_000, 1500);
        Stop onTheWay = new Stop("a", "On the way", 12.902, 77.55);
        Stop elsewhere = new Stop("b", "Elsewhere", 12.95, 77.55);
        TransitData data = new TransitData(new Network(List.of(onTheWay, elsewhere), List.of()),
                new Network(List.of(), List.of()));

        assertThat(new MetroHubs(data).near(road, new LatLng(12.97, 77.55)))
                .containsExactly(new LatLng(12.902, 77.55));
    }
}
