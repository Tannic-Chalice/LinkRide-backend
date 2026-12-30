package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.location.GeoPoint;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.tracking.LiveRideState;
import com.linkride.backend.tracking.LiveRideStateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SosServiceTest {

    @Mock private SosEventRepository sosEvents;
    @Mock private RideRepository rideRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private UserRepository userRepository;
    @Mock private CollegeRepository collegeRepository;
    @Mock private CollegeAdminRepository adminRepository;
    @Mock private AdminAccess adminAccess;
    @Mock private AdminLog adminLog;
    @Mock private LiveRideStateStore liveRideStateStore;
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private SosService service;

    private final College college = new College();
    private final User driver = user("Dana");
    private final User rider = user("Ravi");
    private final User admin = user("Asha");
    private final User warden = user("Warden");
    private final Ride ride = new Ride();
    private final Booking booking = new Booking();

    private User user(String name) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(name);
        user.setCollege(college);
        return user;
    }

    @BeforeEach
    void setUp() {
        college.setCollegeId(UUID.randomUUID());
        college.setSafetyContactEmail("warden@college.edu");
        for (User user : List.of(driver, rider, admin, warden)) {
            lenient().when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        }
        Vehicle car = new Vehicle();
        car.setNumberPlate("KA01AB1234");
        ride.setRideId(UUID.randomUUID());
        ride.setDriver(driver);
        ride.setVehicle(car);
        ride.setStatus(RideStatus.IN_PROGRESS);
        ride.setDestination(new GeoPoint("Campus", "Campus", null));
        booking.setPassenger(rider);
        booking.setRide(ride);
        booking.setStatus(BookingStatus.ACCEPTED);
        CollegeAdmin row = new CollegeAdmin();
        row.setUserId(admin.getId());
        row.setCollegeId(college.getCollegeId());
        lenient().when(rideRepository.findById(ride.getRideId())).thenReturn(Optional.of(ride));
        lenient().when(bookingRepository.findBoardingCandidatesForRide(ride.getRideId())).thenReturn(List.of(booking));
        lenient().when(adminRepository.findByCollegeId(college.getCollegeId())).thenReturn(List.of(row));
        lenient().when(userRepository.findByCollegeEmailIgnoreCase("warden@college.edu"))
                .thenReturn(Optional.of(warden));
        lenient().when(sosEvents.save(any())).thenAnswer(call -> {
            SosEvent event = call.getArgument(0);
            event.setSosId(UUID.randomUUID());
            return event;
        });
    }

    private void assertStatus(UUID caller, HttpStatus status) {
        assertThatThrownBy(() -> service.raise(caller, ride.getRideId(), null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status));
        verify(sosEvents, never()).save(any());
    }

    @Test
    void raise_recordsBothLocationsAndAlertsAdminsAndTheSafetyContact() {
        lenient().when(liveRideStateStore.get(ride.getRideId())).thenReturn(Optional.of(
                new LiveRideState(ride.getRideId(), 12.9, 77.5, Instant.now(), new HashMap<>())));

        SosReceipt receipt = service.raise(rider.getId(), ride.getRideId(), new SosRequest(13.0, 77.6));

        ArgumentCaptor<SosEvent> saved = ArgumentCaptor.forClass(SosEvent.class);
        verify(sosEvents).save(saved.capture());
        assertThat(saved.getValue().getDriverLat()).isEqualTo(12.9);
        assertThat(saved.getValue().getRaiserLat()).isEqualTo(13.0);
        assertThat(saved.getValue().getCollegeId()).isEqualTo(college.getCollegeId());
        assertThat(receipt.peopleAlerted()).isEqualTo(2);

        ArgumentCaptor<NotificationEvent> sent = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher, times(2)).publishEvent(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationEvent::recipientUserId)
                .containsExactlyInAnyOrder(admin.getId(), warden.getId());
        assertThat(sent.getValue().type()).isEqualTo("SOS_RAISED");
        assertThat(sent.getValue().body()).contains("Ravi", "Dana", "KA01AB1234", "Campus", "12.9,77.5", "13.0,77.6");
    }

    @Test
    void changingTheSafetyContact_isLogged() {
        lenient().when(adminAccess.collegeOf(admin.getId())).thenReturn(college.getCollegeId());
        lenient().when(collegeRepository.findById(college.getCollegeId())).thenReturn(Optional.of(college));

        service.setSafetyContact(admin.getId(), "matron@college.edu");

        verify(adminLog).record(college.getCollegeId(), admin.getId(), AdminActionType.SAFETY_CONTACT_CHANGED,
                null, null, "matron@college.edu");
    }

    @Test
    void raise_isStillRecordedWithNoLocationAndNobodyToTell() {
        college.setSafetyContactEmail(null);
        lenient().when(adminRepository.findByCollegeId(college.getCollegeId())).thenReturn(List.of());

        SosReceipt receipt = service.raise(driver.getId(), ride.getRideId(), null);

        verify(sosEvents).save(any());
        assertThat(receipt.peopleAlerted()).isZero();
    }

    @Test
    void raise_dropsAnUnusablePhoneLocationInsteadOfRefusing() {
        service.raise(rider.getId(), ride.getRideId(), new SosRequest(999.0, 77.6));

        ArgumentCaptor<SosEvent> saved = ArgumentCaptor.forClass(SosEvent.class);
        verify(sosEvents).save(saved.capture());
        assertThat(saved.getValue().getRaiserLat()).isNull();
        assertThat(saved.getValue().getRaiserLng()).isNull();
    }

    @Test
    void raise_bySomeoneNotOnTheRide_is404() {
        assertStatus(UUID.randomUUID(), HttpStatus.NOT_FOUND);
    }

    @Test
    void raise_whenTheRideIsNotUnderWay_is409() {
        ride.setStatus(RideStatus.SCHEDULED);
        assertStatus(rider.getId(), HttpStatus.CONFLICT);
        assertStatus(driver.getId(), HttpStatus.CONFLICT);
        ride.setStatus(RideStatus.COMPLETED);
        assertStatus(driver.getId(), HttpStatus.CONFLICT);
    }

    @Test
    void raise_byARiderAlreadyInTheCarBeforeTheDriverPressedStart_isAllowed() {
        ride.setStatus(RideStatus.SCHEDULED);
        booking.setStatus(BookingStatus.CHECKED_IN);

        service.raise(rider.getId(), ride.getRideId(), null);
        service.raise(driver.getId(), ride.getRideId(), null);

        verify(sosEvents, times(2)).save(any());
    }
}
