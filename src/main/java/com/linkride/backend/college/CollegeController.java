package com.linkride.backend.college;

import java.math.BigDecimal;
import com.linkride.backend.booking.FareSettings;
import com.linkride.backend.location.GeoPointDto;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public, because the sign-up screen needs it before anyone has logged in. */
@RestController
@RequestMapping("/api/v1/college")
@RequiredArgsConstructor
public class CollegeController {

    private final CollegeProperties college;

    public record CollegeResponse(String name, String emailDomain, GeoPointDto campus,
                                  BigDecimal riderCostPerKm) {
    }

    @GetMapping
    public CollegeResponse getCollege() {
        GeoPointDto campus = new GeoPointDto();
        campus.setName(college.getCampusName());
        campus.setAddress(college.getCampusAddress());
        campus.setLatitude(college.getCampusLatitude());
        campus.setLongitude(college.getCampusLongitude());
        return new CollegeResponse(college.getName(), college.getEmailDomain(), campus,
                FareSettings.driverCostPerKm().divide(BigDecimal.valueOf(2)));
    }
}
