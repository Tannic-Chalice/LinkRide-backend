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
import java.util.Set;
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

    /**
     * Reports the other person on one of the reporter's bookings, or the passenger of a booking on a ride the
     * reporter also rode on, and keeps the two apart from now on.
     */
    @Transactional
    public UUID file(UUID reporterId, UUID bookingId, String reason) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow(ReportService::noSuchBooking);
        UUID passengerId = booking.getPassenger().getId();
        UUID driverId = booking.getRide().getDriver().getId();
        UUID reportedId;
        if (reporterId.equals(passengerId)) {
            reportedId = driverId;
        } else if (reporterId.equals(driverId) || areCoRiders(reporterId, booking)) {
            reportedId = passengerId;
        } else {
            throw noSuchBooking();
        }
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
        cancelSharedRides(reporterId, reportedId);
        return reportId;
    }

    /** The other passengers of a ride the caller rides on, so that one of them can be reported. */
    @Transactional(readOnly = true)
    public List<CoRider> coRiders(UUID userId, UUID rideId) {
        List<Booking> riders = bookingRepository.findByRide_RideId(rideId).stream()
                .filter(ReportService::rode)
                .toList();
        if (riders.stream().noneMatch(booking -> booking.getPassenger().getId().equals(userId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found");
        }
        Set<UUID> hidden = reportRepository.hiddenFrom(userId);
        return riders.stream()
                .filter(booking -> !booking.getPassenger().getId().equals(userId)
                        && !hidden.contains(booking.getPassenger().getId()))
                .map(booking -> new CoRider(booking.getBookingId(), booking.getPassenger().getFullName()))
                .toList();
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
        // Null once the reported account no longer exists.
        StudentSummary reported = userRepository.findById(report.getReportedId())
                .map(StudentSummary::from)
                .orElse(null);
        return new ReportDetail(summary(report), report.getReason(),
                new ReportDetail.Trip(ride.getRideId(), GeoPoints.toDto(ride.getPickup()),
                        GeoPoints.toDto(ride.getDestination()), ride.getDepartureTime(), ride.getStatus(),
                        booking.getStatus()),
                report.getClosedAt(),
                reported == null ? null : reported.status(),
                reported == null ? null : reported.suspendedUntil());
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
                .forEach(id -> {
                    bookingService.cancelBooking(reporterId, id);
                    bookingRepository.markSystemCancelled(id);
                });
    }

    private boolean areCoRiders(UUID reporterId, Booking theirs) {
        return rode(theirs) && bookingRepository.findByRide_RideId(theirs.getRide().getRideId()).stream()
                .anyMatch(mine -> mine.getPassenger().getId().equals(reporterId) && rode(mine));
    }

    /**
     * Cancels the reporter's own upcoming bookings on rides the reported person is also booked on. Never the
     * other way round: a report alone must not be able to throw someone off a ride.
     */
    private void cancelSharedRides(UUID reporterId, UUID reportedId) {
        bookingRepository.findByPassenger_Id(reporterId).stream()
                .filter(ReportService::notYetRidden)
                .filter(mine -> bookingRepository.findByRide_RideId(mine.getRide().getRideId()).stream()
                        .anyMatch(b -> b.getPassenger().getId().equals(reportedId) && rode(b)))
                .map(Booking::getBookingId)
                .toList()
                .forEach(id -> {
                    bookingService.cancelBooking(reporterId, id);
                    bookingRepository.markSystemCancelled(id);
                });
    }

    /** Has, or had, a seat on the ride. */
    private static boolean rode(Booking booking) {
        BookingStatus status = booking.getStatus();
        return status == BookingStatus.ACCEPTED || status == BookingStatus.CHECKED_IN
                || status == BookingStatus.COMPLETED;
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
