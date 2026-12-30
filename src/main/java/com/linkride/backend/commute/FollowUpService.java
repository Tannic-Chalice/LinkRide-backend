package com.linkride.backend.commute;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.safety.ReportRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.UUID;

/** "I left something behind" or "something went wrong", from one side of a finished ride to the other. */
@Service
public class FollowUpService {

    private final BookingRepository bookings;
    private final UserRepository users;
    private final ReportRepository reports;
    private final CommuteRepository commutes;
    private final ApplicationEventPublisher events;
    private final int days;

    public FollowUpService(BookingRepository bookings, UserRepository users, ReportRepository reports,
                           CommuteRepository commutes, ApplicationEventPublisher events,
                           @Value("${linkride.commute.follow-up-days:7}") int days) {
        this.bookings = bookings;
        this.users = users;
        this.reports = reports;
        this.commutes = commutes;
        this.events = events;
        this.days = days;
    }

    @Transactional
    public void send(UUID senderId, UUID bookingId, FollowUpRequest request) {
        Booking booking = bookings.findById(bookingId).orElseThrow(FollowUpService::noSuchBooking);
        UUID passengerId = booking.getPassenger().getId();
        UUID driverId = booking.getRide().getDriver().getId();
        if (!senderId.equals(passengerId) && !senderId.equals(driverId)) {
            throw noSuchBooking();
        }
        UUID recipientId = senderId.equals(passengerId) ? driverId : passengerId;
        if (reports.hiddenFrom(senderId).contains(recipientId)) {
            throw noSuchBooking();
        }
        User sender = users.findById(senderId).orElseThrow(FollowUpService::noSuchBooking);
        CollegeAccess.collegeIdOf(sender);

        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw conflict("Only someone who was on a finished ride can follow up on it");
        }
        if (booking.getRide().getDepartureTime().plusDays(days).isBefore(OffsetDateTime.now())) {
            throw conflict("It is too long since this ride to follow up on it");
        }
        User recipient = users.findById(recipientId).orElseThrow(FollowUpService::noSuchBooking);
        if (recipient.getDeletedAt() != null || recipient.getRemovedAt() != null) {
            throw conflict("That person has left LinkRide");
        }
        if (commutes.claimFollowUp(bookingId, senderId) == 0) {
            throw conflict("You already sent a follow-up for this ride");
        }

        events.publishEvent(new NotificationEvent(recipientId, NotificationCategory.RIDE, "RIDE_FOLLOW_UP",
                request.kind() == FollowUpKind.ITEM_LEFT_BEHIND ? "Item left behind" : "Something went wrong",
                sender.getFullName() + ": " + request.message().strip(),
                "BOOKING", bookingId));
    }

    private static ResponseStatusException noSuchBooking() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
