package com.linkride.backend.booking;

import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.safety.ReportRepository;
import com.linkride.backend.safety.Visibility;
import com.linkride.backend.discovery.meeting.StopRouter;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RouteEtaCalculator;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.function.Function;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private static final String DUPLICATE_ACTIVE_BOOKING_MESSAGE =
            "You already have an active request for this ride";

    private final BookingRepository bookingRepository;
    private final RideRepository rideRepository;
    private final UserRepository userRepository;
    private final ReportRepository reportRepository;
    private final RatingRepository ratingRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final StopRouter stopRouter;

    /**
     * Creates a PENDING booking request. Business rules enforced:
     * <ul>
     *   <li>Passenger and ride must exist.</li>
     *   <li>A ride from another college is reported as not existing.</li>
     *   <li>A passenger may not request their own ride.</li>
     *   <li>The ride must be {@code SCHEDULED} — no requests once it's started/finished/cancelled.</li>
     *   <li>Enough seats must be available — a soft check; the actual reservation happens
     *       atomically at accept time (Phase 3.4), not here.</li>
     *   <li>At most one active ({@code PENDING}/{@code ACCEPTED}) request per (ride, passenger) —
     *       checked here for a clean error message, enforced authoritatively by
     *       {@code uq_bookings_active_ride_passenger} against the race this pre-check can't close.</li>
     * </ul>
     */
    @Override
    @Transactional
    public BookingResponse requestBooking(UUID passengerId, UUID rideId, BookingCreateRequest request) {
        User passenger = userRepository.findById(passengerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Authenticated user not found in the system"));

        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));

        UUID collegeId = CollegeAccess.collegeIdOf(passenger);
        College rideCollege = ride.getDriver().getCollege();
        if (rideCollege == null || !rideCollege.getCollegeId().equals(collegeId)
                || !Visibility.canSee(reportRepository.hiddenFrom(passengerId),
                        reportRepository.ridesWithSomeoneHiddenFrom(passengerId), passenger, ride)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found");
        }

        if (!rideCollege.licenceCovers(ride.getDepartureTime())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This ride is not open for booking");
        }

        if (ride.getDriver().getId().equals(passengerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot request to join your own ride");
        }

        if (ride.getStatus() != RideStatus.SCHEDULED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This ride is not open for booking");
        }

        int seatsRequested = request.getSeatsRequested() != null ? request.getSeatsRequested() : 1;

        // Only the person asking is checked, so they cannot bring others onto a same-gender ride.
        if (ride.isSameGenderOnly() && seatsRequested > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A same-gender ride takes one seat per person");
        }

        if (ride.getAvailableSeats() < seatsRequested) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough seats available on this ride");
        }

        if (bookingRepository.existsActiveBookingForRideAndPassenger(rideId, passengerId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, DUPLICATE_ACTIVE_BOOKING_MESSAGE);
        }

        Booking booking = new Booking();
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setSeatsRequested(seatsRequested);
        booking.setPickupLat(request.getPickup().getLatitude());
        booking.setPickupLng(request.getPickup().getLongitude());
        booking.setPickupLabel(request.getPickupLabel());
        booking.setDropLat(request.getDrop().getLatitude());
        booking.setDropLng(request.getDrop().getLongitude());
        booking.setDropLabel(request.getDropLabel());
        if (ride.getRouteGeometry() != null) {
            // Only to tell the driver what it costs. Accepting works it out again.
            routedWith(ride, booking).ifPresent(routed -> usedSeconds(ride)
                    .ifPresent(used -> booking.setAddedSeconds(added(used, routed))));
        }

        Booking saved;
        try {
            // saveAndFlush, not save: forces the INSERT (and the unique-index check) to run now,
            // inside this try block, instead of at transaction commit where it can no longer be
            // caught here — that's what closes the pre-check's TOCTOU gap.
            saved = bookingRepository.saveAndFlush(booking);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, DUPLICATE_ACTIVE_BOOKING_MESSAGE);
        }

        eventPublisher.publishEvent(new NotificationEvent(
                ride.getDriver().getId(), NotificationCategory.BOOKING, "BOOKING_REQUESTED",
                "New booking request",
                passenger.getFullName() + " requested to join your ride to " + ride.getDestination().getName() + ".",
                "BOOKING", saved.getBookingId()));

        return BookingResponse.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listBookingsForRide(UUID driverId, UUID rideId, BookingStatus statusFilter) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));

        if (!ride.getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }

        List<Booking> bookings = statusFilter != null
                ? bookingRepository.findByRide_RideIdAndStatus(rideId, statusFilter)
                : bookingRepository.findByRide_RideId(rideId);

        return bookings.stream().map(BookingResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listMyBookings(UUID passengerId, BookingStatus statusFilter) {
        List<Booking> bookings = statusFilter != null
                ? bookingRepository.findByPassenger_IdAndStatus(passengerId, statusFilter)
                : bookingRepository.findByPassenger_Id(passengerId);

        Map<UUID, Rating> mine = ratingRepository.findByRaterId(passengerId).stream()
                .collect(Collectors.toMap(Rating::getBookingId, Function.identity()));
        return bookings.stream().map(booking -> withRating(booking, mine.get(booking.getBookingId()))).toList();
    }

    private static BookingResponse withRating(Booking booking, Rating rating) {
        BookingResponse response = BookingResponse.from(booking);
        if (rating != null) {
            response.setMyRating(BookingResponse.GivenRating.from(rating));
        }
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> listReceivedBookings(UUID driverId) {
        return bookingRepository.findByRide_Driver_Id(driverId).stream().map(BookingResponse::from).toList();
    }

    @Override
    @Transactional
    public BookingResponse markPaid(UUID passengerId, UUID bookingId, PaidRequest request) {
        Booking booking = ridden(bookingId);
        if (!booking.getPassenger().getId().equals(passengerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the rider can say they paid");
        }
        // A repeat of the same claim changes nothing; one made after a dispute is a new claim.
        if (booking.getRiderPaidAt() == null || booking.getPaymentDisputedAt() != null) {
            booking.setRiderPaidAt(OffsetDateTime.now());
            booking.setPaymentDisputedAt(null);
            if (request != null && request.method() != null) {
                booking.setPaymentMethod(request.method());
                booking.setPaymentReference(request.reference());
            }
            recordAmount(booking);
            eventPublisher.publishEvent(new NotificationEvent(
                    booking.getRide().getDriver().getId(), NotificationCategory.RIDE, "PAYMENT_CLAIMED",
                    booking.getPassenger().getFullName() + " says they paid",
                    "Check that it arrived, then confirm it.",
                    "BOOKING", booking.getBookingId()));
        }
        return BookingResponse.from(booking);
    }

    @Override
    @Transactional
    public BookingResponse markPaymentReceived(UUID driverId, UUID bookingId) {
        Booking booking = ridden(bookingId);
        if (!booking.getRide().getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }
        if (booking.getPaymentReceivedAt() == null) {
            booking.setPaymentReceivedAt(OffsetDateTime.now());
            recordAmount(booking);
        }
        return BookingResponse.from(booking);
    }

    @Override
    @Transactional
    public BookingResponse markPaymentNotReceived(UUID driverId, UUID bookingId) {
        Booking booking = ridden(bookingId);
        if (!booking.getRide().getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }
        if (booking.getRiderPaidAt() == null || booking.getPaymentReceivedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is no payment to question");
        }
        if (booking.getPaymentDisputedAt() == null) {
            booking.setPaymentDisputedAt(OffsetDateTime.now());
            eventPublisher.publishEvent(new NotificationEvent(
                    booking.getPassenger().getId(), NotificationCategory.RIDE, "PAYMENT_NOT_RECEIVED",
                    booking.getRide().getDriver().getFullName() + " has not received your payment",
                    "Check with your driver and pay again if it did not go through.",
                    "BOOKING", booking.getBookingId()));
        }
        return BookingResponse.from(booking);
    }

    private static void recordAmount(Booking booking) {
        if (booking.getPaidAmount() == null) {
            booking.setPaidAmount(BookingResponse.fare(booking));
        }
    }

    @Override
    @Transactional
    public void rate(UUID raterId, UUID bookingId, RatingRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        UUID passengerId = booking.getPassenger().getId();
        UUID driverId = booking.getRide().getDriver().getId();
        if (!raterId.equals(passengerId) && !raterId.equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found");
        }
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You can rate once the ride is finished");
        }
        if (ratingRepository.existsByBookingIdAndRaterId(bookingId, raterId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already rated this ride");
        }
        Rating rating = new Rating();
        rating.setBookingId(bookingId);
        rating.setRaterId(raterId);
        rating.setRateeId(raterId.equals(passengerId) ? driverId : passengerId);
        rating.setStars(request.stars());
        rating.setTags(request.tags() == null ? null : String.join(", ", request.tags()));
        ratingRepository.save(rating);
    }

    /** A booking whose rider got in: the only kind that can be paid for. */
    private Booking ridden(UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        if (booking.getStatus() != BookingStatus.CHECKED_IN && booking.getStatus() != BookingStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is nothing to pay for this ride yet");
        }
        return booking;
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getBooking(UUID requesterId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));

        boolean isPassenger = booking.getPassenger().getId().equals(requesterId);
        boolean isDriver = booking.getRide().getDriver().getId().equals(requesterId);

        if (!isPassenger && !isDriver) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot view this booking");
        }

        return withRating(booking, ratingRepository.findByBookingIdAndRaterId(bookingId, requesterId).orElse(null));
    }

    /**
     * Accepts a PENDING booking, atomically reserving the seat(s) it needs. Business rules
     * enforced:
     * <ul>
     *   <li>Only the ride's driver may decide it.</li>
     *   <li>Only a {@code PENDING} booking can be accepted (covers double-accept, accept-after-
     *       reject, etc. on the sequential path).</li>
     *   <li>The ride must still be {@code SCHEDULED} — a friendly pre-check here, but the
     *       authoritative guard is {@link RideRepository#reserveSeats}'s own WHERE clause, which
     *       re-checks both status and seat count atomically under the ride row's lock.</li>
     *   <li>If two accepts race for the last seat, the loser gets a clean 409 from
     *       {@code reserveSeats} returning 0 rows — no partial state, since the whole method is
     *       one transaction.</li>
     *   <li>If the same booking is double-accepted concurrently, {@code @Version} on
     *       {@link Booking} makes the loser's {@code saveAndFlush} throw an optimistic-lock
     *       exception — and because the seat reservation happened in the same transaction, that
     *       failure rolls back the loser's spurious reservation too, not just the status write.</li>
     * </ul>
     */
    @Override
    @Transactional
    public BookingResponse acceptBooking(UUID driverId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));

        // Held before anything about the ride is read, so a second accept sees what the first one did.
        Ride ride = rideRepository.lockById(booking.getRide().getRideId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));

        if (!ride.getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }

        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking is not pending a decision");
        }

        if (ride.getStatus() != RideStatus.SCHEDULED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This ride is no longer open for booking");
        }

        // Requests made before colleges existed could otherwise be accepted across the wall,
        // which would hand each side the other's phone number.
        College driverCollege = ride.getDriver().getCollege();
        College passengerCollege = booking.getPassenger().getCollege();
        if (driverCollege == null || passengerCollege == null
                || !driverCollege.getCollegeId().equals(passengerCollege.getCollegeId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This rider is not from your college");
        }

        if (driverCollege.licenceHasEnded() || !driverCollege.licenceCovers(ride.getDepartureTime())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your college's LinkRide licence does not cover this ride");
        }

        // A suspended or removed driver must not be handed a new rider's phone number.
        CollegeAccess.collegeIdOf(ride.getDriver());

        if (reportRepository.hiddenFrom(driverId).contains(booking.getPassenger().getId())
                || reportRepository.ridesWithSomeoneHiddenFrom(booking.getPassenger().getId())
                        .contains(ride.getRideId())
                || !Visibility.genderAllows(booking.getPassenger(), ride)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request can no longer be accepted");
        }

        if (ride.getRouteGeometry() != null) {
            StopRouter.StopRoute routed = routedWith(ride, booking).orElseThrow(BookingServiceImpl::routerDown);
            int added = added(usedSeconds(ride).orElseThrow(BookingServiceImpl::routerDown), routed);
            if (!stopRouter.fits(ride, added, routed.extraSeconds())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This would take you over your detour limit");
            }
            booking.setAddedSeconds(added);
            stopRouter.apply(ride, routed);
            // Written before the seats are taken, so this copy of the ride cannot overwrite them.
            rideRepository.saveAndFlush(ride);
            booking.setAgreedMeters(stretchMeters(ride, booking));
        }

        int rowsReserved = rideRepository.reserveSeats(ride.getRideId(), booking.getSeatsRequested());
        if (rowsReserved == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Not enough seats available, or this ride is no longer open for booking");
        }

        booking.setStatus(BookingStatus.ACCEPTED);
        booking.setDecidedAt(OffsetDateTime.now());

        try {
            // saveAndFlush so the @Version check runs now, inside this try block — same reasoning
            // as requestBooking's saveAndFlush. A caught failure here still rolls back the whole
            // transaction (including the reserveSeats update above), so no seat is ever leaked.
            bookingRepository.saveAndFlush(booking);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This booking was already updated by another request");
        }

        eventPublisher.publishEvent(new NotificationEvent(
                booking.getPassenger().getId(), NotificationCategory.BOOKING, "BOOKING_ACCEPTED",
                "Booking accepted",
                "Your booking to " + ride.getDestination().getName() + " was accepted.",
                "BOOKING", booking.getBookingId()));

        return BookingResponse.from(booking);
    }

    /**
     * Declines a PENDING booking. No seats are involved — none were ever reserved for a request
     * that was never accepted.
     */
    @Override
    @Transactional
    public BookingResponse rejectBooking(UUID driverId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));

        if (!booking.getRide().getDriver().getId().equals(driverId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not drive this ride");
        }

        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking is not pending a decision");
        }

        booking.setStatus(BookingStatus.REJECTED);
        booking.setDecidedAt(OffsetDateTime.now());

        try {
            bookingRepository.saveAndFlush(booking);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This booking was already updated by another request");
        }

        eventPublisher.publishEvent(new NotificationEvent(
                booking.getPassenger().getId(), NotificationCategory.BOOKING, "BOOKING_REJECTED",
                "Booking declined",
                "Your booking request to " + booking.getRide().getDestination().getName() + " was declined.",
                "BOOKING", booking.getBookingId()));

        return BookingResponse.from(booking);
    }

    /**
     * Either party — the booking's passenger or the ride's driver — may cancel it. Business
     * rules enforced:
     * <ul>
     *   <li>Only the booking's own passenger or the ride's driver may cancel it.</li>
     *   <li>Only {@code PENDING} or {@code ACCEPTED} bookings can be cancelled — the rest are
     *       already terminal.</li>
     *   <li>The ride must be {@code SCHEDULED}. The one exception: a rider still waiting
     *       ({@code ACCEPTED}) may cancel while the ride is {@code IN_PROGRESS}, and their seat is
     *       not released because the ride can no longer be booked.</li>
     *   <li>If the booking was {@code ACCEPTED}, its seat is released atomically, in the same
     *       transaction as the status write — the same self-healing race protection as
     *       {@link #acceptBooking}: two concurrent cancels on the same booking can't both succeed,
     *       because the loser's optimistic-lock failure rolls back its seat release too.</li>
     * </ul>
     */
    @Override
    @Transactional
    public BookingResponse cancelBooking(UUID requesterId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));

        Ride ride = rideRepository.lockById(booking.getRide().getRideId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found"));
        boolean isPassenger = booking.getPassenger().getId().equals(requesterId);
        boolean isDriver = ride.getDriver().getId().equals(requesterId);

        if (!isPassenger && !isDriver) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot cancel this booking");
        }

        if (booking.getStatus() != BookingStatus.PENDING && booking.getStatus() != BookingStatus.ACCEPTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking can no longer be cancelled");
        }

        // A rider still waiting to be picked up can pull out even after the ride has started.
        boolean waitingDuringRide = ride.getStatus() == RideStatus.IN_PROGRESS
                && booking.getStatus() == BookingStatus.ACCEPTED;
        if (ride.getStatus() != RideStatus.SCHEDULED && !waitingDuringRide) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This ride has already started, finished, or been cancelled");
        }

        boolean hadASeat = booking.getStatus() == BookingStatus.ACCEPTED;

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(OffsetDateTime.now());
        booking.setCancelledBy(isPassenger ? CancelInitiator.PASSENGER : CancelInitiator.DRIVER);

        try {
            bookingRepository.saveAndFlush(booking);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This booking was already updated by another request");
        }

        if (hadASeat) {
            List<Booking> others = stopRouter.riders(ride);
            List<OffsetDateTime> pickups = others.stream().map(other -> pickupAt(ride, other)).toList();
            stopRouter.reroute(ride);
            rideRepository.saveAndFlush(ride);
            tellThoseNowPickedUpEarlier(ride, others, pickups);
            if (!waitingDuringRide) {
                rideRepository.releaseSeats(ride.getRideId(), booking.getSeatsRequested());
            }
        }

        UUID notifyRecipient = isPassenger ? ride.getDriver().getId() : booking.getPassenger().getId();
        String cancelledByName = isPassenger ? booking.getPassenger().getFullName() : ride.getDriver().getFullName();
        eventPublisher.publishEvent(new NotificationEvent(
                notifyRecipient, NotificationCategory.BOOKING, "BOOKING_CANCELLED",
                "Booking cancelled",
                cancelledByName + " cancelled the booking for the ride to " + ride.getDestination().getName() + ".",
                "BOOKING", booking.getBookingId()));

        return BookingResponse.from(booking);
    }

    private Optional<StopRouter.StopRoute> routedWith(Ride ride, Booking booking) {
        List<LatLng> stops = new ArrayList<>(stopRouter.agreedStops(ride));
        stops.add(StopRouter.meetingPoint(ride, booking));
        return stopRouter.route(ride, stops);
    }

    private static int stretchMeters(Ride ride, Booking booking) {
        RouteGeometry road = ride.getRouteGeometry();
        return (int) Math.round(Math.max(0,
                road.nearestPoint(booking.getDropLat(), booking.getDropLng()).cumulativeDistanceMeters()
                        - road.nearestPoint(booking.getPickupLat(), booking.getPickupLng()).cumulativeDistanceMeters()));
    }

    private static int added(int usedSeconds, StopRouter.StopRoute routed) {
        return Math.max(0, routed.extraSeconds() - usedSeconds);
    }

    // Asked of the router, because the road may still go through a stop that has since been cancelled.
    private Optional<Integer> usedSeconds(Ride ride) {
        List<LatLng> stops = stopRouter.agreedStops(ride);
        if (stops.isEmpty()) {
            return Optional.of(0);
        }
        return stopRouter.route(ride, stops).map(route -> Math.max(0, route.extraSeconds()));
    }

    private static ResponseStatusException routerDown() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Could not check the route just now. Try again in a minute");
    }

    private static OffsetDateTime pickupAt(Ride ride, Booking booking) {
        RouteGeometry road = ride.getRouteGeometry();
        if (road == null || ride.getDepartureTime() == null) {
            return ride.getDepartureTime();
        }
        return RouteEtaCalculator.etaAt(ride.getDepartureTime(), road,
                road.nearestPoint(booking.getPickupLat(), booking.getPickupLng()).cumulativeDistanceMeters());
    }

    private void tellThoseNowPickedUpEarlier(Ride ride, List<Booking> riders, List<OffsetDateTime> before) {
        for (int i = 0; i < riders.size(); i++) {
            Booking rider = riders.get(i);
            OffsetDateTime now = pickupAt(ride, rider);
            if (now == null || !now.isBefore(before.get(i).minusMinutes(3))) {
                continue;
            }
            String time = now.atZoneSameInstant(ZoneId.of("Asia/Kolkata"))
                    .format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH));
            eventPublisher.publishEvent(new NotificationEvent(
                    rider.getPassenger().getId(), NotificationCategory.BOOKING, "PICKUP_EARLIER",
                    "Your pickup is earlier",
                    "The route changed. Be at your pickup by " + time + ".",
                    "BOOKING", rider.getBookingId()));
        }
    }
}
