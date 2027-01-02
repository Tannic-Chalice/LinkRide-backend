package com.linkride.backend.discovery.meeting;

import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CandidatePointsTest {

    private final MatchingProperties properties = new MatchingProperties();
    private final RouteGeometry road = Roads.road(20_000, 2400);

    private static double apart(LatLng a, LatLng b) {
        return GeoMath.haversineMeters(a.lat(), a.lng(), b.lat(), b.lng());
    }

    @Test
    void offersSpreadRoadPointsHalfwayTheDoorAndAgreedStops() {
        LatLng rider = Roads.at(10_000, 2000);
        LatLng agreed = Roads.at(12_000, 0);

        List<LatLng> points = CandidatePoints.of(road, rider, List.of(agreed), properties);

        List<LatLng> onRoad = points.subList(0, 5);
        assertThat(onRoad).allSatisfy(point -> assertThat(apart(point, rider)).isLessThanOrEqualTo(5000));
        for (int i = 0; i < 5; i++) {
            for (int j = i + 1; j < 5; j++) {
                assertThat(apart(onRoad.get(i), onRoad.get(j))).isGreaterThanOrEqualTo(500);
            }
        }
        assertThat(apart(points.get(5), Roads.at(10_000, 1000))).isLessThan(60);
        assertThat(points).contains(rider, agreed);
        assertThat(points).hasSize(8);
    }

    @Test
    void offersNothingWhenTheRoadIsTooFar() {
        assertThat(CandidatePoints.of(road, Roads.at(10_000, 6000), List.of(), properties)).isEmpty();
    }
}
