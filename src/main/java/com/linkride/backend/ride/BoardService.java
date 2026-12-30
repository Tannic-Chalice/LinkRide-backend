package com.linkride.backend.ride;

import com.linkride.backend.college.CampusRule;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.college.Direction;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.safety.ReportRepository;
import com.linkride.backend.safety.Visibility;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The college's upcoming rides to or from campus. */
@Service
@RequiredArgsConstructor
public class BoardService {

    private static final int MAX_RIDES = 50;

    private final RideRepository rideRepository;
    private final UserRepository userRepository;
    private final ReportRepository reportRepository;
    private final CampusRule campusRule;

    @Transactional(readOnly = true)
    public List<BoardRide> board(UUID userId, Direction direction) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));
        UUID collegeId = CollegeAccess.collegeIdOf(user);

        Set<UUID> hidden = reportRepository.hiddenFrom(userId);
        Set<UUID> hiddenRides = reportRepository.ridesWithSomeoneHiddenFrom(userId);

        // Direction depends on distance from campus, so it is applied here rather than in the query.
        return rideRepository.findUpcomingForCollege(collegeId, userId, OffsetDateTime.now()).stream()
                .filter(ride -> Visibility.canSee(hidden, hiddenRides, user, ride))
                .filter(ride -> campusRule.directionOf(user.getCollege(),
                                GeoPoints.toDto(ride.getPickup()), GeoPoints.toDto(ride.getDestination()))
                        .filter(direction::equals)
                        .isPresent())
                .limit(MAX_RIDES)
                .map(BoardRide::from)
                .toList();
    }
}
