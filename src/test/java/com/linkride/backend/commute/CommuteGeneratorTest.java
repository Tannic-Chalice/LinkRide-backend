package com.linkride.backend.commute;

import com.linkride.backend.entity.User;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.ride.RepeatFrequency;
import com.linkride.backend.ride.RepeatSchedule;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideCreateRequest;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideResponse;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideWaypointRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommuteGeneratorTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-01-05T10:00:00+05:30");
    private static final LocalDate TOMORROW = LocalDate.of(2027, 1, 6);

    @Mock
    private CommuteRepository commutes;
    @Mock
    private SchedulePauseRepository pauses;
    @Mock
    private RideRepository rides;
    @Mock
    private RideWaypointRepository waypoints;
    @Mock
    private RideService rideService;
    @Mock
    private TransactionTemplate transaction;

    private CommuteGenerator generator;
    private Ride first;
    private User driver;

    @BeforeEach
    void setUp() {
        generator = new CommuteGenerator(commutes, pauses, rides, waypoints, rideService, transaction, 1);
        lenient().when(transaction.execute(any())).thenAnswer(call ->
                call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));

        driver = new User();
        driver.setId(UUID.randomUUID());
        RepeatSchedule daily = new RepeatSchedule();
        daily.setFrequency(RepeatFrequency.DAILY);
        first = new Ride();
        first.setRideId(UUID.randomUUID());
        first.setDriver(driver);
        first.setPickup(GeoPoints.fromDto(point("Home", 77.4)));
        first.setDestination(GeoPoints.fromDto(point("Campus", 77.5)));
        first.setDepartureTime(OffsetDateTime.parse("2027-01-04T08:30:00+05:30"));
        first.setOfferedSeats(2);
        first.setRepeatSchedule(daily);

        lenient().when(commutes.findScheduleIds()).thenReturn(List.of(first.getRideId()));
        lenient().when(rides.findById(first.getRideId())).thenReturn(Optional.of(first));
        lenient().when(commutes.isRunning(any())).thenReturn(true);
        lenient().when(pauses.findBySeriesRideIdOrderByFromDate(first.getRideId())).thenReturn(List.of());
        lenient().when(commutes.claim(first.getRideId(), TOMORROW)).thenReturn(1);
        lenient().when(rideService.createRide(any(), any()))
                .thenReturn(RideResponse.builder().rideId(UUID.randomUUID()).build());
    }

    private static GeoPointDto point(String name, double longitude) {
        GeoPointDto point = new GeoPointDto();
        point.setName(name);
        point.setAddress(name);
        point.setLatitude(12.9);
        point.setLongitude(longitude);
        return point;
    }

    @Test
    void postsTheRideTheWayTheDriverWould() {
        assertThat(generator.generate(NOW)).isEqualTo(1);

        ArgumentCaptor<RideCreateRequest> request = ArgumentCaptor.forClass(RideCreateRequest.class);
        verify(rideService).createRide(org.mockito.ArgumentMatchers.eq(driver.getId()), request.capture());
        assertThat(request.getValue().getDepartureTime())
                .isEqualTo(OffsetDateTime.parse("2027-01-06T08:30:00+05:30"));
        assertThat(request.getValue().getOfferedSeats()).isEqualTo(2);
        assertThat(request.getValue().getPickup().getName()).isEqualTo("Home");
        assertThat(request.getValue().getRepeatSchedule()).isNull();
        verify(commutes).recordRide(org.mockito.ArgumentMatchers.eq(first.getRideId()),
                org.mockito.ArgumentMatchers.eq(TOMORROW), any());
    }

    @Test
    void repeatsKeepTheDriversDetourLimit() {
        first.setMaxDetourMinutes(0);

        generator.generate(NOW);

        ArgumentCaptor<RideCreateRequest> request = ArgumentCaptor.forClass(RideCreateRequest.class);
        verify(rideService).createRide(any(), request.capture());
        assertThat(request.getValue().getMaxDetourMinutes()).isZero();
    }

    @Test
    void repeatsOfASameGenderRideStaySameGender() {
        first.setSameGenderOnly(true);

        generator.generate(NOW);

        ArgumentCaptor<RideCreateRequest> request = ArgumentCaptor.forClass(RideCreateRequest.class);
        verify(rideService).createRide(any(), request.capture());
        assertThat(request.getValue().getSameGenderOnly()).isTrue();
    }

    @Test
    void aScheduleThatCannotBeReadDoesNotStopTheOthers() {
        UUID broken = UUID.randomUUID();
        when(commutes.findScheduleIds()).thenReturn(List.of(broken, first.getRideId()));
        when(rides.findById(broken)).thenThrow(new IllegalStateException("bad schedule"));

        assertThat(generator.generate(NOW)).isEqualTo(1);
    }

    @Test
    void aDateAlreadyDealtWithIsLeftAlone() {
        when(commutes.claim(first.getRideId(), TOMORROW)).thenReturn(0);

        assertThat(generator.generate(NOW)).isZero();
        verify(rideService, never()).createRide(any(), any());
    }

    @Test
    void aPausedDayIsNotClaimed_soLiftingThePauseBringsItBack() {
        SchedulePause pause = new SchedulePause();
        pause.setFromDate(TOMORROW);
        pause.setToDate(TOMORROW);
        when(pauses.findBySeriesRideIdOrderByFromDate(first.getRideId())).thenReturn(List.of(pause));

        assertThat(generator.generate(NOW)).isZero();
        verify(commutes, never()).claim(any(), any());
    }

    @Test
    void aDeletedDriverGetsNoRides() {
        driver.setDeletedAt(NOW);

        assertThat(generator.generate(NOW)).isZero();
        verify(rideService, never()).createRide(any(), any());
    }

    @Test
    void aSlotTheDriverAlreadyPostedByHandIsNotDoubled() {
        when(commutes.hasRideAt(driver.getId(), OffsetDateTime.parse("2027-01-06T08:30:00+05:30"))).thenReturn(true);

        assertThat(generator.generate(NOW)).isZero();
        verify(rideService, never()).createRide(any(), any());
    }

    @Test
    void oneRefusedScheduleDoesNotStopTheOthers() {
        Ride second = new Ride();
        second.setRideId(UUID.randomUUID());
        second.setDriver(driver);
        second.setPickup(first.getPickup());
        second.setDestination(first.getDestination());
        second.setDepartureTime(first.getDepartureTime().plusHours(1));
        second.setOfferedSeats(1);
        second.setRepeatSchedule(first.getRepeatSchedule());
        when(commutes.findScheduleIds()).thenReturn(List.of(first.getRideId(), second.getRideId()));
        when(rides.findById(second.getRideId())).thenReturn(Optional.of(second));
        when(commutes.claim(second.getRideId(), TOMORROW)).thenReturn(1);
        when(rideService.createRide(any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "No verified vehicle"))
                .thenReturn(RideResponse.builder().rideId(UUID.randomUUID()).build());

        assertThat(generator.generate(NOW)).isEqualTo(1);
    }
}
