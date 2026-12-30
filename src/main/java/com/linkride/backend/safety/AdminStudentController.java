package com.linkride.backend.safety;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/students/{studentId}")
@RequiredArgsConstructor
public class AdminStudentController {

    private final RestrictionService restrictions;

    @PostMapping("/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspend(@PathVariable UUID studentId, @Valid @RequestBody SuspendRequest request,
                        Authentication authentication) {
        restrictions.suspend(UUID.fromString(authentication.getName()), studentId, request.until());
    }

    @PostMapping("/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@PathVariable UUID studentId, Authentication authentication) {
        restrictions.block(UUID.fromString(authentication.getName()), studentId);
    }

    @PostMapping("/reinstate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reinstate(@PathVariable UUID studentId, Authentication authentication) {
        restrictions.reinstate(UUID.fromString(authentication.getName()), studentId);
    }
}
