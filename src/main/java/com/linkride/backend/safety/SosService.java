package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.tracking.LiveRideStateStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * SOS. There is no email or SMS service: the college's admins, and the safety contact if that address is a
 * LinkRide account, get a notification, and every SOS is written to the log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SosService {

    private final SosEventRepository sosEvents;
    private final RideRepository rideRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final CollegeRepository collegeRepository;
    private final CollegeAdminRepository adminRepository;
    private final AdminAccess adminAccess;
    private final AdminLog adminLog;
    private final LiveRideStateStore liveRideStateStore;
    private final ApplicationEventPublisher eventPublisher;

    /** Records an SOS and alerts the college. Restricted students can still raise one. */
    @Transactional
    public SosReceipt raise(UUID userId, UUID rideId, SosRequest request) {
        Ride ride = rideRepository.findById(rideId).orElseThrow(SosService::noSuchRide);
        List<Booking> riders = bookingRepository.findRidersForSafety(rideId);
        boolean isDriver = ride.getDriver().getId().equals(userId);
        Booking own = riders.stream()
                .filter(booking -> booking.getPassenger().getId().equals(userId))
                .findFirst().orElse(null);
        if (!isDriver && own == null) {
            throw noSuchRide();
        }
        // People board before the driver presses start, so someone checked in already counts as on the ride.
        boolean boarded = isDriver
                ? riders.stream().anyMatch(booking -> booking.getStatus() == BookingStatus.CHECKED_IN)
                : own.getStatus() == BookingStatus.CHECKED_IN;
        if (ride.getStatus() != RideStatus.IN_PROGRESS && !(ride.getStatus() == RideStatus.SCHEDULED && boarded)
                && !ride.justCompleted()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "SOS works during a ride. In an emergency, call the police");
        }

        User raiser = userRepository.findById(userId).orElseThrow(SosService::noSuchRide);
        College college = raiser.getCollege();
        SosEvent event = new SosEvent();
        event.setCollegeId(CollegeAccess.requireCollege(raiser));
        event.setRideId(rideId);
        event.setRaisedBy(userId);
        liveRideStateStore.get(rideId).ifPresent(state -> {
            event.setDriverLat(state.getLastLatitude());
            event.setDriverLng(state.getLastLongitude());
            event.setDriverLocationAt(state.getLastUpdatedAt().atOffset(ZoneOffset.UTC));
        });
        // A bad GPS reading must never stop an SOS, so it is dropped instead of refused.
        if (request != null && isPosition(request.latitude(), request.longitude())) {
            event.setRaiserLat(request.latitude());
            event.setRaiserLng(request.longitude());
        }
        SosEvent saved = sosEvents.save(event);

        Set<UUID> recipients = recipients(college);
        // The driver may be an admin or the safety contact, and may be what the SOS is about.
        if (!isDriver) {
            recipients.remove(ride.getDriver().getId());
        }
        String body = alertText(raiser, ride, saved);
        recipients.forEach(recipient -> eventPublisher.publishEvent(new NotificationEvent(
                recipient, NotificationCategory.SYSTEM, NotificationEvent.SOS_RAISED,
                "SOS raised on a ride", body, "SOS", saved.getSosId())));

        // Ids and positions only: logs outlive a deleted account, so no names or phone numbers go in them.
        log.warn("SOS {} for college {} (safety contact {}, no email is sent), ride {}, raised by {}, car at {},{}, "
                        + "phone at {},{}. Alerted {} account(s).",
                saved.getSosId(), saved.getCollegeId(), college.getSafetyContactEmail(), rideId, userId,
                saved.getDriverLat(), saved.getDriverLng(), saved.getRaiserLat(), saved.getRaiserLng(),
                recipients.size());
        return new SosReceipt(saved.getSosId(), saved.getCreatedAt(), recipients.size());
    }

    /** The SOS events of the admin's own college, newest first. */
    @Transactional(readOnly = true)
    public List<SosEventView> list(UUID adminId) {
        return sosEvents.findByCollegeIdOrderByCreatedAtDesc(adminAccess.collegeOf(adminId)).stream()
                .map(this::view)
                .toList();
    }

    @Transactional(readOnly = true)
    public String safetyContact(UUID adminId) {
        return ownCollege(adminId).getSafetyContactEmail();
    }

    @Transactional
    public void setSafetyContact(UUID adminId, String email) {
        College college = ownCollege(adminId);
        college.setSafetyContactEmail(email.trim());
        adminLog.record(college.getCollegeId(), adminId, AdminActionType.SAFETY_CONTACT_CHANGED,
                null, null, email.trim());
    }

    private College ownCollege(UUID adminId) {
        return collegeRepository.findById(adminAccess.collegeOf(adminId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "College not found"));
    }

    private Set<UUID> recipients(College college) {
        Set<UUID> recipients = new LinkedHashSet<>();
        adminRepository.findByCollegeId(college.getCollegeId()).forEach(admin -> recipients.add(admin.getUserId()));
        String contact = college.getSafetyContactEmail();
        if (contact != null) {
            userRepository.findByCollegeEmailIgnoreCase(contact)
                    .filter(user -> user.getRemovedAt() == null && user.getDeletedAt() == null)
                    .filter(user -> user.getCollege() != null
                            && college.getCollegeId().equals(user.getCollege().getCollegeId()))
                    .ifPresent(user -> recipients.add(user.getId()));
        }
        return recipients;
    }

    private static String alertText(User raiser, Ride ride, SosEvent event) {
        StringBuilder text = new StringBuilder()
                .append(raiser.getFullName()).append(" (").append(raiser.getPhoneNumber()).append(") raised SOS. ")
                .append("Driver ").append(ride.getDriver().getFullName())
                .append(", car ").append(ride.getVehicle().getNumberPlate())
                .append(", to ").append(ride.getDestination().getName()).append(". ");
        if (event.getDriverLat() != null) {
            text.append("Car at ").append(event.getDriverLat()).append(',').append(event.getDriverLng())
                    .append(" (").append(event.getDriverLocationAt()).append("). ");
        }
        if (event.getRaiserLat() != null) {
            text.append("Phone at ").append(event.getRaiserLat()).append(',').append(event.getRaiserLng()).append(". ");
        }
        if (event.getDriverLat() == null && event.getRaiserLat() == null) {
            text.append("No location available. ");
        }
        return text.toString().trim();
    }

    private SosEventView view(SosEvent event) {
        Ride ride = rideRepository.findById(event.getRideId()).orElseThrow(SosService::noSuchRide);
        SosEventView.Position current = ride.getStatus() == RideStatus.IN_PROGRESS
                ? liveRideStateStore.get(ride.getRideId())
                .map(state -> position(state.getLastLatitude(), state.getLastLongitude(),
                        state.getLastUpdatedAt().atOffset(ZoneOffset.UTC)))
                .orElse(null)
                : null;
        return new SosEventView(event.getSosId(), event.getCreatedAt(),
                person(userRepository.findById(event.getRaisedBy()).orElseThrow(SosService::noSuchRide)),
                ride.getRideId(), ride.getStatus(), person(ride.getDriver()), ride.getVehicle().getNumberPlate(),
                GeoPoints.toDto(ride.getDestination()),
                position(event.getDriverLat(), event.getDriverLng(), event.getDriverLocationAt()),
                position(event.getRaiserLat(), event.getRaiserLng(), event.getCreatedAt()),
                current);
    }

    private static SosEventView.Person person(User user) {
        return new SosEventView.Person(user.getId(), user.getFullName(), user.getPhoneNumber());
    }

    private static SosEventView.Position position(Double latitude, Double longitude, OffsetDateTime at) {
        return latitude == null || longitude == null ? null : new SosEventView.Position(latitude, longitude, at);
    }

    private static boolean isPosition(Double latitude, Double longitude) {
        return latitude != null && longitude != null
                && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }

    private static ResponseStatusException noSuchRide() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Ride not found");
    }
}
