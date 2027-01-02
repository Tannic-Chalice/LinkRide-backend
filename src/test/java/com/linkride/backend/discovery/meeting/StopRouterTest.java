package com.linkride.backend.discovery.meeting;

import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideWaypoint;
import com.linkride.backend.ride.RideWaypointRepository;
import com.linkride.backend.route.RouteFailureReason;
import com.linkride.backend.route.RouteProvider;
import com.linkride.backend.route.RouteResult;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StopRouterTest {

    @Mock
    private RouteProvider routeProvider;
    @Mock
    private RideWaypointRepository waypoints;
    @Mock
    private BookingRepository bookings;

    private StopRouter router;
    private Ride ride;

    @BeforeEach
    void setUp() {
        router = new StopRouter(routeProvider, waypoints, bookings, new RouteGeometryBuilder(),
                new com.linkride.backend.discovery.MatchingProperties());
        ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setPickup(GeoPoints.fromDto(point(Roads.at(0, 0))));
        ride.setDestination(GeoPoints.fromDto(point(Roads.at(10_000, 0))));
        ride.setRouteGeometry(Roads.road(10_000, 1200));
        ride.setBaseDurationSeconds(1200);
        ride.setEstimatedDurationSeconds(1500);
    }

    private static GeoPointDto point(LatLng at) {
        GeoPointDto point = new GeoPointDto();
        point.setName("p");
        point.setAddress("p");
        point.setLatitude(at.lat());
        point.setLongitude(at.lng());
        return point;
    }

    private void answers(int seconds) {
        when(routeProvider.computeRoute(any(), any(), any())).thenReturn(RouteResult.ready(
                Roads.polyline(Roads.at(0, 0), Roads.at(10_000, 0)), 10_500, seconds));
    }

    @SuppressWarnings("unchecked")
    private List<Double> sentLatitudes() {
        ArgumentCaptor<List<GeoPointDto>> sent = ArgumentCaptor.forClass(List.class);
        verify(routeProvider).computeRoute(any(), sent.capture(), any());
        return sent.getValue().stream().map(GeoPointDto::getLatitude).toList();
    }

    @Test
    void route_ordersStopsAlongRoad() {
        answers(1300);
        router.route(ride, List.of(Roads.at(8000, 0), Roads.at(2000, 0)));
        assertThat(sentLatitudes()).containsExactly(Roads.at(2000, 0).lat(), Roads.at(8000, 0).lat());
    }

    @Test
    void route_keepsDriverWaypoints() {
        answers(1300);
        RideWaypoint own = new RideWaypoint();
        own.setLocation(GeoPoints.fromDto(point(Roads.at(5000, 0))));
        when(waypoints.findByRide_RideIdOrderBySequenceAsc(ride.getRideId())).thenReturn(List.of(own));

        router.route(ride, List.of(Roads.at(8000, 0)));

        assertThat(sentLatitudes()).hasSize(2);
        assertThat(sentLatitudes().get(0)).isCloseTo(Roads.at(5000, 0).lat(), org.assertj.core.data.Offset.offset(1e-6));
    }

    @Test
    void route_routerPending_isEmpty() {
        when(routeProvider.computeRoute(any(), any(), any()))
                .thenReturn(RouteResult.pending(RouteFailureReason.values()[0]));
        assertThat(router.route(ride, List.of(Roads.at(2000, 0)))).isEmpty();
    }

    @Test
    void route_extraIsAgainstBaseNotCurrent() {
        answers(1600);
        assertThat(router.route(ride, List.of(Roads.at(2000, 0))).orElseThrow().extraSeconds()).isEqualTo(400);
    }
}
