package com.linkride.backend.discovery;

import java.util.Set;
import com.linkride.backend.safety.ReportRepository;
import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.route.RouteGenerationState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CandidateGenerationServiceImplTest {

    @Mock
    private RideRepository rideRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ReportRepository reportRepository;

    private CandidateGenerationServiceImpl candidateGenerationService;

    @BeforeEach
    void setUp() {
        MatchingProperties matchingProperties = new MatchingProperties();
        matchingProperties.setDepartureWindowMinutes(90);
        candidateGenerationService = new CandidateGenerationServiceImpl(
                rideRepository, userRepository, reportRepository, matchingProperties);
    }

    private TripSearchRequest request(OffsetDateTime desiredDepartureTime, int passengerCount) {
        TripSearchRequest request = new TripSearchRequest();
        request.setDesiredDepartureTime(desiredDepartureTime);
        request.setPassengerCount(passengerCount);
        return request;
    }

    private UUID studentOfACollege(UUID passengerId) {
        College college = new College();
        college.setCollegeId(UUID.randomUUID());
        User passenger = new User();
        passenger.setCollege(college);
        when(userRepository.findById(passengerId)).thenReturn(Optional.of(passenger));
        return college.getCollegeId();
    }

    private PassengerSearchContext context(UUID passengerId, TripSearchRequest request) {
        return PassengerSearchContext.builder()
                .passengerId(passengerId)
                .request(request)
                .passengerRoute(PassengerRoute.builder().build())
                .build();
    }

    @Test
    void generateCandidates_queriesRepositoryWithCoarseFiltersAndDepartureWindow() {
        UUID passengerId = UUID.randomUUID();
        OffsetDateTime desiredDeparture = OffsetDateTime.now().plusHours(2);
        TripSearchRequest request = request(desiredDeparture, 2);
        UUID collegeId = studentOfACollege(passengerId);

        when(rideRepository.findCandidatesForSearch(anyInt(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());

        candidateGenerationService.generateCandidates(context(passengerId, request));

        ArgumentCaptor<OffsetDateTime> windowStartCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> windowEndCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);

        verify(rideRepository).findCandidatesForSearch(
                eq(2),
                eq(RouteGenerationState.READY),
                eq(RideStatus.SCHEDULED),
                windowStartCaptor.capture(),
                windowEndCaptor.capture(),
                eq(passengerId),
                eq(collegeId));

        assertThat(windowStartCaptor.getValue()).isEqualTo(desiredDeparture.minusMinutes(180));
        assertThat(windowEndCaptor.getValue()).isEqualTo(desiredDeparture.plusMinutes(180));
    }

    @Test
    void generateCandidates_returnsWhateverRepositoryReturns() {
        UUID passengerId = UUID.randomUUID();
        studentOfACollege(passengerId);
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setDriver(new User());
        ride.setDepartureTime(OffsetDateTime.now().plusHours(2));
        when(rideRepository.findCandidatesForSearch(anyInt(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(ride));

        List<Ride> result = candidateGenerationService.generateCandidates(
                context(passengerId, request(OffsetDateTime.now().plusHours(2), 1)));

        assertThat(result).containsExactly(ride);
    }

    @Test
    void generateCandidates_passengerWithoutCollege_is403() {
        UUID passengerId = UUID.randomUUID();
        when(userRepository.findById(passengerId)).thenReturn(Optional.of(new User()));

        assertThatThrownBy(() -> candidateGenerationService.generateCandidates(
                context(passengerId, request(OffsetDateTime.now().plusHours(2), 1))))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void generateCandidates_leavesOutReportedAndRestrictedDrivers() {
        UUID passengerId = UUID.randomUUID();
        studentOfACollege(passengerId);
        Ride reported = rideBy(UUID.randomUUID());
        Ride blocked = rideBy(UUID.randomUUID());
        blocked.getDriver().setBlocked(true);
        Ride suspendedThen = rideBy(UUID.randomUUID());
        suspendedThen.getDriver().setSuspendedUntil(OffsetDateTime.now().plusDays(1));
        Ride suspensionOverByThen = rideBy(UUID.randomUUID());
        suspensionOverByThen.getDriver().setSuspendedUntil(OffsetDateTime.now().plusMinutes(1));
        when(reportRepository.hiddenFrom(passengerId)).thenReturn(Set.of(reported.getDriver().getId()));
        when(rideRepository.findCandidatesForSearch(anyInt(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(reported, blocked, suspendedThen, suspensionOverByThen));

        assertThat(candidateGenerationService.generateCandidates(
                context(passengerId, request(OffsetDateTime.now().plusHours(2), 1))))
                .containsExactly(suspensionOverByThen);
    }

    private static Ride rideBy(UUID driverId) {
        User driver = new User();
        driver.setId(driverId);
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setDriver(driver);
        ride.setDepartureTime(OffsetDateTime.now().plusHours(2));
        return ride;
    }
}
