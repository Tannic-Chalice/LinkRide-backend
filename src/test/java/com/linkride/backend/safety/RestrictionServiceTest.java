package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestrictionServiceTest {

    @Mock
    private AdminAccess adminAccess;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RideRepository rideRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private RideService rideService;
    @Mock
    private BookingService bookingService;
    @Mock
    private com.linkride.backend.account.RestrictionHolds holds;
    @Mock
    private CollegeAdminRepository adminRepository;
    @Mock
    private StudentRepository studentRepository;
    @Mock
    private com.linkride.backend.notification.DeviceTokenRepository deviceTokenRepository;
    @Mock
    private AdminLog adminLog;
    @Mock private com.linkride.backend.commute.CommuteRepository commutes;
    @InjectMocks
    private RestrictionService service;

    private final UUID adminId = UUID.randomUUID();
    private final College college = new College();
    private final User student = new User();
    private final OffsetDateTime now = OffsetDateTime.now();

    @BeforeEach
    void setUp() {
        college.setCollegeId(UUID.randomUUID());
        student.setId(UUID.randomUUID());
        student.setCollege(college);
        lenient().when(adminAccess.collegeOf(adminId)).thenReturn(college.getCollegeId());
        lenient().when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
    }

    private Ride ride(RideStatus status, int daysAhead) {
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setStatus(status);
        ride.setDepartureTime(now.plusDays(daysAhead));
        return ride;
    }

    private Booking booking(BookingStatus status, RideStatus rideStatus, int daysAhead) {
        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setStatus(status);
        booking.setRide(ride(rideStatus, daysAhead));
        return booking;
    }

    @Test
    void suspend_cancelsOnlyWhatFallsInsideThePeriod() {
        Ride inside = ride(RideStatus.SCHEDULED, 1);
        Ride after = ride(RideStatus.SCHEDULED, 10);
        Ride running = ride(RideStatus.IN_PROGRESS, 0);
        Booking bookedInside = booking(BookingStatus.ACCEPTED, RideStatus.SCHEDULED, 2);
        Booking bookedAfter = booking(BookingStatus.PENDING, RideStatus.SCHEDULED, 10);
        Booking ridingNow = booking(BookingStatus.ACCEPTED, RideStatus.IN_PROGRESS, 0);
        Booking done = booking(BookingStatus.COMPLETED, RideStatus.SCHEDULED, 2);
        when(rideRepository.findByDriver_IdIn(List.of(student.getId()))).thenReturn(List.of(inside, after, running));
        when(bookingRepository.findByPassenger_Id(student.getId()))
                .thenReturn(List.of(bookedInside, bookedAfter, ridingNow, done));

        service.suspend(adminId, student.getId(), now.plusDays(5));

        assertThat(student.getSuspendedUntil()).isEqualTo(now.plusDays(5));
        verify(rideService).cancelRide(student.getId(), inside.getRideId());
        verify(bookingService).cancelBooking(student.getId(), bookedInside.getBookingId());
        verify(bookingRepository).markSystemCancelled(bookedInside.getBookingId());
        verifyNoMoreInteractions(rideService, bookingService);
    }

    @Test
    void block_cancelsEverythingUpcoming() {
        Ride far = ride(RideStatus.SCHEDULED, 400);
        Booking farBooking = booking(BookingStatus.PENDING, RideStatus.SCHEDULED, 400);
        when(rideRepository.findByDriver_IdIn(List.of(student.getId()))).thenReturn(List.of(far));
        when(bookingRepository.findByPassenger_Id(student.getId())).thenReturn(List.of(farBooking));

        service.block(adminId, student.getId());

        assertThat(student.isBlocked()).isTrue();
        verify(rideService).cancelRide(student.getId(), far.getRideId());
        verify(bookingService).cancelBooking(student.getId(), farBooking.getBookingId());
        verify(adminLog).record(college.getCollegeId(), adminId, AdminActionType.STUDENT_BLOCKED,
                student.getId(), student.getId(), null);
    }

    @Test
    void remove_endsAccessAndCancelsEverythingUpcoming() {
        Ride far = ride(RideStatus.SCHEDULED, 400);
        Booking farBooking = booking(BookingStatus.ACCEPTED, RideStatus.SCHEDULED, 400);
        when(rideRepository.findByDriver_IdIn(List.of(student.getId()))).thenReturn(List.of(far));
        when(bookingRepository.findByPassenger_Id(student.getId())).thenReturn(List.of(farBooking));

        service.remove(adminId, student.getId());

        assertThat(student.getRemovedAt()).isNotNull();
        verify(rideService).cancelRide(student.getId(), far.getRideId());
        verify(bookingService).cancelBooking(student.getId(), farBooking.getBookingId());
        verify(deviceTokenRepository).deleteByUserId(student.getId());
        verify(adminLog).record(college.getCollegeId(), adminId, AdminActionType.STUDENT_REMOVED,
                student.getId(), student.getId(), null);
    }

    @Test
    void remove_twice_doesNothingTheSecondTime() {
        student.setRemovedAt(now.minusDays(1));

        service.remove(adminId, student.getId());

        assertThat(student.getRemovedAt()).isEqualTo(now.minusDays(1));
        verifyNoInteractions(rideService, bookingService, adminLog);
    }

    @Test
    void remove_anAdmin_isRefused() {
        when(adminRepository.existsById(student.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.remove(adminId, student.getId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(student.getRemovedAt()).isNull();
    }

    @Test
    void remove_whileOnARideInProgress_isRefused() {
        when(bookingRepository.findByPassenger_Id(student.getId()))
                .thenReturn(List.of(booking(BookingStatus.CHECKED_IN, RideStatus.IN_PROGRESS, 0)));

        assertThatThrownBy(() -> service.remove(adminId, student.getId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(student.getRemovedAt()).isNull();
    }

    @Test
    void removeByEmail_removesOwnStudents_andSaysWhichWereNotFoundOrKept() {
        student.setCollegeEmail("grad@rvce.edu.in");
        User busy = member("busy@rvce.edu.in");
        User warden = member("warden@rvce.edu.in");
        when(studentRepository.findByEmails(college.getCollegeId(), List.of(
                "grad@rvce.edu.in", "nobody@rvce.edu.in", "busy@rvce.edu.in", "warden@rvce.edu.in")))
                .thenReturn(List.of(student, busy, warden));
        when(adminRepository.existsById(student.getId())).thenReturn(false);
        when(adminRepository.existsById(busy.getId())).thenReturn(false);
        when(adminRepository.existsById(warden.getId())).thenReturn(true);
        when(rideRepository.findByDriver_IdIn(List.of(student.getId()))).thenReturn(List.of());
        when(rideRepository.findByDriver_IdIn(List.of(busy.getId())))
                .thenReturn(List.of(ride(RideStatus.IN_PROGRESS, 0)));

        RemovalResult result = service.removeByEmail(adminId, List.of(" Grad@RVCE.edu.in ",
                "nobody@rvce.edu.in", "busy@rvce.edu.in", "warden@rvce.edu.in", "grad@rvce.edu.in"));

        assertThat(result.removed()).containsExactly("grad@rvce.edu.in");
        assertThat(result.notFound()).containsExactly("nobody@rvce.edu.in");
        assertThat(result.skipped()).extracting(RemovalResult.Skipped::email)
                .containsExactly("busy@rvce.edu.in", "warden@rvce.edu.in");
        assertThat(student.getRemovedAt()).isNotNull();
        assertThat(busy.getRemovedAt()).isNull();
        assertThat(warden.getRemovedAt()).isNull();
    }

    private User member(String email) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setCollege(college);
        user.setCollegeEmail(email);
        return user;
    }

    @Test
    void reinstate_liftsBoth() {
        student.setRemovedAt(now.minusDays(1));
        student.setBlocked(true);
        student.setSuspendedUntil(now.plusDays(3));

        service.reinstate(adminId, student.getId());

        assertThat(student.isRestrictedAt(now)).isFalse();
        assertThat(student.getRemovedAt()).isNull();
        verifyNoInteractions(rideService, bookingService);
    }

    @Test
    void suspend_untilAPastDate_isRefused() {
        assertThatThrownBy(() -> service.suspend(adminId, student.getId(), now.minusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(student.getSuspendedUntil()).isNull();
    }

    @Test
    void anotherCollegesStudent_is404AndUntouched() {
        when(adminAccess.collegeOf(adminId)).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> service.block(adminId, student.getId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(student.isBlocked()).isFalse();
        verifyNoInteractions(rideService, bookingService);
    }

    @Test
    void withdraw_waitsForARepeatRideBeingPosted() {
        UUID student = UUID.randomUUID();

        service.withdraw(student, null);

        org.mockito.Mockito.verify(commutes).lockDriver(student);
    }
}
