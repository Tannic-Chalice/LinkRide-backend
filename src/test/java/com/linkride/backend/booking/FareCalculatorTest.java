package com.linkride.backend.booking;

import com.linkride.backend.route.geometry.BoundingBox;
import com.linkride.backend.route.geometry.LatLng;
import com.linkride.backend.route.geometry.RouteGeometry;
import com.linkride.backend.route.geometry.RoutePoint;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FareCalculatorTest {

    private static final BigDecimal COST_PER_KM = new BigDecimal("8.00");

    /** A straight route whose ends are 10 km apart (0.0923 degrees of longitude at this latitude). */
    private final RouteGeometry geometry = new RouteGeometry(
            List.of(new RoutePoint(12.97, 77.50, 0, 0, 0), new RoutePoint(12.97, 77.5923, 10_000, 1200, 1)),
            10_000, 1200, BoundingBox.of(List.of(new LatLng(12.97, 77.50), new LatLng(12.97, 77.5923))));

    private Booking endToEndBooking(int seats) {
        Booking booking = new Booking();
        booking.setSeatsRequested(seats);
        booking.setPickupLat(12.97);
        booking.setPickupLng(77.50);
        booking.setDropLat(12.97);
        booking.setDropLng(77.5923);
        return booking;
    }

    @Test
    void estimate_riderPaysHalfTheDriverCostForTheirDistance() {
        assertThat(FareCalculator.estimate(geometry, endToEndBooking(1), COST_PER_KM)).isEqualByComparingTo("40");
    }

    @Test
    void estimate_scalesWithSeats() {
        assertThat(FareCalculator.estimate(geometry, endToEndBooking(2), COST_PER_KM)).isEqualByComparingTo("80");
    }

    @Test
    void estimate_withoutRouteGeometry_isNull() {
        assertThat(FareCalculator.estimate(null, endToEndBooking(1), COST_PER_KM)).isNull();
    }
}
