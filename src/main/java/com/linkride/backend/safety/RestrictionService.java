package com.linkride.backend.safety;

import com.linkride.backend.account.RestrictionHolds;
import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Suspend, block and reinstate. A ride already in progress is never touched. */
@Service
@RequiredArgsConstructor
public class RestrictionService {

    private final AdminAccess adminAccess;
    private final UserRepository userRepository;
    private final RideRepository rideRepository;
    private final BookingRepository bookingRepository;
    private final RideService rideService;
    private final BookingService bookingService;
    private final RestrictionHolds holds;

    @Transactional
    public void suspend(UUID adminId, UUID studentId, OffsetDateTime until) {
        if (!until.isAfter(OffsetDateTime.now())) {
            throw new IllegalArgumentException("The suspension must end in the future");
        }
        User student = ownStudent(adminId, studentId);
        student.setSuspendedUntil(until);
        userRepository.saveAndFlush(student);
        withdraw(studentId, until);
    }

    @Transactional
    public void block(UUID adminId, UUID studentId) {
        User student = ownStudent(adminId, studentId);
        student.setBlocked(true);
        userRepository.saveAndFlush(student);
        withdraw(studentId, null);
    }

    @Transactional
    public void reinstate(UUID adminId, UUID studentId) {
        User student = ownStudent(adminId, studentId);
        student.setBlocked(false);
        student.setSuspendedUntil(null);
        userRepository.saveAndFlush(student);
        holds.release(student);
    }

    private User ownStudent(UUID adminId, UUID studentId) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        return userRepository.findById(studentId)
                .filter(u -> u.getDeletedAt() == null)
                .filter(u -> u.getCollege() != null && collegeId.equals(u.getCollege().getCollegeId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found"));
    }

    /**
     * Cancels the student's upcoming rides and bookings that depart before {@code before} (all of them
     * when null). The usual cancellation notices tell the other people.
     */
    public void withdraw(UUID studentId, OffsetDateTime before) {
        List<UUID> rideIds = rideRepository.findByDriver_IdIn(List.of(studentId)).stream()
                .filter(ride -> isUpcoming(ride, before))
                .map(Ride::getRideId)
                .toList();
        rideIds.forEach(rideId -> rideService.cancelRide(studentId, rideId));

        List<UUID> bookingIds = bookingRepository.findByPassenger_Id(studentId).stream()
                .filter(b -> b.getStatus() == BookingStatus.PENDING || b.getStatus() == BookingStatus.ACCEPTED)
                .filter(b -> isUpcoming(b.getRide(), before))
                .map(Booking::getBookingId)
                .toList();
        bookingIds.forEach(bookingId -> {
            bookingService.cancelBooking(studentId, bookingId);
            bookingRepository.markSystemCancelled(bookingId);
        });
    }

    private static boolean isUpcoming(Ride ride, OffsetDateTime before) {
        return ride.getStatus() == RideStatus.SCHEDULED
                && (before == null || ride.getDepartureTime().isBefore(before));
    }
}
