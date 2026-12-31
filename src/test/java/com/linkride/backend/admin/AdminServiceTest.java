package com.linkride.backend.admin;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.enums.UserRole;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.report.ReportRepository;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private VehicleRepository vehicleRepository;
    @Mock
    private ReportRepository reportRepository;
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
    private ApplicationEventPublisher eventPublisher;
    @InjectMocks
    private AdminService adminService;

    private final UUID adminId = UUID.randomUUID();
    private final User student = new User();
    private final Vehicle car = new Vehicle();

    @BeforeEach
    void setUp() {
        student.setId(UUID.randomUUID());
        lenient().when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
        car.setCarId(UUID.randomUUID());
        car.setOwner(student);
        car.setNumberPlate("KA05MN4321");
        car.setCarMake("Maruti");
        car.setCarModel("Swift");
        lenient().when(vehicleRepository.findById(car.getCarId())).thenReturn(Optional.of(car));
    }

    @Test
    void approve_replacesTheOwnersEarlierCar() {
        Vehicle earlier = new Vehicle();
        earlier.setCarId(UUID.randomUUID());
        earlier.setIsVerified(true);
        when(vehicleRepository.findByOwnerId(student.getId())).thenReturn(List.of(earlier, car));

        adminService.approveVehicle(adminId, car.getCarId());

        assertThat(car.getIsVerified()).isTrue();
        assertThat(car.getIsActive()).isTrue();
        assertThat(car.getReviewedBy()).isEqualTo(adminId);
        assertThat(earlier.getIsActive()).isFalse();
    }

    @Test
    void reject_tellsTheOwnerWhy() {
        assertThat(adminService.rejectVehicle(adminId, car.getCarId(), "Plate is not readable").getReviewStatus())
                .isEqualTo("REJECTED");
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().toString()).contains("Plate is not readable").contains(student.getId().toString());
    }

    @Test
    void reviewingTheSameCarTwice_isRefused() {
        car.setRejectionReason("Blurry");
        assertThatThrownBy(() -> adminService.approveVehicle(adminId, car.getCarId()))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    @Test
    void suspend_cancelsOnlyWhatFallsInsideTheSuspension() {
        OffsetDateTime until = OffsetDateTime.now().plusDays(7);
        Ride soon = ride(until.minusDays(1), RideStatus.SCHEDULED);
        Ride later = ride(until.plusDays(1), RideStatus.SCHEDULED);
        Ride onTheRoad = ride(until.minusDays(7), RideStatus.IN_PROGRESS);
        when(rideRepository.findByDriver_IdOrderByDepartureTimeDesc(student.getId()))
                .thenReturn(List.of(soon, later, onTheRoad));
        Booking booked = booking(soon, BookingStatus.ACCEPTED);
        Booking declined = booking(soon, BookingStatus.REJECTED);
        when(bookingRepository.findByPassenger_Id(student.getId())).thenReturn(List.of(booked, declined));

        adminService.suspendUser(student.getId(), until);

        assertThat(student.isPaused()).isTrue();
        verify(rideService).cancelRide(student.getId(), soon.getRideId());
        verify(rideService, never()).cancelRide(student.getId(), later.getRideId());
        verify(rideService, never()).cancelRide(student.getId(), onTheRoad.getRideId());
        verify(bookingService).cancelBooking(student.getId(), booked.getBookingId());
        verify(bookingService, never()).cancelBooking(student.getId(), declined.getBookingId());
    }

    @Test
    void block_thenReinstate() {
        adminService.blockUser(student.getId());
        assertThat(student.isPaused()).isTrue();
        adminService.reinstateUser(student.getId());
        assertThat(student.isPaused()).isFalse();
    }

    @Test
    void anotherAdmin_cannotBePaused() {
        student.setRole(UserRole.ADMIN);
        assertThatThrownBy(() -> adminService.blockUser(student.getId())).isInstanceOf(ResponseStatusException.class);
        verify(userRepository, never()).save(any());
    }

    private Ride ride(OffsetDateTime departure, RideStatus status) {
        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setDepartureTime(departure);
        ride.setStatus(status);
        return ride;
    }

    private Booking booking(Ride ride, BookingStatus status) {
        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setStatus(status);
        return booking;
    }
}
