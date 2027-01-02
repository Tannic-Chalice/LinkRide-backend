package com.linkride.backend.discovery;

import com.linkride.backend.discovery.meeting.MeetingPointFinder;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.route.RouteGenerationState;
import com.linkride.backend.route.geometry.NearestPointOnRoute;
import com.linkride.backend.route.geometry.RoutePoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripSearchServiceImplTest {

    @Mock
    private TripSearchRequestValidator validator;
    @Mock
    private PassengerRouteService passengerRouteService;
    @Mock
    private CandidateGenerationService candidateGenerationService;
    @Mock
    private MeetingPointFinder meetingPointFinder;

    private TripSearchServiceImpl tripSearchService;

    @BeforeEach
    void setUp() {
        tripSearchService = new TripSearchServiceImpl(
                validator, passengerRouteService, candidateGenerationService, meetingPointFinder,
                new MatchingProperties());

        lenient().when(passengerRouteService.computeRoute(any()))
                .thenReturn(PassengerRoute.builder().routeGenerationState(RouteGenerationState.PENDING).build());
        lenient().when(candidateGenerationService.generateCandidates(any())).thenReturn(List.of());
        lenient().when(meetingPointFinder.find(any(), any())).thenReturn(List.of());
    }

    private TripSearchRequest request() {
        TripSearchRequest request = new TripSearchRequest();
        request.setDesiredDepartureTime(OffsetDateTime.now().plusHours(2));
        request.setPassengerCount(1);
        com.linkride.backend.location.GeoPointDto here = new com.linkride.backend.location.GeoPointDto();
        here.setLatitude(12.9716);
        here.setLongitude(77.5946);
        request.setOrigin(here);
        request.setDestination(here);
        return request;
    }

    @Test
    void search_delegatesValidationBeforeComputingRouteOrGeneratingCandidates() {
        tripSearchService.search(UUID.randomUUID(), request());

        verify(validator).validate(any());
    }

    @Test
    void search_invalidRequest_propagatesValidatorExceptionWithoutComputingRouteOrCandidates() {
        TripSearchRequest request = request();
        doThrow(new IllegalArgumentException("Origin and destination must not be the same location"))
                .when(validator).validate(request);

        assertThatThrownBy(() -> tripSearchService.search(UUID.randomUUID(), request))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(passengerRouteService);
        verifyNoInteractions(candidateGenerationService);
        verifyNoInteractions(meetingPointFinder);
    }

    @Test
    void search_assemblesContextWithPassengerIdRequestAndRouteForCandidateGeneration() {
        PassengerRoute passengerRoute = PassengerRoute.builder()
                .polyline("encodedPolyline")
                .distanceMeters(5000)
                .durationSeconds(600)
                .routeGenerationState(RouteGenerationState.READY)
                .build();
        when(passengerRouteService.computeRoute(any())).thenReturn(passengerRoute);
        TripSearchRequest request = request();
        UUID passengerId = UUID.randomUUID();

        TripSearchResponse response = tripSearchService.search(passengerId, request);

        assertThat(response.getPassengerRoute().getRouteGenerationState()).isEqualTo(RouteGenerationState.READY);
        assertThat(response.getPassengerRoute().getPolyline()).isEqualTo("encodedPolyline");
        assertThat(response.getPassengerRoute().getDistanceMeters()).isEqualTo(5000);
        assertThat(response.getPassengerRoute().getDurationSeconds()).isEqualTo(600);

        ArgumentCaptor<PassengerSearchContext> contextCaptor = ArgumentCaptor.forClass(PassengerSearchContext.class);
        verify(candidateGenerationService).generateCandidates(contextCaptor.capture());
        PassengerSearchContext context = contextCaptor.getValue();
        assertThat(context.getPassengerId()).isEqualTo(passengerId);
        assertThat(context.getRequest()).isEqualTo(request);
        assertThat(context.getPassengerRoute()).isEqualTo(passengerRoute);
    }

    @Test
    void search_passesTheCandidatesToTheMeetingPointFinder() {
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        when(candidateGenerationService.generateCandidates(any())).thenReturn(List.of(ride));

        tripSearchService.search(UUID.randomUUID(), request());

        verify(meetingPointFinder).find(any(), org.mockito.ArgumentMatchers.eq(List.of(ride)));
    }
}
