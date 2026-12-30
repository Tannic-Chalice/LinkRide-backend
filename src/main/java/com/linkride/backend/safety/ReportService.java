package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReportService {

    private final ReportRepository reportRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final UserRepository userRepository;
    private final AdminAccess adminAccess;
    private final AdminLog adminLog;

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

    @Transactional(readOnly = true)
    public List<ReportSummary> list(UUID adminId) {
        return reportRepository.findByCollegeIdOrderByCreatedAtDesc(adminAccess.collegeOf(adminId)).stream()
                .map(this::summary)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReportDetail detail(UUID adminId, UUID reportId) {
        Report report = ownCollegeReport(adminId, reportId);
        Booking booking = bookingRepository.findById(report.getBookingId()).orElseThrow(ReportService::noSuchBooking);
        Ride ride = booking.getRide();
        return new ReportDetail(summary(report), report.getReason(),
                new ReportDetail.Trip(ride.getRideId(), GeoPoints.toDto(ride.getPickup()),
                        GeoPoints.toDto(ride.getDestination()), ride.getDepartureTime(), ride.getStatus(),
                        booking.getStatus()),
                report.getClosedAt());
    }

    @Transactional
    public void close(UUID adminId, UUID reportId, ReportStatus status) {
        Report report = ownCollegeReport(adminId, reportId);
        if (status == ReportStatus.OPEN) {
            throw new IllegalArgumentException("Close a report as ACTIONED or DISMISSED");
        }
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is already closed");
        }
        report.setStatus(status);
        report.setClosedAt(OffsetDateTime.now());
        report.setClosedBy(adminId);
        adminLog.record(report.getCollegeId(), adminId, AdminActionType.REPORT_CLOSED, reportId,
                report.getReportedId(), status.name());
    }

    private Report ownCollegeReport(UUID adminId, UUID reportId) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        return reportRepository.findById(reportId)
                .filter(r -> r.getCollegeId().equals(collegeId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
    }

    private ReportSummary summary(Report report) {
        return new ReportSummary(report.getReportId(), report.getStatus(),
                report.getReporterId(), nameOf(report.getReporterId()),
                report.getReportedId(), nameOf(report.getReportedId()), report.getCreatedAt());
    }

    private String nameOf(UUID userId) {
        return userRepository.findById(userId).map(User::getFullName).orElse("Unknown");
    }

    /** Cancels, as the reporter, what {@code passengerId} has booked with {@code driverId} and not yet ridden. */
    private void cancelUpcoming(UUID reporterId, UUID passengerId, UUID driverId) {
        bookingRepository.findByPassenger_Id(passengerId).stream()
                .filter(b -> b.getRide().getDriver().getId().equals(driverId))
                .filter(ReportService::notYetRidden)
                .map(Booking::getBookingId)
                .toList()
                .forEach(id -> bookingService.cancelBooking(reporterId, id));
    }

    /** Includes a rider still waiting to be picked up on a ride that has started. */
    private static boolean notYetRidden(Booking booking) {
        RideStatus ride = booking.getRide().getStatus();
        BookingStatus status = booking.getStatus();
        return ride == RideStatus.SCHEDULED && (status == BookingStatus.PENDING || status == BookingStatus.ACCEPTED)
                || ride == RideStatus.IN_PROGRESS && status == BookingStatus.ACCEPTED;
    }

    private static ResponseStatusException noSuchBooking() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found");
    }
}
