package com.linkride.backend.college;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** What the app needs to know about the college, including before anyone logs in. */
@RestController
public class CollegeInfoController {

    public record CollegeInfo(String name, String emailDomain, GeoPointDto campus, BigDecimal riderCostPerKm) {
    }

    private final CollegeRepository colleges;
    private final UserRepository users;
    private final BigDecimal driverCostPerKm;

    public CollegeInfoController(CollegeRepository colleges, UserRepository users,
                                 @Value("${linkride.fare.driver-cost-per-km:8.00}") BigDecimal driverCostPerKm) {
        this.colleges = colleges;
        this.users = users;
        this.driverCostPerKm = driverCostPerKm;
    }

    @GetMapping("/api/v1/college")
    @Transactional(readOnly = true)
    public CollegeInfo college(Authentication authentication) {
        College own = authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())
                ? null
                : users.findById(UUID.fromString(authentication.getName()))
                        .map(user -> user.getCollege()).orElse(null);
        if (own != null) {
            return info(own, own.getEmailDomain());
        }
        List<College> all = colleges.findAll().stream().sorted(Comparator.comparing(College::getName)).toList();
        // With several colleges there is no one domain to ask for, so it is left blank.
        return info(all.get(0), all.size() == 1 ? all.get(0).getEmailDomain() : "");
    }

    private CollegeInfo info(College college, String emailDomain) {
        GeoPointDto campus = new GeoPointDto();
        campus.setName(college.getName());
        campus.setAddress(college.getName() + " campus");
        campus.setLatitude(college.getCampusLat());
        campus.setLongitude(college.getCampusLng());
        BigDecimal driver = college.getFareCostPerKm() != null ? college.getFareCostPerKm() : driverCostPerKm;
        return new CollegeInfo(college.getName(), emailDomain, campus,
                driver.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP));
    }
}
