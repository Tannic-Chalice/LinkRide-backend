package com.linkride.backend.booking;

import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Per-deployment fare rate. {@link BookingResponse#from} is a static factory used all over the
 * booking and boarding services, so the configured rate is published here once at startup.
 */
@Component
public class FareSettings {

    private static volatile BigDecimal driverCostPerKm = new BigDecimal("8.00");

    public FareSettings(@Value("${linkride.fare.driver-cost-per-km:8.00}") BigDecimal configured) {
        driverCostPerKm = configured;
    }

    /** The driver's college's own rate, or the deployment's. */
    public static BigDecimal driverCostPerKm(User driver) {
        College college = driver.getCollege();
        return college != null && college.getFareCostPerKm() != null ? college.getFareCostPerKm() : driverCostPerKm;
    }
}
