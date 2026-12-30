package com.linkride.backend.account;

import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.notification.DeviceTokenRepository;
import com.linkride.backend.notification.NotificationPreferenceRepository;
import com.linkride.backend.notification.NotificationRepository;
import com.linkride.backend.repository.FavoriteRepository;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.safety.CollegeAdmin;
import com.linkride.backend.safety.CollegeAdminRepository;
import com.linkride.backend.safety.RestrictionService;
import com.linkride.backend.safety.SosEventRepository;
import com.linkride.backend.safety.TripLinkRepository;
import com.linkride.backend.safety.TrustedContactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Leaving LinkRide, and signing out of it everywhere. */
@Service
@RequiredArgsConstructor
public class AccountService {

    private final UserRepository userRepository;
    private final SupabaseAccounts supabase;
    private final RideRepository rideRepository;
    private final BookingRepository bookingRepository;
    private final VehicleRepository vehicleRepository;
    private final FavoriteRepository favoriteRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final CollegeAdminRepository adminRepository;
    private final RestrictionService restrictions;
    private final RestrictionHolds holds;
    private final TrustedContactRepository trustedContacts;
    private final TripLinkRepository tripLinks;
    private final SosEventRepository sosEvents;

    /**
     * Erases who the student was and keeps what they did, so totals and reports stay right. The login is
     * removed last: if Supabase refuses, nothing here is committed and the student can try again.
     */
    @Transactional
    public void delete(UUID userId, String password) {
        User user = find(userId);
        if (!supabase.passwordIsCorrect(user.getCollegeEmail(), password)) {
            throw new IllegalArgumentException("That password is not right");
        }
        if (onARideNow(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Finish your current ride before deleting your account");
        }
        if (isLastOwner(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Make someone else an owner of your college before deleting your account");
        }
        holds.keep(user);
        restrictions.withdraw(userId, null);

        for (Vehicle vehicle : vehicleRepository.findByOwnerId(userId)) {
            vehicle.setNumberPlate("X-" + randomSuffix(8));
            vehicle.setIsVerified(false);
            vehicle.setIsActive(false);
        }
        favoriteRepository.deleteByUser_Id(userId);
        deviceTokenRepository.deleteByUserId(userId);
        notificationRepository.deleteByRecipientUserId(userId);
        preferenceRepository.deleteByUserId(userId);
        adminRepository.findById(userId).ifPresent(adminRepository::delete);
        trustedContacts.deleteById(userId);
        tripLinks.deleteByCreatedBy(userId);
        sosEvents.eraseRaiserLocation(userId);

        // Email and phone are unique and required, so they get placeholders. The college stays: totals use it.
        user.setFullName("Deleted user");
        user.setCollegeEmail("deleted-" + userId + "@deleted.invalid");
        user.setPhoneNumber("x" + randomSuffix(12));
        user.setGender(null);
        user.setDeletedAt(OffsetDateTime.now());
        userRepository.saveAndFlush(user);

        supabase.deleteUser(userId);
    }

    @Transactional
    public void logoutEverywhere(UUID userId, String accessToken) {
        User user = find(userId);
        supabase.logoutEverywhere(accessToken);
        deviceTokenRepository.deleteByUserId(userId);
        user.setSignedOutBefore(OffsetDateTime.now());
    }

    private User find(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));
    }

    private boolean isLastOwner(UUID userId) {
        return adminRepository.findById(userId)
                .filter(CollegeAdmin::isOwner)
                .filter(admin -> adminRepository.lockOwners(admin.getCollegeId()).size() <= 1)
                .isPresent();
    }

    private boolean onARideNow(UUID userId) {
        return rideRepository.findByDriver_IdIn(List.of(userId)).stream()
                .anyMatch(ride -> ride.getStatus() == RideStatus.IN_PROGRESS)
                || bookingRepository.findByPassenger_Id(userId).stream()
                .anyMatch(booking -> booking.getRide().getStatus() == RideStatus.IN_PROGRESS
                        && (booking.getStatus() == BookingStatus.ACCEPTED
                        || booking.getStatus() == BookingStatus.CHECKED_IN));
    }

    private static String randomSuffix(int length) {
        return UUID.randomUUID().toString().replace("-", "").substring(0, length);
    }
}
