package com.linkride.backend.report;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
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
    private final UserRepository userRepository;

    @Transactional
    public void createReport(UUID reporterId, ReportRequest request) {
        User reporter = userRepository.findById(reporterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        String details = request.getDetails() == null || request.getDetails().isBlank()
                ? null : request.getDetails().trim();
        if (details == null && request.getBookingId() == null) {
            throw new IllegalArgumentException("Write a few words so your admin knows what happened");
        }

        Report report = new Report();
        report.setReporter(reporter);
        report.setReason(request.getReason());
        report.setDetails(details);
        if (request.getBookingId() != null) {
            Booking booking = bookingRepository.findById(request.getBookingId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
            report.setBooking(booking);
            report.setReportedUser(otherPerson(booking, reporterId));
        }
        reportRepository.save(report);
    }

    private User otherPerson(Booking booking, UUID reporterId) {
        User passenger = booking.getPassenger();
        User driver = booking.getRide().getDriver();
        if (passenger.getId().equals(reporterId)) {
            return driver;
        }
        if (driver.getId().equals(reporterId)) {
            return passenger;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You were not on this ride");
    }
}
