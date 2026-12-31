package com.linkride.backend.safety;

import com.linkride.backend.commute.CommuteRepository;
import com.linkride.backend.account.RestrictionHolds;
import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.notification.DeviceTokenRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Suspend, block, remove and reinstate. A ride already in progress is never touched. */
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
    private final CollegeAdminRepository adminRepository;
    private final StudentRepository studentRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final AdminLog adminLog;
    private final CommuteRepository commutes;

    @Transactional
    public void suspend(UUID adminId, UUID studentId, OffsetDateTime until) {
        if (!until.isAfter(OffsetDateTime.now())) {
            throw new IllegalArgumentException("The suspension must end in the future");
        }
        User student = ownStudent(adminId, studentId);
        refuseAdmin(studentId);
        student.setSuspendedUntil(until);
        userRepository.saveAndFlush(student);
        withdraw(studentId, until);
        log(adminId, student, AdminActionType.STUDENT_SUSPENDED, "until " + until);
    }

    @Transactional
    public void block(UUID adminId, UUID studentId) {
        User student = ownStudent(adminId, studentId);
        refuseAdmin(studentId);
        student.setBlocked(true);
        userRepository.saveAndFlush(student);
        withdraw(studentId, null);
        log(adminId, student, AdminActionType.STUDENT_BLOCKED, null);
    }

    @Transactional
    public void reinstate(UUID adminId, UUID studentId) {
        User student = ownStudent(adminId, studentId);
        if (adminId.equals(studentId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ask another admin to reinstate you");
        }
        student.setBlocked(false);
        student.setSuspendedUntil(null);
        student.setRemovedAt(null);
        userRepository.saveAndFlush(student);
        holds.release(student);
        log(adminId, student, AdminActionType.STUDENT_REINSTATED, null);
    }

    /** Ends the student's access until reinstated, for someone who has left or must go. */
    @Transactional
    public void remove(UUID adminId, UUID studentId) {
        User student = ownStudent(adminId, studentId);
        String refusal = whyNotRemovable(studentId);
        if (refusal != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, refusal);
        }
        endAccess(adminId, student);
    }

    /** Removes every address that is one of this college's students; the rest are reported back. */
    @Transactional
    public RemovalResult removeByEmail(UUID adminId, List<String> emails) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        List<String> asked = emails.stream().map(email -> email.trim().toLowerCase(Locale.ROOT)).distinct().toList();
        Map<String, User> found = studentRepository.findByEmails(collegeId, asked).stream()
                .collect(Collectors.toMap(u -> u.getCollegeEmail().toLowerCase(Locale.ROOT), u -> u, (a, b) -> a));

        List<String> removed = new ArrayList<>();
        List<String> notFound = new ArrayList<>();
        List<RemovalResult.Skipped> skipped = new ArrayList<>();
        asked.forEach(email -> {
            User student = found.get(email);
            if (student == null) {
                notFound.add(email);
                return;
            }
            String refusal = whyNotRemovable(student.getId());
            if (refusal != null) {
                skipped.add(new RemovalResult.Skipped(email, refusal));
                return;
            }
            endAccess(adminId, student);
            removed.add(email);
        });
        return new RemovalResult(removed, notFound, skipped);
    }

    /** Admins answer to the owners, not to each other: taking their admin access away comes first. */
    private void refuseAdmin(UUID studentId) {
        if (adminRepository.existsById(studentId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This account is an admin; remove its admin access first");
        }
    }

    private String whyNotRemovable(UUID studentId) {
        if (adminRepository.existsById(studentId)) {
            return "This account is an admin; remove its admin access first";
        }
        // Removal refuses their logins, which would strand the people on a ride under way.
        if (onARideNow(studentId)) {
            return "On a ride now; try again when it finishes";
        }
        return null;
    }

    private boolean onARideNow(UUID studentId) {
        return Aboard.onARideNow(studentId, rideRepository, bookingRepository);
    }

    /** Does nothing for someone already removed. */
    private void endAccess(UUID adminId, User student) {
        if (student.getRemovedAt() != null) {
            return;
        }
        student.setRemovedAt(OffsetDateTime.now());
        userRepository.saveAndFlush(student);
        withdraw(student.getId(), null);
        deviceTokenRepository.deleteByUserId(student.getId());
        log(adminId, student, AdminActionType.STUDENT_REMOVED, null);
    }

    private void log(UUID adminId, User student, AdminActionType action, String detail) {
        adminLog.record(student.getCollege().getCollegeId(), adminId, action, student.getId(), student.getId(),
                detail);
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
        // Waits for a repeat ride being posted right now, so it is cancelled too.
        commutes.lockDriver(studentId);
        List<UUID> rideIds = rideRepository.findByDriver_IdIn(List.of(studentId)).stream()
                .filter(ride -> isUpcoming(ride, before))
                // Cancelling would not get anyone out of the car, only take their SOS away.
                .filter(ride -> !Aboard.hasBoardedRiders(ride, bookingRepository))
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
