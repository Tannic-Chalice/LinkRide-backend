package com.linkride.backend.college;

import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A staff domain lets its owner into one college, so it cannot be anyone else's. */
public final class StaffDomains {

    private StaffDomains() {
    }

    /** The domains cleaned up, or a refusal. {@code collegeId} is null for a college not saved yet. */
    public static Set<String> claim(CollegeRepository colleges, Collection<String> domains, UUID collegeId) {
        Set<String> cleaned = domains.stream().map(EmailDomains::claimable).collect(Collectors.toSet());
        for (String domain : cleaned) {
            boolean primary = colleges.findByEmailDomain(domain)
                    .filter(other -> !other.getCollegeId().equals(collegeId))
                    .isPresent();
            boolean elsewhere = colleges.findByStaffEmailDomain(domain)
                    .filter(other -> !other.getCollegeId().equals(collegeId))
                    .isPresent();
            boolean related = colleges.findAll().stream()
                    .filter(other -> !other.getCollegeId().equals(collegeId))
                    .flatMap(other -> Stream.concat(Stream.of(other.getEmailDomain()),
                            other.getStaffEmailDomains().stream()))
                    .anyMatch(theirs -> domain.endsWith("." + theirs) || theirs.endsWith("." + domain));
            if (primary || elsewhere || related) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That email domain is already in use: " + domain);
            }
        }
        return cleaned;
    }
}
