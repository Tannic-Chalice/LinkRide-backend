package com.linkride.backend.booking;

import java.time.OffsetDateTime;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Coordinate;
import com.linkride.backend.entity.User;
import com.linkride.backend.location.GeoPoint;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.route.geometry.BoundingBox;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RoutePoint;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BookingResponseTest {

    private static final Point POINT = new GeometryFactory().createPoint(new Coordinate(77.5946, 12.9716));

    private Booking booking(BookingStatus status) {
        User driver = new User();
        driver.setId(UUID.randomUUID());
        driver.setPhoneNumber("9000000001");
        User passenger = new User();
        passenger.setId(UUID.randomUUID());
        passenger.setFullName("Priya");
        passenger.setPhoneNumber("9000000002");

        Ride ride = new Ride();
        ride.setRideId(UUID.randomUUID());
        ride.setDriver(driver);
        ride.setPickup(new GeoPoint("A", "A", POINT));
        ride.setDestination(new GeoPoint("B", "B", POINT));
        ride.setDepartureTime(OffsetDateTime.now());
        ride.setRouteGeometry(new RouteGeometry(
                List.of(new RoutePoint(12.97, 77.50, 0, 0, 0), new RoutePoint(12.97, 77.5923, 10_000, 1200, 1)),
                10_000, 1200, BoundingBox.of(List.of(new LatLng(12.97, 77.50), new LatLng(12.97, 77.5923)))));

        Booking booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setStatus(status);
        booking.setSeatsRequested(1);
        booking.setPickupLat(12.97);
        booking.setPickupLng(77.50);
        booking.setDropLat(12.97);
        booking.setDropLng(77.5923);
        return booking;
    }

    @Test
    void from_includesFareEstimate() {
        assertThat(BookingResponse.from(booking(BookingStatus.PENDING)).getFareEstimate()).isEqualByComparingTo("40");
    }

    @Test
    void from_includesPassengerName() {
        assertThat(BookingResponse.from(booking(BookingStatus.PENDING)).getPassengerName()).isEqualTo("Priya");
    }

    @Test
    void from_activeBooking_sharesBothPhoneNumbers() {
        for (BookingStatus status : List.of(BookingStatus.ACCEPTED, BookingStatus.CHECKED_IN)) {
            BookingResponse response = BookingResponse.from(booking(status));

            assertThat(response.getPassengerPhone()).isEqualTo("9000000002");
            assertThat(response.getRide().getDriverPhone()).isEqualTo("9000000001");
        }
    }

    @Test
    void from_inactiveBooking_hidesPhoneNumbers() {
        for (BookingStatus status : BookingStatus.values()) {
            if (status == BookingStatus.ACCEPTED || status == BookingStatus.CHECKED_IN) {
                continue;
            }
            BookingResponse response = BookingResponse.from(booking(status));

            assertThat(response.getPassengerPhone()).as(status.name()).isNull();
            assertThat(response.getRide().getDriverPhone()).as(status.name()).isNull();
        }
    }
}
