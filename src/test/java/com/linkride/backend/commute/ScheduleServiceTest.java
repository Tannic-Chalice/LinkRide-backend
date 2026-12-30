package com.linkride.backend.commute;

import com.linkride.backend.entity.User;
import com.linkride.backend.ride.RepeatFrequency;
import com.linkride.backend.ride.RepeatSchedule;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    @Mock
    private CommuteRepository commutes;
    @Mock
    private SchedulePauseRepository pauses;
    @Mock
    private RideRepository rides;
    @Mock
    private RideService rideService;
    @InjectMocks
    private ScheduleService service;

    private final UUID driverId = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(CommuteCalendar.INDIA);
    private Ride first;

    @BeforeEach
    void setUp() {
        User driver = new User();
        driver.setId(driverId);
        RepeatSchedule daily = new RepeatSchedule();
        daily.setFrequency(RepeatFrequency.DAILY);
        first = new Ride();
        first.setRideId(UUID.randomUUID());
        first.setDriver(driver);
        first.setRepeatSchedule(daily);
        lenient().when(rides.findById(first.getRideId())).thenReturn(Optional.of(first));
        lenient().when(pauses.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private Ride upcoming(int daysFromNow) {
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setDepartureTime(today.plusDays(daysFromNow).atTime(23, 59)
                .atZone(CommuteCalendar.INDIA).toOffsetDateTime());
        when(rides.findById(ride.getRideId())).thenReturn(Optional.of(ride));
        return ride;
    }

    @Test
    void aPauseCancelsOnlyTheRidesAlreadyPostedForThoseDays() {
        Ride inside = upcoming(2);
        Ride after = upcoming(4);
        when(commutes.findUpcomingRideIds(first.getRideId()))
                .thenReturn(List.of(inside.getRideId(), after.getRideId()));

        service.pause(driverId, first.getRideId(), new PauseRequest(today.plusDays(1), today.plusDays(3)));

        verify(rideService).cancelRide(driverId, inside.getRideId());
        verify(rideService, never()).cancelRide(driverId, after.getRideId());
    }

    @Test
    void aPauseThatEndsBeforeItStartsOrIsAlreadyOverIsRefused() {
        assertThatThrownBy(() -> service.pause(driverId, first.getRideId(),
                new PauseRequest(today.plusDays(3), today.plusDays(1))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.pause(driverId, first.getRideId(),
                new PauseRequest(today.minusDays(3), today.minusDays(1))))
                .isInstanceOf(IllegalArgumentException.class);
        verify(pauses, never()).save(any());
    }

    @Test
    void anotherDriversScheduleDoesNotExist() {
        assertThatThrownBy(() -> service.stop(UUID.randomUUID(), first.getRideId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
        verify(commutes, never()).stop(any());
    }

    @Test
    void stoppingLeavesPostedRidesAlone() {
        service.stop(driverId, first.getRideId());

        verify(commutes).stop(first.getRideId());
        verify(rideService, never()).cancelRide(any(), any());
    }

    @Test
    void aStoppedScheduleCannotBeStoppedAgain() {
        first.setRepeatSchedule(null);

        assertThatThrownBy(() -> service.stop(driverId, first.getRideId()))
                .isInstanceOf(ResponseStatusException.class);
    }
}
