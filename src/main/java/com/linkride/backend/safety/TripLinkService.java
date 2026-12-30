package com.linkride.backend.safety;

import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.tracking.LiveRideStateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

/** Links a rider or driver can send so someone without the app can follow the trip. */
@Service
@RequiredArgsConstructor
public class TripLinkService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final TripLinkRepository tripLinks;
    private final RideRepository rideRepository;
    private final BookingRepository bookingRepository;
    private final LiveRideStateStore liveRideStateStore;

    /** The caller's link for this ride, made on first use. */
    @Transactional
    public String create(UUID userId, UUID rideId) {
        Ride ride = rideRepository.findById(rideId)
                .filter(found -> isOnRide(userId, found))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));
        if (isOver(ride)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This ride has ended or been cancelled");
        }
        return tripLinks.findByRideIdAndCreatedBy(rideId, userId)
                .map(TripLink::getToken)
                .orElseGet(() -> {
                    TripLink link = new TripLink();
                    link.setToken(newToken());
                    link.setRideId(rideId);
                    link.setCreatedBy(userId);
                    return tripLinks.save(link).getToken();
                });
    }

    /**
     * What a link shows. A link that is unknown, whose ride is well over or cancelled, or whose maker has
     * left the ride all answer the same way.
     */
    @Transactional(readOnly = true)
    public SharedTrip view(String token) {
        TripLink link = tripLinks.findById(token).orElseThrow(TripLinkService::deadLink);
        Ride ride = rideRepository.findById(link.getRideId())
                .filter(found -> (!isOver(found) || found.justCompleted()) && isOnRide(link.getCreatedBy(), found))
                .orElseThrow(TripLinkService::deadLink);
        SharedTrip.Location location = liveRideStateStore.get(ride.getRideId())
                .map(state -> new SharedTrip.Location(
                        state.getLastLatitude(), state.getLastLongitude(), state.getLastUpdatedAt()))
                .orElse(null);
        return new SharedTrip(ride.getStatus(), ride.getDriver().getFullName(),
                ride.getVehicle().getNumberPlate(), location);
    }

    private boolean isOnRide(UUID userId, Ride ride) {
        return ride.getDriver().getId().equals(userId)
                || (ride.getStatus() == RideStatus.COMPLETED
                ? bookingRepository.findByRide_RideIdAndStatus(ride.getRideId(), BookingStatus.COMPLETED)
                : bookingRepository.findBoardingCandidatesForRide(ride.getRideId())).stream()
                .anyMatch(booking -> booking.getPassenger().getId().equals(userId));
    }

    private static boolean isOver(Ride ride) {
        return ride.getStatus() == RideStatus.COMPLETED || ride.getStatus() == RideStatus.CANCELLED;
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ResponseStatusException deadLink() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This link is not active");
    }
}
