package com.linkride.backend.discovery.meeting;

import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.college.College;
import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.discovery.PassengerSearchContext;
import com.linkride.backend.discovery.TripSearchRequest;
import com.linkride.backend.entity.User;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideWaypointRepository;
import com.linkride.backend.route.RouteFailureReason;
import com.linkride.backend.route.RouteProvider;
import com.linkride.backend.route.RouteResult;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** A 20 km road going north to the campus, driven in 40 minutes. */
@ExtendWith(MockitoExtension.class)
class MeetingPointFinderTest {

    private static final OffsetDateTime LEAVES = OffsetDateTime.parse("2027-03-03T08:00:00+05:30");
    private static final LatLng CAMPUS = Roads.at(20_000, 0);

    @Mock
    private RouteProvider routeProvider;
    @Mock
    private RideWaypointRepository waypoints;
    @Mock
    private BookingRepository bookings;
    @Mock
    private UserRepository users;

    private MeetingPointFinder finder;
    private final UUID passengerId = UUID.randomUUID();
    private final College college = new College();
    // How much longer the router says the ride takes with the stop in it.
    private int detourSeconds = 120;
    // An app from before meeting points does not say it can show them.
    private Boolean meetingPoints = true;

    @BeforeEach
    void setUp() {
        college.setCampusLat(CAMPUS.lat());
        college.setCampusLng(CAMPUS.lng());
        User passenger = new User();
        passenger.setCollege(college);
        lenient().when(users.findById(passengerId)).thenReturn(Optional.of(passenger));
        lenient().when(routeProvider.computeRoute(any(), any(), any())).thenAnswer(call -> RouteResult.ready(
                Roads.polyline(Roads.at(0, 0), CAMPUS), 20_000, 2400 + detourSeconds));
        StopRouter router = new StopRouter(routeProvider, waypoints, bookings, new RouteGeometryBuilder(),
                new MatchingProperties());
        finder = new MeetingPointFinder(router, (road, rider) -> java.util.List.of(), new MatchingProperties(), users,
                new RouteGeometryBuilder());
    }

    private static GeoPointDto point(LatLng at) {
        GeoPointDto point = new GeoPointDto();
        point.setName("p");
        point.setAddress("p");
        point.setLatitude(at.lat());
        point.setLongitude(at.lng());
        return point;
    }

    private Ride ride(LatLng from, LatLng to) {
        User driver = new User();
        driver.setCollege(college);
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setDriver(driver);
        ride.setPickup(GeoPoints.fromDto(point(from)));
        ride.setDestination(GeoPoints.fromDto(point(to)));
        ride.setDepartureTime(LEAVES);
        ride.setAvailableSeats(3);
        ride.setRouteGeometry(new RouteGeometryBuilder().build(Roads.polyline(from, to), 20_000, 2400));
        ride.setBaseDurationSeconds(2400);
        ride.setEstimatedDurationSeconds(2400);
        return ride;
    }

    private Ride toCampus() {
        return ride(Roads.at(0, 0), CAMPUS);
    }

    private List<MeetingPointFinder.MeetingOffer> search(LatLng from, LatLng to, OffsetDateTime at, List<Ride> rides) {
        TripSearchRequest request = new TripSearchRequest();
        request.setOrigin(point(from));
        request.setDestination(point(to));
        request.setDesiredDepartureTime(at);
        request.setPassengerCount(1);
        request.setMeetingPoints(meetingPoints);
        return finder.find(PassengerSearchContext.builder().passengerId(passengerId).request(request).build(), rides);
    }

    // Beside the middle of the road, which the driver reaches at about 8:20.
    private List<MeetingPointFinder.MeetingOffer> searchFrom(double eastMeters, Ride... rides) {
        return search(Roads.at(10_000, eastMeters), CAMPUS, LEAVES.plusMinutes(20), List.of(rides));
    }

    @Test
    void findsARideThreeKilometresAway() {
        assertThat(searchFrom(3000, toCampus())).singleElement().satisfies(offer -> {
            assertThat(offer.riderEndIsPickup()).isTrue();
            assertThat(offer.addedSeconds()).isEqualTo(120);
            assertThat(offer.further()).isFalse();
            assertThat(offer.leg().minutes()).isLessThanOrEqualTo(25);
        });
    }

    @Test
    void doesNotFindARideSixKilometresAway() {
        assertThat(searchFrom(6000, toCampus())).isEmpty();
    }

    @Test
    void refusesARiderWhoAddsSixMinutes() {
        detourSeconds = 360;
        assertThat(searchFrom(3000, toCampus())).isEmpty();
    }

    @Test
    void refusesARiderWhoAddsAFewSecondsOverFiveMinutes() {
        detourSeconds = 330;
        assertThat(searchFrom(3000, toCampus())).isEmpty();
    }

    @Test
    void offersOnlyTheRoadWhenTheDriverWillNotDetour() {
        detourSeconds = 20;
        Ride ride = toCampus();
        ride.setMaxDetourMinutes(0);

        assertThat(searchFrom(2000, ride)).singleElement().satisfies(offer ->
                assertThat(ride.getRouteGeometry().nearestPoint(offer.point().lat(), offer.point().lng())
                        .distanceMeters()).isLessThan(30));
    }

    @Test
    void countsWhatIsAlreadyAgreed() {
        Ride ride = toCampus();
        // Eight minutes of the ten are already used, and this stop would add three more.
        ride.setEstimatedDurationSeconds(2400 + 480);
        detourSeconds = 660;
        assertThat(searchFrom(3000, ride)).isEmpty();
    }

    @Test
    void leavesARideOutWhenTheRouterIsDown() {
        lenient().when(routeProvider.computeRoute(any(), any(), any()))
                .thenReturn(RouteResult.pending(RouteFailureReason.values()[0]));
        assertThat(searchFrom(3000, toCampus())).isEmpty();
    }

