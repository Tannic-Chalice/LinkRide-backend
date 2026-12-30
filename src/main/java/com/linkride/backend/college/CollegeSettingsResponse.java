package com.linkride.backend.college;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** What a college admin sees. The fields after {@code staffAllowed} are read-only. */
public record CollegeSettingsResponse(
        List<CollegeSettingsRequest.Gate> campusGates,
        Double radiusMeters,
        List<String> staffEmailDomains,
        BigDecimal fareCostPerKm,
        boolean staffAllowed,
        double defaultRadiusMeters,
        BigDecimal defaultFareCostPerKm,
        String name,
        String emailDomain,
        double campusLat,
        double campusLng,
        LocalDate licenceEndsOn) {
}
