package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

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
class ReportServiceTest {

    @Mock
    private ReportRepository reportRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private BookingService bookingService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AdminAccess adminAccess;
    @Mock
    private AdminLog adminLog;
    @InjectMocks
    private ReportService reportService;

    private final College college = new College();
    private final User driver = student();
    private final User rider = student();

    @BeforeEach
    void setUp() {
        college.setCollegeId(UUID.randomUUID());
        driver.setCollege(college);
        rider.setCollege(college);
        lenient().when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));
        lenient().when(reportRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private static User student() {
        User user = new User();
        user.setId(UUID.randomUUID());
        return user;
    }

    private Booking booking(User from, User passenger, BookingStatus status, RideStatus rideStatus) {
        Ride ride = new Ride();
        ride.setDriver(from);
        ride.setStatus(rideStatus);
        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setStatus(status);
        lenient().when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        return booking;
    }

    @Test
    void file_bySomeoneNotOnTheBooking_is404() {
        Booking booking = booking(driver, rider, BookingStatus.COMPLETED, RideStatus.COMPLETED);

        assertThatThrownBy(() -> reportService.file(UUID.randomUUID(), booking.getBookingId(), "rude"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(reportRepository, never()).save(any());
    }

    @Test
    void file_savesTheOtherPersonAsReported() {
        Booking booking = booking(driver, rider, BookingStatus.COMPLETED, RideStatus.COMPLETED);

        reportService.file(rider.getId(), booking.getBookingId(), "rude");

        ArgumentCaptor<Report> saved = ArgumentCaptor.forClass(Report.class);
        verify(reportRepository).save(saved.capture());
        assertThat(saved.getValue().getReportedId()).isEqualTo(driver.getId());
        assertThat(saved.getValue().getReporterId()).isEqualTo(rider.getId());
        assertThat(saved.getValue().getCollegeId()).isEqualTo(college.getCollegeId());
        assertThat(saved.getValue().getStatus()).isEqualTo(ReportStatus.OPEN);
    }

    @Test
    void file_cancelsOnlyTheUpcomingBookingsBetweenTheTwo() {
        Booking past = booking(driver, rider, BookingStatus.COMPLETED, RideStatus.COMPLETED);
        Booking upcoming = booking(driver, rider, BookingStatus.ACCEPTED, RideStatus.SCHEDULED);
        Booking theOtherWayRound = booking(rider, driver, BookingStatus.PENDING, RideStatus.SCHEDULED);
        Booking waiting = booking(driver, rider, BookingStatus.ACCEPTED, RideStatus.IN_PROGRESS);
        Booking onBoard = booking(driver, rider, BookingStatus.CHECKED_IN, RideStatus.IN_PROGRESS);
        Booking withSomeoneElse = booking(student(), rider, BookingStatus.ACCEPTED, RideStatus.SCHEDULED);
        when(bookingRepository.findByPassenger_Id(rider.getId()))
                .thenReturn(List.of(past, upcoming, waiting, onBoard, withSomeoneElse));
        when(bookingRepository.findByPassenger_Id(driver.getId())).thenReturn(List.of(theOtherWayRound));

        reportService.file(rider.getId(), past.getBookingId(), "rude");

        verify(bookingService).cancelBooking(rider.getId(), upcoming.getBookingId());
        verify(bookingService).cancelBooking(rider.getId(), theOtherWayRound.getBookingId());
        verify(bookingService).cancelBooking(rider.getId(), waiting.getBookingId());
        verify(bookingRepository).markSystemCancelled(upcoming.getBookingId());
        verify(bookingService, never()).cancelBooking(rider.getId(), onBoard.getBookingId());
        verify(bookingService, never()).cancelBooking(rider.getId(), withSomeoneElse.getBookingId());
    }

    private Report report(UUID collegeId) {
        Report report = new Report();
        report.setReportId(UUID.randomUUID());
        report.setCollegeId(collegeId);
        lenient().when(reportRepository.findById(report.getReportId())).thenReturn(Optional.of(report));
        lenient().when(adminAccess.collegeOf(driver.getId())).thenReturn(college.getCollegeId());
        return report;
    }

    @Test
    void close_recordsWhoAndWhen() {
        Report report = report(college.getCollegeId());

        reportService.close(driver.getId(), report.getReportId(), ReportStatus.DISMISSED);

        assertThat(report.getStatus()).isEqualTo(ReportStatus.DISMISSED);
        assertThat(report.getClosedBy()).isEqualTo(driver.getId());
        assertThat(report.getClosedAt()).isNotNull();
    }

    @Test
    void close_twiceOrAsOpen_isRefused() {
        Report report = report(college.getCollegeId());
        assertThatThrownBy(() -> reportService.close(driver.getId(), report.getReportId(), ReportStatus.OPEN))
                .isInstanceOf(IllegalArgumentException.class);

        report.setStatus(ReportStatus.ACTIONED);
        assertThatThrownBy(() -> reportService.close(driver.getId(), report.getReportId(), ReportStatus.DISMISSED))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void anotherCollegesReport_is404() {
        Report report = report(UUID.randomUUID());

        assertThatThrownBy(() -> reportService.detail(driver.getId(), report.getReportId()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void file_byACoRiderOfTheSameRide_reportsThatPassengerAndCancelsOnlyTheReportersSharedBooking() {
        User other = student();
        Booking theirs = booking(driver, other, BookingStatus.COMPLETED, RideStatus.COMPLETED);
        theirs.getRide().setRideId(UUID.randomUUID());
        Booking mine = booking(driver, rider, BookingStatus.COMPLETED, RideStatus.COMPLETED);
        mine.setRide(theirs.getRide());
        Booking nextShared = booking(student(), rider, BookingStatus.ACCEPTED, RideStatus.SCHEDULED);
        nextShared.getRide().setRideId(UUID.randomUUID());
        Booking otherThere = booking(driver, other, BookingStatus.ACCEPTED, RideStatus.SCHEDULED);
        otherThere.setRide(nextShared.getRide());
        when(bookingRepository.findByRide_RideId(theirs.getRide().getRideId())).thenReturn(List.of(theirs, mine));
        when(bookingRepository.findByRide_RideId(nextShared.getRide().getRideId()))
                .thenReturn(List.of(nextShared, otherThere));
        when(bookingRepository.findByPassenger_Id(rider.getId())).thenReturn(List.of(mine, nextShared));
        when(bookingRepository.findByPassenger_Id(other.getId())).thenReturn(List.of(theirs, otherThere));

        reportService.file(rider.getId(), theirs.getBookingId(), "rude");

        ArgumentCaptor<Report> saved = ArgumentCaptor.forClass(Report.class);
        verify(reportRepository).save(saved.capture());
        assertThat(saved.getValue().getReportedId()).isEqualTo(other.getId());
        verify(bookingService).cancelBooking(rider.getId(), nextShared.getBookingId());
        verify(bookingService, never()).cancelBooking(rider.getId(), otherThere.getBookingId());
    }

    @Test
    void file_byACoRiderWhoNeverRodeWithThem_is404() {
        User other = student();
        Booking theirs = booking(driver, other, BookingStatus.COMPLETED, RideStatus.COMPLETED);
        theirs.getRide().setRideId(UUID.randomUUID());
        Booking onlyAsked = booking(driver, rider, BookingStatus.REJECTED, RideStatus.COMPLETED);
        onlyAsked.setRide(theirs.getRide());
        when(bookingRepository.findByRide_RideId(theirs.getRide().getRideId())).thenReturn(List.of(theirs, onlyAsked));

        assertThatThrownBy(() -> reportService.file(rider.getId(), theirs.getBookingId(), "rude"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(reportRepository, never()).save(any());
    }

    @Test
    void close_isLogged() {
        UUID adminId = UUID.randomUUID();
        Report report = new Report();
        report.setReportId(UUID.randomUUID());
        report.setCollegeId(college.getCollegeId());
        report.setReportedId(driver.getId());
        when(adminAccess.collegeOf(adminId)).thenReturn(college.getCollegeId());
        when(reportRepository.findById(report.getReportId())).thenReturn(Optional.of(report));

        reportService.close(adminId, report.getReportId(), ReportStatus.DISMISSED);

        verify(adminLog).record(college.getCollegeId(), adminId, AdminActionType.REPORT_CLOSED,
                report.getReportId(), driver.getId(), "DISMISSED");
    }
}
