package com.linkride.backend.route.osrm;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.route.RouteFailureReason;
import com.linkride.backend.route.RouteGenerationState;
import com.linkride.backend.route.RouteResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OsrmRouteProviderTest {

    private static final String QUERY = "?overview=full&geometries=polyline";

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://osrm.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final OsrmRouteProvider provider = new OsrmRouteProvider(builder.build());

    private static GeoPointDto point(double lat, double lng) {
        GeoPointDto point = new GeoPointDto();
        point.setLatitude(lat);
        point.setLongitude(lng);
        return point;
    }

    private RouteResult route(List<GeoPointDto> waypoints) {
        return provider.computeRoute(point(13.06, 77.57), waypoints, point(12.92, 77.49));
    }

    @Test
    void sendsLongitudeFirstThroughEveryWaypoint() {
        server.expect(requestTo("http://osrm.test/route/v1/driving/77.57,13.06;77.53,12.97;77.49,12.92" + QUERY))
                .andRespond(withSuccess("""
                        {"code":"Ok","routes":[{"geometry":"abc","distance":18234.6,"duration":2101.4}]}""",
                        MediaType.APPLICATION_JSON));

        RouteResult result = route(List.of(point(12.97, 77.53)));

        server.verify();
        assertThat(result.getState()).isEqualTo(RouteGenerationState.READY);
        assertThat(result.getPolyline()).isEqualTo("abc");
        assertThat(result.getDistanceMeters()).isEqualTo(18235);
        assertThat(result.getDurationSeconds()).isEqualTo(2101);
    }

    @Test
    void noRoadBetweenThePointsIsUnroutable() {
        server.expect(requestTo("http://osrm.test/route/v1/driving/77.57,13.06;77.49,12.92" + QUERY))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"NoRoute\"}"));

        RouteResult result = route(null);

        assertThat(result.getState()).isEqualTo(RouteGenerationState.UNROUTABLE);
        assertThat(result.getFailureReason()).isEqualTo(RouteFailureReason.ZERO_RESULTS);
    }

    @Test
    void aBusyServerLeavesTheRoutePending() {
        server.expect(requestTo("http://osrm.test/route/v1/driving/77.57,13.06;77.49,12.92" + QUERY))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        RouteResult result = route(null);

        assertThat(result.getState()).isEqualTo(RouteGenerationState.PENDING);
        assertThat(result.getFailureReason()).isEqualTo(RouteFailureReason.OVER_QUERY_LIMIT);
    }
}
