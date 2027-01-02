package com.linkride.backend.account;

import com.linkride.backend.booking.BookingResponse;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.Gender;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class ProfileController {

    public record Profile(UUID id, String fullName, String collegeEmail, String phoneNumber, String gender,
                          BigDecimal rating, long ridesShared, int saved, boolean paused,
                          OffsetDateTime pausedUntil, String upiId) {
    }

    private final UserRepository users;
    private final BookingService bookings;

    @GetMapping
    @Transactional(readOnly = true)
    public Profile mine(Authentication authentication) {
        return profile(user(authentication));
    }

    @PatchMapping
    @Transactional
    public Profile change(@Valid @RequestBody ProfileUpdate update, Authentication authentication) {
        User user = user(authentication);
        String gender = Gender.normalize(update.gender());
        // Same-gender rides rely on this, so it can be added once and not changed here.
        if (user.getGender() != null && gender != null && !gender.equalsIgnoreCase(user.getGender())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Gender cannot be changed here");
        }
        user.setFullName(update.fullName().trim());
        user.setPhoneNumber(update.phoneNumber().trim());
        if (gender != null) {
            user.setGender(gender);
        }
        if (update.upiId() != null) {
            user.setUpiId(update.upiId().isEmpty() ? null : update.upiId());
        }
        return profile(users.saveAndFlush(user));
    }

    private User user(Authentication authentication) {
        return users.findById(UUID.fromString(authentication.getName()))
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));
    }

    private Profile profile(User user) {
        // Completed seats on either side: what riders paid is what both of them saved.
        List<BookingResponse> shared = Stream.concat(
                        bookings.listMyBookings(user.getId(), BookingStatus.COMPLETED).stream(),
                        bookings.listReceivedBookings(user.getId()).stream()
                                .filter(booking -> booking.getStatus() == BookingStatus.COMPLETED))
                .toList();
        int saved = shared.stream().map(BookingResponse::getFareEstimate).filter(Objects::nonNull)
                .mapToInt(BigDecimal::intValue).sum();
        boolean paused = user.isRestrictedAt(OffsetDateTime.now());
        return new Profile(user.getId(), user.getFullName(), user.getCollegeEmail(), user.getPhoneNumber(),
                titleCase(user.getGender()), user.getAverageRating(),
                shared.stream().map(BookingResponse::getRideId).distinct().count(), saved, paused,
                paused && !user.isBlocked() ? user.getSuspendedUntil() : null, user.getUpiId());
    }

    private static String titleCase(String gender) {
        return gender == null || gender.isEmpty() ? null
                : gender.substring(0, 1).toUpperCase() + gender.substring(1).toLowerCase();
    }
}
