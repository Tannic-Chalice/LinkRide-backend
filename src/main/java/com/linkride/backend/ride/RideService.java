package com.linkride.backend.ride;

import com.linkride.backend.exception.BusinessRuleViolationException;
import java.time.OffsetDateTime;
import java.util.Comparator;
import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.CampusRule;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.route.RouteGenerationState;
import com.linkride.backend.route.RouteProvider;
import com.linkride.backend.route.RouteResult;
import com.linkride.backend.route.geometry.RouteGeometryBuilder;
import com.linkride.backend.tracking.LiveRideStateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RideService {

    private final RideRepository rideRepository;
    private final RideWaypointRepository rideWaypointRepository;
    private final UserRepository userRepository;
    private final VehicleRepository vehicleRepository;
    private final RouteProvider routeProvider;
    private final RouteGeometryBuilder routeGeometryBuilder;
    private final BookingRepository bookingRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final LiveRideStateStore liveRideStateStore;
    private final CampusRule campusRule;

    /**
     * Creates a ride for the authenticated driver.
     *
     * <p>Business rules enforced:</p>
     * <ul>
     *   <li>Driver, vehicle, total/available seats are resolved server-side — never
     *       trusted from the request.</li>
     *   <li>Eligible to drive only if the driver owns an active, admin-verified vehicle.</li>
     *   <li>{@code offeredSeats} must not exceed the resolved vehicle's capacity.</li>
     *   <li>Pickup and destination must differ.</li>
     * </ul>
     */
    @Transactional
    public RideResponse createRide(UUID driverId, RideCreateRequest request) {
        User driver = userRepository.findById(driverId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Authenticated user not found in the system"));
        CollegeAccess.collegeIdOf(driver);

        Vehicle vehicle = vehicleRepository.findFirstByOwnerIdAndIsActiveTrueAndIsVerifiedTrueOrderByCreatedAtDesc(driverId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "No active, verified vehicle found. Register and verify a vehicle before creating rides."));

        if (request.getOfferedSeats() > vehicle.getNoOfSeats()) {
            throw new IllegalArgumentException(
                    "Offered seats (" + request.getOfferedSeats()
                            + ") exceeds vehicle capacity (" + vehicle.getNoOfSeats() + ")");
        }

        if (isSameLocation(request.getPickup(), request.getDestination())) {
            throw new IllegalArgumentException("Pickup and destination must not be the same location");
        }

        if (campusRule.directionOf(driver.getCollege(), request.getPickup(), request.getDestination()).isEmpty()) {
            throw new BusinessRuleViolationException("RIDE_OFF_CAMPUS", "Rides must start or end at campus");
        }

        if (!driver.getCollege().licenceCovers(request.getDepartureTime())) {
            throw new IllegalArgumentException("This ride leaves after your college's LinkRide licence ends");
        }

        boolean sameGenderOnly = Boolean.TRUE.equals(request.getSameGenderOnly());
        if (sameGenderOnly && driver.getGender() == null) {
            throw new IllegalArgumentException("Add your gender before offering a same-gender ride");
        }

        int maxDetour = request.getMaxDetourMinutes() == null ? 10 : request.getMaxDetourMinutes();
        if (maxDetour != 0 && maxDetour != 5 && maxDetour != 10) {
            throw new IllegalArgumentException("The detour limit must be 0, 5 or 10 minutes");
        }

        List<GeoPointDto> waypointDtos = request.getWaypoints() != null ? request.getWaypoints() : List.of();
        RouteResult route = routeProvider.computeRoute(request.getPickup(), waypointDtos, request.getDestination());

        Ride ride = new Ride();
        ride.setDriver(driver);
        ride.setVehicle(vehicle);
        ride.setPickup(GeoPoints.fromDto(request.getPickup()));
        ride.setDestination(GeoPoints.fromDto(request.getDestination()));
        ride.setDepartureTime(request.getDepartureTime());
        ride.setOfferedSeats(request.getOfferedSeats());
        ride.setTotalSeats(vehicle.getNoOfSeats());
        ride.setAvailableSeats(request.getOfferedSeats());
        ride.setRepeatSchedule(request.getRepeatSchedule());
        ride.setSameGenderOnly(sameGenderOnly);
        ride.setMaxDetourMinutes(maxDetour);

        if (request.getPreferences() != null) {
            ride.setQuietRide(request.getPreferences().getQuietRide());
            ride.setAcPreference(request.getPreferences().getAc());
            ride.setTrunkSpace(request.getPreferences().getTrunkSpace());
        }

        ride.setRoutePolyline(route.getPolyline());
        ride.setEstimatedDistanceMeters(route.getDistanceMeters());
        ride.setEstimatedDurationSeconds(route.getDurationSeconds());
        ride.setBaseDurationSeconds(route.getDurationSeconds());
        ride.setRouteGenerationState(route.getState());

        if (route.getState() == RouteGenerationState.READY) {
            ride.setRouteGeometry(routeGeometryBuilder.build(
                    route.getPolyline(), route.getDistanceMeters(), route.getDurationSeconds()));
        }

        Ride savedRide = rideRepository.save(ride);

        List<RideWaypoint> savedWaypoints = new ArrayList<>();
        int sequence = 1;
        for (GeoPointDto waypointDto : waypointDtos) {
            RideWaypoint waypoint = new RideWaypoint();
            waypoint.setRide(savedRide);
            waypoint.setSequence(sequence++);
            waypoint.setLocation(GeoPoints.fromDto(waypointDto));
            savedWaypoints.add(waypoint);
        }
        if (!savedWaypoints.isEmpty()) {
            savedWaypoints = rideWaypointRepository.saveAll(savedWaypoints);
        }

        return RideResponse.from(savedRide, savedWaypoints);
    }

    private boolean isSameLocation(GeoPointDto a, GeoPointDto b) {
        return a.getLatitude().equals(b.getLatitude()) && a.getLongitude().equals(b.getLongitude());
    }

    /**
     * Cancels a SCHEDULED ride. Cascades: every {@code PENDING}/{@code ACCEPTED}/{@code
     * CHECKED_IN} booking on it is cancelled too (driver-initiated) — seats aren't released, the
     * ride is dead so its {@code available_seats} no longer matters. Reaching {@code CHECKED_IN}
     * doesn't happen until after the driver has already opened the boarding screen, but the ride
     * itself is still {@code SCHEDULED} the whole time boarding is in progress (Phase 4), so a
     * driver cancelling mid-boarding is a real, reachable case, not just a defensive check.
     */
    @Transactional
    public RideResponse cancelRide(UUID driverId, UUID rideId) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));

        if (!ride.getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }

        if (bookingRepository.findByRide_RideId(rideId).stream()
                .anyMatch(b -> b.getStatus() == BookingStatus.CHECKED_IN)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Riders are already in the car. Start the ride and complete it");
        }

        return cancel(ride, "was cancelled by the driver.");
    }

    /** For LinkRide itself cancelling a ride: driver and riders are told why. Leaves a boarded ride alone. */
    @Transactional
    public void cancelForSystem(UUID rideId, String because) {
        Ride ride = rideRepository.findById(rideId).orElseThrow();
        if (bookingRepository.findByRide_RideId(rideId).stream()
                .anyMatch(b -> b.getStatus() == BookingStatus.CHECKED_IN)) {
            return;
        }
        cancel(ride, "was cancelled because " + because + ".");
        eventPublisher.publishEvent(new NotificationEvent(
                ride.getDriver().getId(), NotificationCategory.RIDE, "RIDE_CANCELLED",
                "Ride cancelled",
                "Your ride to " + ride.getDestination().getName() + " was cancelled because " + because + ".",
                "RIDE", rideId));
    }

    private RideResponse cancel(Ride ride, String how) {
        UUID rideId = ride.getRideId();
        if (rideRepository.cancelIfScheduled(rideId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ride cannot be cancelled from its current state");
        }

        // Snapshot before the bulk cascade below -- a bulk @Modifying update doesn't return the
        // rows it touched, so the passengers to notify must be read first (Phase 6 — see
        // backend/docs/phase-6-notifications.md §7).
        List<Booking> affectedBookings = bookingRepository.findByRide_RideId(rideId).stream()
                .filter(b -> b.getStatus() == BookingStatus.PENDING
                        || b.getStatus() == BookingStatus.ACCEPTED
                        || b.getStatus() == BookingStatus.CHECKED_IN)
                .toList();

        ride.setStatus(RideStatus.CANCELLED);
        bookingRepository.cancelAllActiveBookingsForRide(rideId);

        for (Booking booking : affectedBookings) {
            eventPublisher.publishEvent(new NotificationEvent(
                    booking.getPassenger().getId(), NotificationCategory.RIDE, "RIDE_CANCELLED",
                    "Ride cancelled",
                    "Your ride to " + ride.getDestination().getName() + " " + how,
                    "BOOKING", booking.getBookingId()));
        }

        // A no-op if this ride was never tracked (Phase 7 §14 — live tracking only starts once
        // the ride is IN_PROGRESS, and a SCHEDULED ride can be cancelled before it ever gets there).
        liveRideStateStore.remove(rideId);

        return RideResponse.from(ride, rideWaypointRepository.findByRide_RideIdOrderBySequenceAsc(rideId));
    }

    /** The driver's rides still to come or under way, soonest first. */
    @Transactional(readOnly = true)
    public List<RideResponse> upcomingRides(UUID driverId) {
        return rideRepository.findByDriver_IdIn(List.of(driverId)).stream()
                .filter(ride -> ride.getStatus() == RideStatus.SCHEDULED || ride.getStatus() == RideStatus.IN_PROGRESS)
                .sorted(Comparator.comparing(Ride::getDepartureTime))
                .map(ride -> RideResponse.from(ride,
                        rideWaypointRepository.findByRide_RideIdOrderBySequenceAsc(ride.getRideId())))
                .toList();
    }

    /**
     * Starts a SCHEDULED ride. Any request still {@code PENDING} becomes {@code EXPIRED}.
     * {@code ACCEPTED} bookings are left alone so those riders can be tracked to their pickup
     * and check in along the way. Never triggered by {@code departureTime} passing.
     */
    @Transactional
    public RideResponse startRide(UUID driverId, UUID rideId) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));

        if (!ride.getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }

        if (ride.getDepartureTime() != null
                && ride.getDepartureTime().isAfter(OffsetDateTime.now().plusHours(2))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A ride can be started from two hours before its departure time");
        }

        if (rideRepository.startIfScheduled(rideId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ride cannot be started from its current state");
        }

        ride.setStatus(RideStatus.IN_PROGRESS);
        bookingRepository.expireAllPendingBookingsForRide(rideId);

        // Riders still ACCEPTED stay on the ride: they're picked up along the route, and only
        // become NO_SHOW when the driver says so or the ride completes.
        List<Booking> riders = bookingRepository.findBoardingCandidatesForRide(rideId);
        for (Booking booking : riders) {
            eventPublisher.publishEvent(new NotificationEvent(
                    booking.getPassenger().getId(), NotificationCategory.RIDE, "RIDE_STARTED",
                    "Ride started",
                    "Your ride to " + ride.getDestination().getName() + " has started.",
                    "BOOKING", booking.getBookingId()));
        }

        return RideResponse.from(ride, rideWaypointRepository.findByRide_RideIdOrderBySequenceAsc(rideId));
    }

    /**
     * Completes an IN_PROGRESS ride. Cascades: every {@code CHECKED_IN} booking completes with it
     * (Phase 4.6 — previously {@code ACCEPTED}, back when boarding didn't exist as its own state;
     * by the time a ride reaches completion, {@code startRide}'s own cascade has already resolved
     * every {@code ACCEPTED} booking to either {@code CHECKED_IN} or {@code NO_SHOW}).
     */
    @Transactional
    public RideResponse completeRide(UUID driverId, UUID rideId) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));

        if (!ride.getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }

        if (rideRepository.completeIfInProgress(rideId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ride cannot be completed from its current state");
        }

        // Snapshot before the bulk complete below -- these are exactly the rows it's about to
        // change, and a bulk @Modifying update doesn't return them.
        List<Booking> checkedInBookings = bookingRepository.findByRide_RideIdAndStatus(rideId, BookingStatus.CHECKED_IN);

        ride.setStatus(RideStatus.COMPLETED);
        ride.setEndedAt(OffsetDateTime.now());
        // Order matters: see BookingRepository.markNoShowAllAcceptedBookingsForRide.
        bookingRepository.markNoShowAllAcceptedBookingsForRide(rideId);
        bookingRepository.completeAllCheckedInBookingsForRide(rideId);

        for (Booking booking : checkedInBookings) {
            eventPublisher.publishEvent(new NotificationEvent(
                    booking.getPassenger().getId(), NotificationCategory.RIDE, "RIDE_COMPLETED",
                    "Ride completed",
                    "Your ride to " + ride.getDestination().getName() + " has been completed.",
                    "BOOKING", booking.getBookingId()));
        }

        // Live tracking is over now that the ride has reached a terminal state (Phase 7 §14).
        liveRideStateStore.remove(rideId);

        return RideResponse.from(ride, rideWaypointRepository.findByRide_RideIdOrderBySequenceAsc(rideId));
    }
}
