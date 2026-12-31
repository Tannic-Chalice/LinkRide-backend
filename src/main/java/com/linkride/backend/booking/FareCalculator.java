package com.linkride.backend.booking;

import com.linkride.backend.route.geometry.RouteGeometry;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Display-only fare estimate: the rider pays half of what the driver spends on the rider's own
 * pickup-to-drop stretch, per seat. LinkRide never collects or moves this money (ADR-005).
 */
public final class FareCalculator {

    private FareCalculator() {
    }

    /** Whole rupees, or {@code null} when the ride has no route to measure along. */
    public static BigDecimal estimate(RouteGeometry geometry, Booking booking, BigDecimal costPerKm) {
        if (geometry == null) {
            return null;
        }
        return estimate(
                geometry.nearestPoint(booking.getPickupLat(), booking.getPickupLng()).cumulativeDistanceMeters(),
                geometry.nearestPoint(booking.getDropLat(), booking.getDropLng()).cumulativeDistanceMeters(),
                booking.getSeatsRequested(), costPerKm);
    }

    /** {@code pickup} and {@code drop} are metres along the driver's route. */
    public static BigDecimal estimate(double pickup, double drop, int seats, BigDecimal costPerKm) {
        double km = Math.max(0, drop - pickup) / 1000.0;

        return BigDecimal.valueOf(km)
                .multiply(costPerKm)
                .multiply(BigDecimal.valueOf(seats))
                .divide(BigDecimal.valueOf(2), 0, RoundingMode.HALF_UP);
    }
}