    @Test
    void givesUpOnARouterThatKeepsFailing() {
        lenient().when(routeProvider.computeRoute(any(), any(), any()))
                .thenReturn(RouteResult.pending(RouteFailureReason.values()[0]));
        List<Ride> rides = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            rides.add(toCampus());
        }
        searchFrom(3000, rides.toArray(Ride[]::new));
        verify(routeProvider, times(2)).computeRoute(any(), any(), any());
    }

    @Test
    void triesFurtherRidesWhenTheNearestHaveNoDetourLeft() {
        List<Ride> rides = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Ride full = toCampus();
            full.getPickup().setName("full");
            full.setMaxDetourMinutes(5);
            full.setEstimatedDurationSeconds(2400 + 300);
            rides.add(full);
        }
        Ride free = toCampus();
        rides.add(free);
        lenient().when(routeProvider.computeRoute(any(), any(), any())).thenAnswer(call -> {
            boolean full = "full".equals(call.<GeoPointDto>getArgument(0).getName());
            return RouteResult.ready(Roads.polyline(Roads.at(0, 0), CAMPUS), 20_000, 2400 + (full ? 600 : 120));
        });

        assertThat(searchFrom(3000, rides.toArray(Ride[]::new))).extracting(offer -> offer.ride().getRideId())
                .contains(free.getRideId());
    }

    @Test
    void neverOffersAPickupTheRiderCannotReachInTime() {
        Ride gone = toCampus();
        gone.setDepartureTime(OffsetDateTime.now().minusHours(1));

        assertThat(search(Roads.at(10_000, 3000), CAMPUS, OffsetDateTime.now().plusMinutes(10), List.of(gone)))
                .isEmpty();
    }

    @Test
    void neverHandsOutAnotherRidersDoor() {
        Ride ride = toCampus();
        LatLng someonesDoor = Roads.at(10_050, 780);
        com.linkride.backend.booking.Booking booking = new com.linkride.backend.booking.Booking();
        booking.setStatus(com.linkride.backend.booking.BookingStatus.ACCEPTED);
        booking.setPickupLat(someonesDoor.lat());
        booking.setPickupLng(someonesDoor.lng());
        booking.setDropLat(CAMPUS.lat());
        booking.setDropLng(CAMPUS.lng());
        lenient().when(bookings.findByRide_RideId(ride.getRideId())).thenReturn(List.of(booking));

        // Stopping at that door costs nothing, so it would win if it were on offer.
        lenient().when(routeProvider.computeRoute(any(), any(), any())).thenAnswer(call -> {
            List<GeoPointDto> through = call.getArgument(1);
            boolean onlyTheDoor = through.stream().allMatch(stop -> stop.getLatitude() == someonesDoor.lat());
            return RouteResult.ready(Roads.polyline(Roads.at(0, 0), CAMPUS), 20_000,
                    2400 + (onlyTheDoor ? 0 : 200));
        });

        assertThat(searchFrom(800, ride)).hasSize(1).noneMatch(offer -> offer.point().equals(someonesDoor));
    }

    @Test
    void anOlderAppIsOnlyOfferedWhatItCanWalkTo() {
        meetingPoints = null;

        // Far from the road, the only thing it can be told is "the driver comes to your door".
        assertThat(searchFrom(3000, toCampus()))
                .allMatch(offer -> offer.leg().mode() == RiderTime.Mode.WALK);
        assertThat(searchFrom(300, toCampus())).singleElement()
                .satisfies(offer -> assertThat(offer.leg().mode()).isEqualTo(RiderTime.Mode.WALK));
    }

    @Test
    void meetsAtTheDropWhenGoingHome() {
        Ride home = ride(CAMPUS, Roads.at(0, 0));

        assertThat(search(CAMPUS, Roads.at(10_000, 3000), LEAVES, List.of(home))).singleElement().satisfies(offer -> {
            assertThat(offer.riderEndIsPickup()).isFalse();
            assertThat(offer.reachTime()).isAfter(offer.meetTime());
        });
    }

    @Test
    void ignoresARideGoingTheOtherWay() {
        assertThat(searchFrom(3000, ride(CAMPUS, Roads.at(0, 0)))).isEmpty();
    }

    @Test
    void asksTheRouterAtMostFifteenTimes() {
        detourSeconds = 360;
        List<Ride> rides = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            rides.add(toCampus());
        }
        searchFrom(3000, rides.toArray(Ride[]::new));
        verify(routeProvider, times(15)).computeRoute(any(), any(), any());
    }

    // 4.5 km off the road with a walk limit of 0 is a 24 minute auto, so this uses the time window.
    @Test
    void widensWhenThereAreFewMatches() {
        Ride late = toCampus();
        late.setDepartureTime(LEAVES.plusHours(2));

        assertThat(searchFrom(3000, late)).singleElement()
                .satisfies(offer -> assertThat(offer.further()).isTrue());
    }

    @Test
    void doesNotWidenWhenThereAreFiveMatches() {
        List<Ride> rides = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rides.add(toCampus());
        }
        Ride late = toCampus();
        late.setDepartureTime(LEAVES.plusHours(2));
        rides.add(late);

        assertThat(searchFrom(3000, rides.toArray(Ride[]::new))).hasSize(5)
                .noneMatch(MeetingPointFinder.MeetingOffer::further);
    }

    @Test
    void neverWidensTheDetourLimit() {
        detourSeconds = 360;
        Ride late = toCampus();
        late.setDepartureTime(LEAVES.plusHours(2));

        assertThat(searchFrom(3000, late)).isEmpty();
    }
}
