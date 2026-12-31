package com.linkride.backend.report;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private ReportRepository reportRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private UserRepository userRepository;

    private ReportService reportService;
    private final User rider = new User();
    private final User driver = new User();
    private final Booking booking = new Booking();

    @BeforeEach
    void setUp() {
        reportService = new ReportService(reportRepository, bookingRepository, userRepository);
        rider.setId(UUID.randomUUID());
        driver.setId(UUID.randomUUID());
        Ride ride = new Ride();
        ride.setDriver(driver);
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(rider);
        when(userRepository.findById(any())).thenAnswer(call -> {
            User user = new User();
            user.setId(call.getArgument(0));
            return Optional.of(user);
        });
        lenient().when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
    }

    private Report reportBy(User reporter, UUID bookingId, String details) {
        ReportRequest request = new ReportRequest();
        request.setReason(ReportReason.RUDE);
        request.setBookingId(bookingId);
        request.setDetails(details);
        reportService.createReport(reporter.getId(), request);
        ArgumentCaptor<Report> saved = ArgumentCaptor.forClass(Report.class);
        verify(reportRepository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void riderReport_isAboutTheDriver() {
        assertThat(reportBy(rider, booking.getBookingId(), null).getReportedUser()).isSameAs(driver);
    }

    @Test
    void driverReport_isAboutTheRider() {
        assertThat(reportBy(driver, booking.getBookingId(), null).getReportedUser()).isSameAs(rider);
    }

    @Test
    void generalMessage_isAboutNobody() {
        Report report = reportBy(rider, null, "  I cannot log in  ");
        assertThat(report.getReportedUser()).isNull();
        assertThat(report.getDetails()).isEqualTo("I cannot log in");
    }

    @Test
    void generalMessage_withNoWords_isRefused() {
        assertThatThrownBy(() -> reportBy(rider, null, " ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void outsider_cannotReportSomeoneElsesRide() {
        User outsider = new User();
        outsider.setId(UUID.randomUUID());
        assertThatThrownBy(() -> reportBy(outsider, booking.getBookingId(), "x"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
    }
}
