package com.linkride.backend.booking;

import com.linkride.backend.notification.NotificationEvent;
import static org.mockito.Mockito.times;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Set;
import com.linkride.backend.safety.ReportRepository;
import com.linkride.backend.college.College;
import com.linkride.backend.discovery.LatLngDto;
import com.linkride.backend.entity.User;
import com.linkride.backend.location.GeoPoint;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceImplTest {

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private RideRepository rideRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ReportRepository reportRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private com.linkride.backend.route.RouteProvider routeProvider;

    private BookingServiceImpl bookingService;

    private UUID driverId;
    private UUID passengerId;
    private UUID rideId;
    private User driver;
    private User passenger;
    private Ride ride;

    @BeforeEach
    void setUp() {
        com.linkride.backend.discovery.meeting.StopRouter stopRouter =
                new com.linkride.backend.discovery.meeting.StopRouter(routeProvider,
                        org.mockito.Mockito.mock(com.linkride.backend.ride.RideWaypointRepository.class),
                        bookingRepository, new com.linkride.backend.route.geometry.RouteGeometryBuilder(),
                        new com.linkride.backend.discovery.MatchingProperties());
        bookingService = new BookingServiceImpl(bookingRepository, rideRepository, userRepository, reportRepository,
                org.mockito.Mockito.mock(RatingRepository.class), eventPublisher, stopRouter);

        driverId = UUID.randomUUID();
        passengerId = UUID.randomUUID();
        rideId = UUID.randomUUID();

        driver = new User();
        driver.setId(driverId);

        passenger = new User();
        passenger.setId(passengerId);

        College college = college();
        driver.setCollege(college);
        passenger.setCollege(college);

        ride = new Ride();
        ride.setRideId(rideId);
        ride.setDriver(driver);
        ride.setStatus(RideStatus.SCHEDULED);
        ride.setAvailableSeats(3);
        ride.setTotalSeats(4);
        ride.setPickup(new GeoPoint("Test Pickup", "123 Test St", null));
        ride.setDestination(new GeoPoint("Test Destination", "456 Test Ave", null));

        lenient().when(userRepository.findById(passengerId)).thenReturn(Optional.of(passenger));
        // Own-ride test calls requestBooking(driverId, ...) — the driver acting as the caller.
        lenient().when(userRepository.findById(driverId)).thenReturn(Optional.of(driver));
        lenient().when(rideRepository.findById(rideId)).thenReturn(Optional.of(ride));
        lenient().when(rideRepository.lockById(rideId)).thenReturn(Optional.of(ride));
        lenient().when(bookingRepository.existsActiveBookingForRideAndPassenger(rideId, passengerId))
                .thenReturn(false);
        // A new Booking() already defaults status to PENDING (see Booking.java), so this doesn't
        // need to force it — it mirrors a real save/flush round trip: whatever the caller set on
        // the entity is what comes back, just with an id assigned if it didn't have one yet.
        lenient().when(bookingRepository.saveAndFlush(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            if (b.getBookingId() == null) {
                b.setBookingId(UUID.randomUUID());
            }
            return b;
        });
        lenient().when(rideRepository.reserveSeats(eq(rideId), anyInt())).thenReturn(1);
    }

    private Booking riddenBooking() {
        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setPickupLat(12.9);
        booking.setPickupLng(77.5);
        booking.setDropLat(12.8);
        booking.setDropLng(77.6);
        booking.setStatus(BookingStatus.CHECKED_IN);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        return booking;
    }

    // A 10 km road north to the campus that takes 20 minutes with nobody else in the car.
    private static final String ROAD = com.linkride.backend.route.geometry.PolylineCodec.encode(List.of(
            new com.linkride.backend.route.geometry.LatLng(12.90, 77.50),
            new com.linkride.backend.route.geometry.LatLng(12.99, 77.50)));

    private void giveTheRideARoad() {
        driver.getCollege().setCampusLat(12.99);
        driver.getCollege().setCampusLng(77.50);
        ride.setDepartureTime(OffsetDateTime.now().plusDays(1));
        ride.setPickup(new GeoPoint("Home", "Home",
                com.linkride.backend.location.GeoPoints.fromDto(place(12.90)).getPoint()));
        ride.setDestination(new GeoPoint("Campus", "Campus",
                com.linkride.backend.location.GeoPoints.fromDto(place(12.99)).getPoint()));
        ride.setRoutePolyline(ROAD);
        ride.setRouteGeometry(new com.linkride.backend.route.geometry.RouteGeometryBuilder().build(ROAD, 10_000, 1200));
        ride.setEstimatedDistanceMeters(10_000);
        ride.setEstimatedDurationSeconds(1200);
        ride.setBaseDurationSeconds(1200);
        ride.setMaxDetourMinutes(5);
    }

    private static com.linkride.backend.location.GeoPointDto place(double lat) {
        com.linkride.backend.location.GeoPointDto place = new com.linkride.backend.location.GeoPointDto();
        place.setName("p");
        place.setAddress("p");
        place.setLatitude(lat);
        place.setLongitude(77.50);
        return place;
    }

    private void routerSays(int seconds) {
        when(routeProvider.computeRoute(any(), any(), any())).thenReturn(
                com.linkride.backend.route.RouteResult.ready(ROAD, 10_400, seconds));
    }

    private Booking waitingBooking(BookingStatus status) {
        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setSeatsRequested(1);
        booking.setPickupLat(12.93);
        booking.setPickupLng(77.50);
        booking.setDropLat(12.99);
        booking.setDropLng(77.50);
        booking.setStatus(status);
        lenient().when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        return booking;
    }

    @Test
    void requestBooking_storesWhatTheStopAdds() {
        giveTheRideARoad();
        routerSays(1380);
        BookingCreateRequest request = new BookingCreateRequest();
        request.setPickup(new LatLngDto(12.93, 77.50));
        request.setDrop(new LatLngDto(12.99, 77.50));

        BookingResponse response = bookingService.requestBooking(passengerId, rideId, request);

        assertThat(response.getAddedMinutes()).isEqualTo(3);
        assertThat(response.getDriverArrivalTime()).isEqualTo(ride.getDepartureTime().plusSeconds(1380));
    }

    @Test
    void acceptBooking_takesTheRoadThroughTheStop() {
        giveTheRideARoad();
        Booking booking = waitingBooking(BookingStatus.PENDING);
        routerSays(1380);

        bookingService.acceptBooking(driverId, booking.getBookingId());

        assertThat(ride.getEstimatedDurationSeconds()).isEqualTo(1380);
        assertThat(booking.getAddedSeconds()).isEqualTo(180);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.ACCEPTED);
    }

    @Test
    void acceptedFare_doesNotMoveWhenTheRoadChangesLater() {
        giveTheRideARoad();
        Booking booking = waitingBooking(BookingStatus.PENDING);
        routerSays(1380);
        var agreed = bookingService.acceptBooking(driverId, booking.getBookingId()).getFareEstimate();

        // Someone else joins and the road to campus gets much longer.
        String longer = com.linkride.backend.route.geometry.PolylineCodec.encode(List.of(
                new com.linkride.backend.route.geometry.LatLng(12.90, 77.50),
                new com.linkride.backend.route.geometry.LatLng(12.95, 77.55),
                new com.linkride.backend.route.geometry.LatLng(12.99, 77.50)));
        ride.setRouteGeometry(new com.linkride.backend.route.geometry.RouteGeometryBuilder().build(longer, 16_000, 1500));

        assertThat(agreed).isPositive();
        assertThat(BookingResponse.from(booking).getFareEstimate()).isEqualByComparingTo(agreed);
    }

    @Test
    void acceptBooking_overTheDetourLimit_is409() {
        giveTheRideARoad();
        Booking booking = waitingBooking(BookingStatus.PENDING);
        routerSays(1560);

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("over your detour limit");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
        verify(rideRepository, never()).reserveSeats(any(), anyInt());
    }

    @Test
    void acceptBooking_doesNotCountAStopNobodyIsUsing() {
        giveTheRideARoad();
        ride.setMaxDetourMinutes(10);
        // A rider cancelled while the router was down, so the road still goes their way.
        ride.setEstimatedDurationSeconds(1500);
        Booking booking = waitingBooking(BookingStatus.PENDING);
        routerSays(1740);

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .hasMessageContaining("over your detour limit");
    }

    @Test
    void cancelBooking_tellsARiderWhosePickupIsNowEarlier() {
        giveTheRideARoad();
        ride.setRouteGeometry(new com.linkride.backend.route.geometry.RouteGeometryBuilder().build(ROAD, 10_000, 2400));
        ride.setEstimatedDurationSeconds(2400);
        Booking leaving = waitingBooking(BookingStatus.ACCEPTED);
        Booking staying = waitingBooking(BookingStatus.ACCEPTED);
        staying.getPassenger();
        when(bookingRepository.findByRide_RideId(rideId)).thenAnswer(call -> List.of(leaving, staying));
        routerSays(1200);

        bookingService.cancelBooking(passengerId, leaving.getBookingId());

        ArgumentCaptor<NotificationEvent> sent = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher, times(2)).publishEvent(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationEvent::type).contains("PICKUP_EARLIER");
    }

    @Test
    void acceptBooking_routerDown_is503() {
        giveTheRideARoad();
        Booking booking = waitingBooking(BookingStatus.PENDING);
        when(routeProvider.computeRoute(any(), any(), any())).thenReturn(com.linkride.backend.route.RouteResult
                .pending(com.linkride.backend.route.RouteFailureReason.values()[0]));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void cancelBooking_accepted_takesTheStopOffTheRoad() {
        giveTheRideARoad();
        ride.setEstimatedDurationSeconds(1380);
        Booking booking = waitingBooking(BookingStatus.ACCEPTED);
        routerSays(1200);

        bookingService.cancelBooking(passengerId, booking.getBookingId());

        assertThat(ride.getEstimatedDurationSeconds()).isEqualTo(1200);
    }

    @Test
    void markPaidTwicePublishesOnce() {
        Booking booking = riddenBooking();

        bookingService.markPaid(passengerId, booking.getBookingId(), new PaidRequest(PaymentMethod.CASH, null));
        bookingService.markPaid(passengerId, booking.getBookingId(), new PaidRequest(PaymentMethod.UPI, null));

        assertThat(booking.getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
        verify(eventPublisher, times(1)).publishEvent(any(NotificationEvent.class));
    }

    @Test
    void notReceivedWithoutAClaimIsRefused() {
        Booking booking = riddenBooking();

        assertThatThrownBy(() -> bookingService.markPaymentNotReceived(driverId, booking.getBookingId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(eventPublisher, never()).publishEvent(any(NotificationEvent.class));
    }

    private static College college() {
        College college = new College();
        college.setCollegeId(UUID.randomUUID());
        return college;
    }

    private void assertBookingRefused(HttpStatus status, String reason) {
        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(status);
                    assertThat(e.getReason()).isEqualTo(reason);
                });
        verify(bookingRepository, never()).saveAndFlush(any());
    }

    @Test
    void requestBooking_rideFromAnotherCollege_is404() {
        driver.setCollege(college());

        assertBookingRefused(HttpStatus.NOT_FOUND, "Ride not found");
    }

    @Test
    void requestBooking_rideOfADriverWithoutCollege_is404() {
        driver.setCollege(null);

        assertBookingRefused(HttpStatus.NOT_FOUND, "Ride not found");
    }

    @Test
    void requestBooking_passengerWithoutCollege_is403() {
        passenger.setCollege(null);

        assertBookingRefused(HttpStatus.FORBIDDEN, "Your account is not linked to a college");
    }

    @Test
    void acceptBooking_passengerFromOutsideTheCollege_is409AndReservesNothing() {
        Booking booking = pendingBooking();
        passenger.setCollege(null);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(rideRepository, never()).reserveSeats(any(), anyInt());
    }

    @Test
    void requestBooking_rideLeavingAfterTheLicenceEnds_is409() {
        passenger.getCollege().setLicenceEndsOn(LocalDate.now(College.ZONE).plusDays(1));
        ride.setDepartureTime(OffsetDateTime.now().plusDays(3));

        assertBookingRefused(HttpStatus.CONFLICT, "This ride is not open for booking");
    }

    @Test
    void acceptBooking_afterTheLicenceEnded_is409AndReservesNothing() {
        Booking booking = pendingBooking();
        driver.getCollege().setLicenceEndsOn(LocalDate.now(College.ZONE).minusDays(1));
        ride.setDepartureTime(OffsetDateTime.now().minusDays(3));
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getReason()).contains("licence"));
        verify(rideRepository, never()).reserveSeats(any(), anyInt());
    }

    private BookingCreateRequest validRequest() {
        BookingCreateRequest request = new BookingCreateRequest();
        request.setSeatsRequested(2);
        request.setPickup(new LatLngDto(12.97, 77.59));
        request.setDrop(new LatLngDto(13.02, 77.63));
        return request;
    }

    private Booking pendingBooking() {
        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setSeatsRequested(1);
        booking.setPickupLat(12.97);
        booking.setPickupLng(77.59);
        booking.setDropLat(13.02);
        booking.setDropLng(77.63);
        booking.setStatus(BookingStatus.PENDING);
        return booking;
    }

    @Test
    void requestBooking_happyPath_createsPendingBookingWithRequestedSeats() {
        BookingResponse response = bookingService.requestBooking(passengerId, rideId, validRequest());

        assertThat(response.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(response.getSeatsRequested()).isEqualTo(2);
        assertThat(response.getRideId()).isEqualTo(rideId);
        assertThat(response.getPassengerId()).isEqualTo(passengerId);
    }

    @Test
    void requestBooking_happyPath_publishesBookingRequestedEventToDriver() {
        bookingService.requestBooking(passengerId, rideId, validRequest());

        ArgumentCaptor<com.linkride.backend.notification.NotificationEvent> captor =
                ArgumentCaptor.forClass(com.linkride.backend.notification.NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());

        assertThat(captor.getValue().recipientUserId()).isEqualTo(driverId);
        assertThat(captor.getValue().type()).isEqualTo("BOOKING_REQUESTED");
        assertThat(captor.getValue().category()).isEqualTo(com.linkride.backend.notification.NotificationCategory.BOOKING);
    }

    @Test
    void requestBooking_seatsRequestedOmitted_defaultsToOne() {
        BookingCreateRequest request = validRequest();
        request.setSeatsRequested(null);

        bookingService.requestBooking(passengerId, rideId, request);

        ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getSeatsRequested()).isEqualTo(1);
    }

    @Test
    void requestBooking_passengerNotFound_throws404() {
        when(userRepository.findById(passengerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void requestBooking_rideNotFound_throws404() {
        when(rideRepository.findById(rideId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Ride not found");
    }

    @Test
    void requestBooking_ownRide_throws403() {
        assertThatThrownBy(() -> bookingService.requestBooking(driverId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("own ride");
    }

    @Test
    void requestBooking_rideNotScheduled_throws409() {
        ride.setStatus(RideStatus.IN_PROGRESS);

        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not open for booking");
    }

    @Test
    void requestBooking_notEnoughSeats_throws409() {
        ride.setAvailableSeats(1);

        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Not enough seats");
    }

    @Test
    void requestBooking_duplicateActiveBooking_throws409() {
        when(bookingRepository.existsActiveBookingForRideAndPassenger(rideId, passengerId))
                .thenReturn(true);

        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already have an active request");
    }

    @Test
    void requestBooking_duplicateActiveBookingRace_savesFlushThrowsConstraintViolation_throws409() {
        // The pre-check passed (existsActiveBookingForRideAndPassenger = false) but a concurrent
        // request for the same (ride, passenger) won the race and committed first — the unique
        // partial index catches it at flush time instead.
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenThrow(new DataIntegrityViolationException("uq_bookings_active_ride_passenger"));

        assertThatThrownBy(() -> bookingService.requestBooking(passengerId, rideId, validRequest()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already have an active request");
    }

    @Test
    void listBookingsForRide_asDriver_returnsUnfilteredBookings() {
        when(bookingRepository.findByRide_RideId(rideId)).thenReturn(List.of(pendingBooking()));

        List<BookingResponse> result = bookingService.listBookingsForRide(driverId, rideId, null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getRideId()).isEqualTo(rideId);
    }

    @Test
    void listBookingsForRide_withStatusFilter_usesFilteredQuery() {
        when(bookingRepository.findByRide_RideIdAndStatus(rideId, BookingStatus.PENDING))
                .thenReturn(List.of(pendingBooking()));

        List<BookingResponse> result = bookingService.listBookingsForRide(driverId, rideId, BookingStatus.PENDING);

        assertThat(result).hasSize(1);
        verify(bookingRepository).findByRide_RideIdAndStatus(rideId, BookingStatus.PENDING);
    }

    @Test
    void listBookingsForRide_notTheDriver_throws403() {
        assertThatThrownBy(() -> bookingService.listBookingsForRide(passengerId, rideId, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("do not drive");
    }

    @Test
    void listBookingsForRide_rideNotFound_throws404() {
        when(rideRepository.findById(rideId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.listBookingsForRide(driverId, rideId, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Ride not found");
    }

    @Test
    void listMyBookings_returnsPassengersBookings() {
        when(bookingRepository.findByPassenger_Id(passengerId)).thenReturn(List.of(pendingBooking()));

        List<BookingResponse> result = bookingService.listMyBookings(passengerId, null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getPassengerId()).isEqualTo(passengerId);
    }

    @Test
    void listMyBookings_withStatusFilter_usesFilteredQuery() {
        when(bookingRepository.findByPassenger_IdAndStatus(passengerId, BookingStatus.ACCEPTED))
                .thenReturn(List.of());

        bookingService.listMyBookings(passengerId, BookingStatus.ACCEPTED);

        verify(bookingRepository).findByPassenger_IdAndStatus(passengerId, BookingStatus.ACCEPTED);
    }

    @Test
    void getBooking_asOwningPassenger_succeeds() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.getBooking(passengerId, booking.getBookingId());

        assertThat(response.getBookingId()).isEqualTo(booking.getBookingId());
    }

    @Test
    void getBooking_asRideDriver_succeeds() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.getBooking(driverId, booking.getBookingId());

        assertThat(response.getBookingId()).isEqualTo(booking.getBookingId());
    }

    @Test
    void getBooking_stranger_throws403() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        UUID strangerId = UUID.randomUUID();

        assertThatThrownBy(() -> bookingService.getBooking(strangerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("cannot view");
    }

    @Test
    void getBooking_notFound_throws404() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.getBooking(passengerId, bookingId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Booking not found");
    }

    @Test
    void acceptBooking_happyPath_reservesSeatsAndMarksAccepted() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.acceptBooking(driverId, booking.getBookingId());

        assertThat(response.getStatus()).isEqualTo(BookingStatus.ACCEPTED);
        assertThat(booking.getDecidedAt()).isNotNull();
        verify(rideRepository).reserveSeats(rideId, booking.getSeatsRequested());

        ArgumentCaptor<com.linkride.backend.notification.NotificationEvent> captor =
                ArgumentCaptor.forClass(com.linkride.backend.notification.NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().recipientUserId()).isEqualTo(passengerId);
        assertThat(captor.getValue().type()).isEqualTo("BOOKING_ACCEPTED");
    }

    @Test
    void acceptBooking_notFound_throws404() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, bookingId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Booking not found");
    }

    @Test
    void acceptBooking_notTheDriver_throws403() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.acceptBooking(passengerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("do not drive");

        verify(rideRepository, never()).reserveSeats(any(UUID.class), anyInt());
    }

    @Test
    void acceptBooking_alreadyDecided_throws409() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.ACCEPTED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not pending a decision");

        verify(rideRepository, never()).reserveSeats(any(UUID.class), anyInt());
    }

    @Test
    void acceptBooking_rideNoLongerScheduled_throws409PreCheck() {
        Booking booking = pendingBooking();
        ride.setStatus(RideStatus.CANCELLED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("no longer open for booking");

        // The friendly pre-check caught it before ever attempting the atomic reservation.
        verify(rideRepository, never()).reserveSeats(any(UUID.class), anyInt());
    }

    @Test
    void acceptBooking_lastSeatLostToConcurrentAccept_throws409() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        // reserveSeats returning 0 is the real signal a race was lost — status/seat pre-checks
        // passed moments earlier but a concurrent accept won the row lock and took the seat first.
        when(rideRepository.reserveSeats(rideId, booking.getSeatsRequested())).thenReturn(0);

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Not enough seats");

        verify(bookingRepository, never()).saveAndFlush(any(Booking.class));
    }

    @Test
    void acceptBooking_concurrentModificationOfSameBooking_throws409() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Booking.class, booking.getBookingId()));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already updated by another request");
    }

    @Test
    void rejectBooking_happyPath_marksRejected() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.rejectBooking(driverId, booking.getBookingId());

        assertThat(response.getStatus()).isEqualTo(BookingStatus.REJECTED);
        assertThat(booking.getDecidedAt()).isNotNull();
        verify(rideRepository, never()).reserveSeats(any(UUID.class), anyInt());

        ArgumentCaptor<com.linkride.backend.notification.NotificationEvent> captor =
                ArgumentCaptor.forClass(com.linkride.backend.notification.NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().recipientUserId()).isEqualTo(passengerId);
        assertThat(captor.getValue().type()).isEqualTo("BOOKING_REJECTED");
    }

    @Test
    void rejectBooking_notTheDriver_throws403() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.rejectBooking(passengerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("do not drive");
    }

    @Test
    void rejectBooking_alreadyDecided_throws409() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.REJECTED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.rejectBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not pending a decision");
    }

    @Test
    void rejectBooking_concurrentModification_throws409() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Booking.class, booking.getBookingId()));

        assertThatThrownBy(() -> bookingService.rejectBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already updated by another request");
    }

    @Test
    void cancelBooking_passengerCancelsPending_noSeatRelease() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.cancelBooking(passengerId, booking.getBookingId());

        assertThat(response.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getCancelledBy()).isEqualTo(CancelInitiator.PASSENGER);
        assertThat(booking.getCancelledAt()).isNotNull();
        verify(rideRepository, never()).releaseSeats(any(UUID.class), anyInt());

        // Passenger cancelled -- the notification goes to the driver, not back to the passenger.
        ArgumentCaptor<com.linkride.backend.notification.NotificationEvent> captor =
                ArgumentCaptor.forClass(com.linkride.backend.notification.NotificationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().recipientUserId()).isEqualTo(driverId);
        assertThat(captor.getValue().type()).isEqualTo("BOOKING_CANCELLED");
    }

    @Test
    void cancelBooking_passengerCancelsAccepted_releasesSeat() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.ACCEPTED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        bookingService.cancelBooking(passengerId, booking.getBookingId());

        verify(rideRepository).releaseSeats(rideId, booking.getSeatsRequested());
    }

    @Test
    void cancelBooking_driverCancelsAccepted_releasesSeatAndMarksDriverInitiated() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.ACCEPTED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.cancelBooking(driverId, booking.getBookingId());

        assertThat(response.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getCancelledBy()).isEqualTo(CancelInitiator.DRIVER);
        verify(rideRepository).releaseSeats(rideId, booking.getSeatsRequested());
    }

    @Test
    void cancelBooking_acceptedRiderDuringRide_succeeds() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.ACCEPTED);
        ride.setStatus(RideStatus.IN_PROGRESS);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        BookingResponse response = bookingService.cancelBooking(passengerId, booking.getBookingId());

        assertThat(response.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        verify(rideRepository, never()).releaseSeats(any(UUID.class), anyInt());
    }

    @Test
    void cancelBooking_stranger_throws403() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        UUID strangerId = UUID.randomUUID();

        assertThatThrownBy(() -> bookingService.cancelBooking(strangerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("cannot cancel");
    }

    @Test
    void cancelBooking_notFound_throws404() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.cancelBooking(passengerId, bookingId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Booking not found");
    }

    @Test
    void cancelBooking_alreadyTerminal_throws409() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.REJECTED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.cancelBooking(passengerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("no longer be cancelled");
    }

    @Test
    void cancelBooking_rideNotScheduled_throws409() {
        Booking booking = pendingBooking();
        booking.setStatus(BookingStatus.ACCEPTED);
        ride.setStatus(RideStatus.COMPLETED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.cancelBooking(passengerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already started, finished, or been cancelled");

        verify(rideRepository, never()).releaseSeats(any(UUID.class), anyInt());
    }

    @Test
    void cancelBooking_concurrentModification_throws409() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        when(bookingRepository.saveAndFlush(any(Booking.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Booking.class, booking.getBookingId()));

        assertThatThrownBy(() -> bookingService.cancelBooking(passengerId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already updated by another request");
    }

    @Test
    void requestBooking_reportedPair_is404() {
        when(reportRepository.hiddenFrom(passengerId)).thenReturn(Set.of(driverId));

        assertBookingRefused(HttpStatus.NOT_FOUND, "Ride not found");
    }

    @Test
    void requestBooking_blockedDriver_is404() {
        driver.setBlocked(true);

        assertBookingRefused(HttpStatus.NOT_FOUND, "Ride not found");
    }

    @Test
    void acceptBooking_reportedPair_is409() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        when(reportRepository.hiddenFrom(driverId)).thenReturn(Set.of(passengerId));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOf(ResponseStatusException.class);
        verify(rideRepository, never()).reserveSeats(any(), anyInt());
    }

    @Test
    void requestBooking_sameGenderRide_byAnotherOrUnknownGender_is404() {
        ride.setSameGenderOnly(true);
        driver.setGender("FEMALE");

        passenger.setGender("MALE");
        assertBookingRefused(HttpStatus.NOT_FOUND, "Ride not found");
        passenger.setGender(null);
        assertBookingRefused(HttpStatus.NOT_FOUND, "Ride not found");
    }

    @Test
    void requestBooking_sameGenderRide_bySameGender_isAllowed() {
        ride.setSameGenderOnly(true);
        driver.setGender("FEMALE");
        passenger.setGender("female");

        BookingCreateRequest request = validRequest();
        request.setSeatsRequested(1);
        bookingService.requestBooking(passengerId, rideId, request);

        verify(bookingRepository).saveAndFlush(any());
    }

    @Test
    void acceptBooking_sameGenderRide_passengerOfAnotherGender_is409AndReservesNothing() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        ride.setSameGenderOnly(true);
        driver.setGender("FEMALE");
        passenger.setGender("MALE");

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(rideRepository, never()).reserveSeats(any(), anyInt());
    }

    @Test
    void acceptBooking_whenSomeoneTheyNeverSeeAgainIsAboard_is409() {
        Booking booking = pendingBooking();
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        when(reportRepository.ridesWithSomeoneHiddenFrom(passengerId)).thenReturn(Set.of(rideId));

        assertThatThrownBy(() -> bookingService.acceptBooking(driverId, booking.getBookingId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(rideRepository, never()).reserveSeats(any(), anyInt());
    }
}
