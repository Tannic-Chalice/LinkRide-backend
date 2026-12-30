package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.tracking.LiveRideState;
import com.linkride.backend.tracking.LiveRideStateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TripLinkServiceTest {

    @Mock private TripLinkRepository tripLinks;
    @Mock private RideRepository rideRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private LiveRideStateStore liveRideStateStore;
    @InjectMocks private TripLinkService service;

    private final User driver = user("Dana");
    private final User rider = user("Ravi");
    private final Ride ride = new Ride();
    private final Booking booking = new Booking();

    private static User user(String name) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(name);
        return user;
    }

    @BeforeEach
    void setUp() {
        Vehicle car = new Vehicle();
        car.setNumberPlate("KA01AB1234");
        ride.setRideId(UUID.randomUUID());
        ride.setDriver(driver);
        ride.setVehicle(car);
        ride.setStatus(RideStatus.SCHEDULED);
        booking.setPassenger(rider);
        booking.setRide(ride);
        lenient().when(rideRepository.findById(ride.getRideId())).thenReturn(Optional.of(ride));
        lenient().when(bookingRepository.findBoardingCandidatesForRide(ride.getRideId())).thenReturn(List.of(booking));
        lenient().when(tripLinks.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private TripLink link(User by) {
        TripLink link = new TripLink();
        link.setToken("tok");
        link.setRideId(ride.getRideId());
        link.setCreatedBy(by.getId());
        lenient().when(tripLinks.findById("tok")).thenReturn(Optional.of(link));
        return link;
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    @Test
    void create_byTheDriverOrARider_givesALongRandomToken() {
        String first = service.create(driver.getId(), ride.getRideId());
        String second = service.create(rider.getId(), ride.getRideId());

        assertThat(first).hasSize(43).matches("[A-Za-z0-9_-]+").isNotEqualTo(second);
    }

    @Test
    void create_again_givesTheSameLink() {
        TripLink existing = link(rider);
        lenient().when(tripLinks.findByRideIdAndCreatedBy(ride.getRideId(), rider.getId()))
                .thenReturn(Optional.of(existing));

        assertThat(service.create(rider.getId(), ride.getRideId())).isEqualTo("tok");
        verify(tripLinks, never()).save(any());
    }

    @Test
    void create_bySomeoneNotOnTheRide_is404() {
        assertStatus(() -> service.create(UUID.randomUUID(), ride.getRideId()), HttpStatus.NOT_FOUND);
    }

    @Test
    void create_forARideThatIsOver_is409() {
        ride.setStatus(RideStatus.COMPLETED);
        assertStatus(() -> service.create(driver.getId(), ride.getRideId()), HttpStatus.CONFLICT);
    }

    @Test
    void view_showsStatusDriverPlateAndLatestLocation() {
        link(rider);
        ride.setStatus(RideStatus.IN_PROGRESS);
        Instant at = Instant.now();
        lenient().when(liveRideStateStore.get(ride.getRideId())).thenReturn(Optional.of(
                new LiveRideState(ride.getRideId(), 12.9, 77.5, at, new HashMap<>())));

        SharedTrip trip = service.view("tok");

        assertThat(trip).isEqualTo(new SharedTrip(RideStatus.IN_PROGRESS, "Dana", "KA01AB1234",
                new SharedTrip.Location(12.9, 77.5, at)));
    }

    @Test
    void view_beforeAnyLocation_hasNone() {
        link(driver);
        assertThat(service.view("tok").location()).isNull();
    }

    @Test
    void view_stopsWhenTheRideEndsOrIsCancelled() {
        link(rider);
        ride.setStatus(RideStatus.COMPLETED);
        assertStatus(() -> service.view("tok"), HttpStatus.NOT_FOUND);
        ride.setStatus(RideStatus.CANCELLED);
        assertStatus(() -> service.view("tok"), HttpStatus.NOT_FOUND);
    }

    @Test
    void view_stopsWhenItsCreatorIsNoLongerOnTheRide() {
        link(rider);
        lenient().when(bookingRepository.findBoardingCandidatesForRide(ride.getRideId())).thenReturn(List.of());
        assertStatus(() -> service.view("tok"), HttpStatus.NOT_FOUND);
    }

    @Test
    void view_unknownToken_is404() {
        assertStatus(() -> service.view("nope"), HttpStatus.NOT_FOUND);
    }
}
