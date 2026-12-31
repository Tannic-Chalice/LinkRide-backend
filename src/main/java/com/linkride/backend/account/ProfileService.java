package com.linkride.backend.account;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.booking.FareCalculator;
import com.linkride.backend.booking.FareSettings;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final UserRepository userRepository;
    private final RideRepository rideRepository;
    private final BookingRepository bookingRepository;

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(UUID userId) {
        return toResponse(findUser(userId));
    }

    @Transactional
    public ProfileResponse updateProfile(UUID userId, ProfileUpdateRequest request) {
        User user = findUser(userId);
        String phone = request.getPhoneNumber().trim();
        if (!phone.equals(user.getPhoneNumber()) && userRepository.existsByPhoneNumber(phone)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another account already uses that phone number");
        }
        user.setFullName(request.getFullName().trim());
        user.setPhoneNumber(phone);
        user.setGender(request.getGender() == null || request.getGender().isBlank() ? null : request.getGender().trim());
        return toResponse(userRepository.save(user));
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private ProfileResponse toResponse(User user) {
        List<Booking> ridden = bookingRepository.findByPassenger_IdAndStatus(user.getId(), BookingStatus.COMPLETED);
        List<Booking> driven = bookingRepository.findByRide_Driver_IdAndStatus(user.getId(), BookingStatus.COMPLETED);
        BigDecimal saved = Stream.concat(ridden.stream(), driven.stream())
                .map(b -> FareCalculator.estimate(b.getRide().getRouteGeometry(), b, FareSettings.driverCostPerKm()))
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return ProfileResponse.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .collegeEmail(user.getCollegeEmail())
                .phoneNumber(user.getPhoneNumber())
                .gender(user.getGender())
                .rating(user.getRating())
                .role(user.getRole())
                .ridesShared(ridden.size()
                        + rideRepository.countByDriver_IdAndStatus(user.getId(), RideStatus.COMPLETED))
                .saved(saved)
                .paused(user.isPaused())
                .pausedUntil(user.isPaused() && !user.isBlocked() ? user.getSuspendedUntil() : null)
                .build();
    }
}
