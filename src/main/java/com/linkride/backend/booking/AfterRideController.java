package com.linkride.backend.booking;

import com.linkride.backend.commute.RiderRecords;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The driver's list of requests, and what happens once a ride is over. */
@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class AfterRideController {

    private final BookingService bookings;
    private final RiderRecords riderRecords;

    @GetMapping("/received")
    public List<BookingResponse> received(Authentication authentication) {
        UUID driverId = UUID.fromString(authentication.getName());
        List<BookingResponse> received = bookings.listReceivedBookings(driverId);
        received.forEach(booking -> riderRecords.forDriver(driverId, booking));
        return received;
    }

    @PostMapping("/{bookingId}/paid")
    public BookingResponse paid(@PathVariable UUID bookingId,
                                @Valid @RequestBody(required = false) PaidRequest payment,
                                Authentication authentication) {
        return bookings.markPaid(UUID.fromString(authentication.getName()), bookingId, payment);
    }

    @PostMapping("/{bookingId}/payment-not-received")
    public BookingResponse paymentNotReceived(@PathVariable UUID bookingId, Authentication authentication) {
        return bookings.markPaymentNotReceived(UUID.fromString(authentication.getName()), bookingId);
    }

    @PostMapping("/{bookingId}/payment-received")
    public BookingResponse paymentReceived(@PathVariable UUID bookingId, Authentication authentication) {
        return bookings.markPaymentReceived(UUID.fromString(authentication.getName()), bookingId);
    }

    @PostMapping("/{bookingId}/rating")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rate(@PathVariable UUID bookingId, @Valid @RequestBody RatingRequest rating,
                     Authentication authentication) {
        bookings.rate(UUID.fromString(authentication.getName()), bookingId, rating);
    }
}
