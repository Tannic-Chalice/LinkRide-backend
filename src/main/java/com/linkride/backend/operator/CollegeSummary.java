package com.linkride.backend.operator;

import com.linkride.backend.college.College;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CollegeSummary(
        UUID collegeId,
        String name,
        String emailDomain,
        double campusLat,
        double campusLng,
        List<String> staffEmailDomains,
        LocalDate licenceEndsOn) {

    static CollegeSummary from(College college) {
        return new CollegeSummary(college.getCollegeId(), college.getName(), college.getEmailDomain(),
                college.getCampusLat(), college.getCampusLng(),
                college.getStaffEmailDomains().stream().sorted().toList(), college.getLicenceEndsOn());
    }
}
