package com.linkride.backend.discovery;

import com.linkride.backend.discovery.meeting.MeetingPointFinder;
import com.linkride.backend.ride.Ride;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Validates the request, finds the rides that leave near the wanted time, and asks for each where the rider
 * could meet it. Matches come soonest arrival first, with any outside the usual limits after them.
 */
@Service
@RequiredArgsConstructor
public class TripSearchServiceImpl implements TripSearchService {

    private final TripSearchRequestValidator validator;
    private final PassengerRouteService passengerRouteService;
    private final CandidateGenerationService candidateGenerationService;
    private final MeetingPointFinder meetingPointFinder;
    private final MatchingProperties matchingProperties;

    @Override
    public TripSearchResponse search(UUID passengerId, TripSearchRequest request) {
        validator.validate(request);

        PassengerRoute passengerRoute = passengerRouteService.computeRoute(request);

        PassengerSearchContext context = PassengerSearchContext.builder()
                .passengerId(passengerId)
                .request(request)
                .passengerRoute(passengerRoute)
                .build();

        List<Ride> candidates = candidateGenerationService.generateCandidates(context);
        List<RideMatchDto> matches = meetingPointFinder.find(context, candidates).stream()
                .limit(matchingProperties.getMaxRankedMatches())
                .map(offer -> RideMatchDto.from(offer, request, matchingProperties))
                .toList();

        return TripSearchResponse.builder()
                .passengerRoute(PassengerRouteDto.from(passengerRoute))
                .matches(matches)
                .build();
    }
}
