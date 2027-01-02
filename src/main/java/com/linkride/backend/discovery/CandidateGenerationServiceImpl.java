package com.linkride.backend.discovery;

import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.route.RouteGenerationState;
import com.linkride.backend.safety.ReportRepository;
import com.linkride.backend.safety.Visibility;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Phase 2B.3: coarse, inexpensive metadata filtering only — seat capacity, successful routing,
 * an active status, a departure-time window, and excluding the passenger's own rides, all pushed
 * into a single indexed-column query on {@link RideRepository}. Deliberately does not decode
 * polylines, compute shared corridors, estimate pickup/drop points, or score rides — those are
 * Phase 2B.4 onward.
 *
 * <p>Coarse geographic (bounding-box) filtering from design doc §2.4 is not yet included here:
 * it needs decoded route geometry, which doesn't exist until Phase 2B.4. {@code passengerRoute}
 * is already threaded through {@link PassengerSearchContext} so that filter can be added here
 * without another signature change.</p>
 *
 * <p><b>Keep {@link RideRepository}'s query narrowly scoped to cheap, indexed-column SQL
 * predicates.</b> Business rules that aren't plain metadata — a driver having blocked this
 * passenger, this passenger already being accepted on the ride, the ride having filled up since
 * it was last read — don't belong in JPQL and shouldn't be bolted onto that query as they show
 * up. If/when those appear, they belong in a separate eligibility stage (e.g. a
 * {@code CandidateEligibilityService} or a small chain of post-fetch filters) sitting between
 * this repository call and the return below, not inside the SQL. Not needed yet — noted here so
 * it doesn't get discovered the hard way once the query is already overloaded.</p>
 */
@Service
@RequiredArgsConstructor
public class CandidateGenerationServiceImpl implements CandidateGenerationService {

    private final RideRepository rideRepository;
    private final UserRepository userRepository;
    private final ReportRepository reportRepository;
    private final MatchingProperties matchingProperties;

    /** Transactional because the passenger's college is loaded lazily to check access. */
    @Override
    @Transactional(readOnly = true)
    public List<Ride> generateCandidates(PassengerSearchContext context) {
        TripSearchRequest request = context.getRequest();
        OffsetDateTime desiredDeparture = request.getDesiredDepartureTime();
        // Wide enough for the further matches shown when there is little else.
        int windowMinutes = Math.max(
                Math.max(matchingProperties.getDepartureWindowMinutes(),
                        matchingProperties.getFurtherTimeToleranceMinutes()),
                request.getTimeToleranceMinutes() == null ? 0 : request.getTimeToleranceMinutes());

        User passenger = userRepository.findById(context.getPassengerId())
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));

        List<Ride> candidates = rideRepository.findCandidatesForSearch(
                request.getPassengerCount(),
                RouteGenerationState.READY,
                RideStatus.SCHEDULED,
                desiredDeparture.minusMinutes(windowMinutes),
                desiredDeparture.plusMinutes(windowMinutes),
                context.getPassengerId(),
                CollegeAccess.collegeIdOf(passenger));

        Set<UUID> hidden = reportRepository.hiddenFrom(context.getPassengerId());
        Set<UUID> hiddenRides = reportRepository.ridesWithSomeoneHiddenFrom(context.getPassengerId());
        return candidates.stream().filter(ride -> Visibility.canSee(hidden, hiddenRides, passenger, ride)).toList();
    }
}
