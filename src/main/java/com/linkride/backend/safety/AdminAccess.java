package com.linkride.backend.safety;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class AdminAccess {

    private final CollegeAdminRepository adminRepository;

    /** The one college this account manages. */
    public UUID collegeOf(UUID userId) {
        return adminRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin access required"))
                .getCollegeId();
    }
}
