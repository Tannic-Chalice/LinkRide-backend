package com.linkride.backend.rating;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RatingService {

    private final RatingRepository ratingRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;

    /** The rider rates the driver, or the driver rates the rider. */
    @Transactional
    public void rate(UUID raterId, UUID bookingId, RatingRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        User passenger = booking.getPassenger();
        User driver = booking.getRide().getDriver();
        boolean byPassenger = passenger.getId().equals(raterId);
        if (!byPassenger && !driver.getId().equals(raterId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You were not on this ride");
        }
        // A rider can reach their stop, and rate, before the driver ends the whole ride.
        if (booking.getStatus() != BookingStatus.COMPLETED && booking.getStatus() != BookingStatus.CHECKED_IN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You can rate this ride once you have taken it");
        }
        if (ratingRepository.existsByBooking_BookingIdAndRater_Id(bookingId, raterId)) {
            throw alreadyRated();
        }

        User ratee = byPassenger ? driver : passenger;
        Rating rating = new Rating();
        rating.setBooking(booking);
        rating.setRater(byPassenger ? passenger : driver);
        rating.setRatee(ratee);
        rating.setStars(request.getStars());
        rating.setTags(request.getTags() == null || request.getTags().isEmpty()
                ? null : String.join(",", request.getTags()));
        try {
            ratingRepository.saveAndFlush(rating);
        } catch (DataIntegrityViolationException e) {
            throw alreadyRated();
        }

        ratee.setRating(BigDecimal.valueOf(ratingRepository.averageFor(ratee.getId()))
                .setScale(1, RoundingMode.HALF_UP));
        userRepository.save(ratee);
    }

    private ResponseStatusException alreadyRated() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "You already rated this ride");
    }
}
