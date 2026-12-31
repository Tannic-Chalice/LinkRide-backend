package com.linkride.backend.rating;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RatingServiceTest {

    @Mock
    private RatingRepository ratingRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private UserRepository userRepository;

    private RatingService ratingService;
    private final User rider = user();
    private final User driver = user();
    private final Booking booking = new Booking();
    private final RatingRequest request = new RatingRequest();

    private static User user() {
        User user = new User();
        user.setId(UUID.randomUUID());
        return user;
    }

    @BeforeEach
    void setUp() {
        ratingService = new RatingService(ratingRepository, bookingRepository, userRepository);
        Ride ride = new Ride();
        ride.setDriver(driver);
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(rider);
        booking.setStatus(BookingStatus.COMPLETED);
        when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        request.setStars(4);
        request.setTags(List.of("On time", "Friendly"));
    }

    @Test
    void riderRatesDriver_andTheDriversAverageMoves() {
        when(ratingRepository.averageFor(driver.getId())).thenReturn(4.25);
        ratingService.rate(rider.getId(), booking.getBookingId(), request);

        ArgumentCaptor<Rating> saved = ArgumentCaptor.forClass(Rating.class);
        verify(ratingRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getRatee()).isSameAs(driver);
        assertThat(saved.getValue().getTags()).isEqualTo("On time,Friendly");
        assertThat(driver.getRating()).isEqualByComparingTo("4.3");
    }

    @Test
    void driverRatesRider() {
        when(ratingRepository.averageFor(rider.getId())).thenReturn(5.0);
        ratingService.rate(driver.getId(), booking.getBookingId(), request);
        verify(userRepository).save(rider);
    }

    @Test
    void sameRideTwice_isRefused() {
        when(ratingRepository.existsByBooking_BookingIdAndRater_Id(booking.getBookingId(), rider.getId())).thenReturn(true);
        assertRefused(rider.getId(), 409);
    }

    @Test
    void someoneElsesRide_isRefused() {
        assertRefused(UUID.randomUUID(), 403);
    }

    @Test
    void rideNotTakenYet_isRefused() {
        booking.setStatus(BookingStatus.ACCEPTED);
        assertRefused(rider.getId(), 409);
    }

    private void assertRefused(UUID raterId, int status) {
        assertThatThrownBy(() -> ratingService.rate(raterId, booking.getBookingId(), request))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(status));
        verify(ratingRepository, never()).saveAndFlush(any());
    }
}
