package com.linkride.backend.admin;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.entity.User;
import com.linkride.backend.report.Report;
import com.linkride.backend.report.ReportReason;
import com.linkride.backend.report.ReportStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AdminReportResponse(
        UUID reportId,
        ReportReason reason,
        String details,
        ReportStatus status,
        OffsetDateTime createdAt,
        Person reporter,
        Person reported,
        Trip trip) {

    public record Person(UUID id, String name, boolean paused) {
        static Person from(User user) {
            return user == null ? null : new Person(user.getId(), user.getFullName(), user.isPaused());
        }
    }

    public record Trip(UUID rideId, String destination, OffsetDateTime departureTime, String pickup) {
        static Trip from(Booking booking) {
            return booking == null ? null : new Trip(
                    booking.getRide().getRideId(),
                    booking.getRide().getDestination().getName(),
                    booking.getRide().getDepartureTime(),
                    booking.getPickupLabel());
        }
    }

    static AdminReportResponse from(Report report) {
        return new AdminReportResponse(
                report.getReportId(), report.getReason(), report.getDetails(), report.getStatus(),
                report.getCreatedAt(), Person.from(report.getReporter()), Person.from(report.getReportedUser()),
                Trip.from(report.getBooking()));
    }
}
