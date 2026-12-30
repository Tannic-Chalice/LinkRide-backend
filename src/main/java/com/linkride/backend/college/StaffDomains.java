package com.linkride.backend.college;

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
            boolean primary = colleges.findByEmailDomain(domain).isPresent();
            boolean elsewhere = colleges.findByStaffEmailDomain(domain)
                    .filter(other -> !other.getCollegeId().equals(collegeId))
                    .isPresent();
            if (primary || elsewhere) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That email domain is already in use: " + domain);
            }
        }
        return cleaned;
    }
}
