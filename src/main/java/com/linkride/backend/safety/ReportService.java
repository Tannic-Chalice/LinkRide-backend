package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.RideStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReportService {

    private final ReportRepository reportRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final UserRepository userRepository;
    private final AdminAccess adminAccess;

    /** Reports the other person on one of the reporter's bookings, and keeps the two apart from now on. */
    @Transactional
    public UUID file(UUID reporterId, UUID bookingId, String reason) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow(ReportService::noSuchBooking);
        UUID passengerId = booking.getPassenger().getId();
        UUID driverId = booking.getRide().getDriver().getId();
        if (!reporterId.equals(passengerId) && !reporterId.equals(driverId)) {
            throw noSuchBooking();
        }
        UUID reportedId = reporterId.equals(passengerId) ? driverId : passengerId;
        User reporter = userRepository.findById(reporterId).orElseThrow(ReportService::noSuchBooking);

        Report report = new Report();
        // requireCollege, not collegeIdOf: a suspended student can still report someone.
        report.setCollegeId(CollegeAccess.requireCollege(reporter));
        report.setReporterId(reporterId);
        report.setReportedId(reportedId);
        report.setBookingId(bookingId);
        report.setReason(reason);
        UUID reportId = reportRepository.save(report).getReportId();

        cancelUpcoming(reporterId, reporterId, reportedId);
        cancelUpcoming(reporterId, reportedId, reporterId);
        return reportId;
    }

    /** Cancels, as the reporter, what {@code passengerId} has booked with {@code driverId} and not yet ridden. */
    private void cancelUpcoming(UUID reporterId, UUID passengerId, UUID driverId) {
        bookingRepository.findByPassenger_Id(passengerId).stream()
                .filter(b -> b.getRide().getDriver().getId().equals(driverId))
                .filter(b -> b.getRide().getStatus() == RideStatus.SCHEDULED)
                .filter(b -> b.getStatus() == BookingStatus.PENDING || b.getStatus() == BookingStatus.ACCEPTED)
                .map(Booking::getBookingId)
                .toList()
                .forEach(id -> bookingService.cancelBooking(reporterId, id));
    }

    private static ResponseStatusException noSuchBooking() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found");
    }
}
